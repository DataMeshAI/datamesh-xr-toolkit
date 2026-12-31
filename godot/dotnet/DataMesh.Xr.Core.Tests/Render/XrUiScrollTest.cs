// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System.Collections.Generic;
using System.Linq;
using DataMesh.Xr.Input;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using Xunit;

namespace DataMesh.Xr.Tests.Render;

/// <summary>Scrolling a long list: the layout of all its items, and the pinch drag that scrolls it.</summary>
public class XrUiScrollTest
{
    private static XrUiRenderCard LongList(int items)
    {
        string buttons = string.Join(",", Enumerable.Range(0, items).Select(i => $$"""{"type":"button","label":"Pump {{i}}","action":"pick.{{i}}"}"""));
        XrUiDoc doc = XrUiDoc.Parse($$$"""
            {"schema":"datamesh-xr-ui/1.0","id":"long","root":{"type":"card","children":[
              {"type":"list","children":[{{{buttons}}}]},{"type":"button","label":"Done","action":"view.done"}]}}
            """).OrThrow();
        return XrUiCards.Of(doc, XrUiSlot.Below, new List<XrUiIssue>()).Single();
    }

    [Fact]
    public void AllItemsAreLaidOutBelowTheBoxWithTheSameCardSize()
    {
        XrUiRenderCard card = LongList(10);
        List<XrUiBox> fit = XrUiBoxes.Layout(card, 1.0, out XrUiSizeDp fitSize);
        List<XrUiBox> all = XrUiBoxes.Layout(card, 1.0, true, out XrUiSizeDp allSize);
        Assert.Equal(fitSize, allSize);
        XrUiBox list = all.Single(b => b.Node is XrUiList);
        Assert.Equal(XrUiMetrics.ListMaxHeight, list.Height, 6);
        XrUiBox[] fitItems = fit.Where(b => b.Depth == 1).ToArray(), allItems = all.Where(b => b.Depth == 1).ToArray();
        Assert.Equal(10, allItems.Length);
        Assert.True(fitItems.Length < 10);
        // The items that fit are where they were; the rest follow with the list gap, past the box.
        for (int i = 0; i < fitItems.Length; i++) Assert.Equal(fitItems[i], allItems[i]);
        for (int i = 1; i < allItems.Length; i++) Assert.Equal(allItems[i - 1].Y + allItems[i - 1].Height + XrUiMetrics.ListGap, allItems[i].Y, 6);
        Assert.True(allItems[^1].Y + allItems[^1].Height > list.Y + list.Height);
        // What comes after the list stays below the box, not the items.
        XrUiBox done = all.Single(b => b.Node is XrUiButton { Label: "Done" });
        Assert.Equal(fit.Single(b => b.Node is XrUiButton { Label: "Done" }), done);
    }

    [Fact]
    public void APinchThatStartsOnTheListScrollsPastTheSlop()
    {
        var s = new XrUiScroll(280, 600, new XrUiScrollConfig(SlopDp: 8));
        Assert.True(s.Scrollable);
        Assert.Equal(320, s.MaxOffsetDp);
        // A pinch already held at the first update does nothing until released.
        Assert.False(s.Update(HandSide.Right, 100, true, true));
        Assert.Null(s.Owner);
        s.Update(HandSide.Right, 100, false, true);
        // A pinch off the list does not take it.
        s.Update(HandSide.Right, 100, true, false);
        Assert.Null(s.Owner);
        s.Update(HandSide.Right, 100, false, true);
        // On the list: it takes it, but nothing scrolls within the slop.
        s.Update(HandSide.Right, 100, true, true);
        Assert.Equal(HandSide.Right, s.Owner);
        Assert.False(s.Update(HandSide.Right, 94, true, true));
        Assert.False(s.Dragging);
        Assert.Equal(0, s.OffsetDp);
        // Past it, the content follows the pointer from there (no jump by the slop).
        Assert.False(s.Update(HandSide.Right, 90, true, true));
        Assert.True(s.Dragging);
        Assert.True(s.Update(HandSide.Right, 40, true, false));
        Assert.Equal(50, s.OffsetDp, 6);
        // The other hand is ignored while the right one has it; a lost pointer keeps the offset.
        Assert.False(s.Update(HandSide.Left, 100, true, true));
        Assert.False(s.Update(HandSide.Right, null, true, false));
        Assert.Equal(50, s.OffsetDp, 6);
        // Clamped to the content.
        s.Update(HandSide.Right, -1000, true, false);
        Assert.Equal(320, s.OffsetDp, 6);
        // Releasing ends it.
        s.Update(HandSide.Right, -1000, false, false);
        Assert.False(s.Dragging);
        Assert.Null(s.Owner);
        // The left hand, already pinching, must release first.
        Assert.False(s.Update(HandSide.Left, 100, true, true));
        Assert.Null(s.Owner);
    }

    [Fact]
    public void AShortListDoesNotScrollAndFocusScrollsAnItemIntoView()
    {
        var shortList = new XrUiScroll(280, 200);
        Assert.False(shortList.Scrollable);
        shortList.Update(HandSide.Right, 10, false, true);
        shortList.Update(HandSide.Right, 10, true, true);
        Assert.Null(shortList.Owner);
        var s = new XrUiScroll(280, 600);
        Assert.True(s.Shows(0, 50));
        Assert.False(s.Shows(250, 300));
        Assert.True(s.EnsureVisible(500, 550));
        Assert.Equal(270, s.OffsetDp, 6);
        Assert.True(s.Shows(500, 550));
        Assert.False(s.EnsureVisible(300, 350));
        Assert.True(s.EnsureVisible(100, 150));
        Assert.Equal(100, s.OffsetDp, 6);
        s.Reset();
        Assert.False(s.Update(HandSide.Right, 10, true, true));
        Assert.Null(s.Owner);
    }
}
