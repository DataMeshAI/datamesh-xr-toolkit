// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Spec;

namespace DataMesh.Xr.Render;

/// <summary>Where one node of a card is drawn: dp from the card's top-left corner, x to the right, y down.</summary>
/// <param name="Node">The node drawn (a kit node's fallback in its place).</param>
/// <param name="X">Its left edge.</param>
/// <param name="Y">Its top edge.</param>
/// <param name="Width">Its width.</param>
/// <param name="Height">Its height.</param>
/// <param name="Depth">How deeply it is nested: 0 for the card's own children.</param>
public readonly record struct XrUiBox(XrUiNode Node, double X, double Y, double Width, double Height, int Depth);

/// <summary>
/// The layout of a card for a renderer that positions nodes itself (the Godot plugin): every node in a box of the
/// layout estimate's size (docs/spec/validation.md, "Layout estimate"), so a card is drawn exactly as large as the
/// validator estimated. Children stack with the estimate's gaps; in a row, buttons and switches share the width left by
/// the other nodes evenly and every node is centred vertically; text takes the full width it may wrap in. A list's box
/// is the items' height up to 280 dp; <see cref="Layout(XrUiRenderCard, double, out XrUiSizeDp)"/> gives only the items
/// that fit it, <see cref="Layout(XrUiRenderCard, double, bool, out XrUiSizeDp)"/> can give them all, below the box,
/// for a renderer that scrolls the list. Pure C#.
/// </summary>
public static class XrUiBoxes
{
    /// <summary>
    /// The width the registered <paramref name="name"/> of a button takes beside its face, gap included, with text
    /// scaled by <paramref name="fontScale"/>: one line of caption text, at most 200 dp. A renderer draws the face in the
    /// rest of the button's box.
    /// </summary>
    public static double NameWidth(string name, double fontScale)
    {
        var e = new Estimator(fontScale, new HashSet<string>(StringComparer.Ordinal));
        return XrUiMetrics.NameGap + Math.Min(e.Width(name, XrUiMetrics.CaptionSp), XrUiMetrics.NameMaxWidth);
    }

    /// <summary>The boxes of <paramref name="card"/>, parents before children, in document order.</summary>
    /// <param name="card">The card.</param>
    /// <param name="fontScale">The device's text scale (the layout limits' <c>FontScale</c>).</param>
    /// <param name="size">The card's size, dp.</param>
    public static List<XrUiBox> Layout(XrUiRenderCard card, double fontScale, out XrUiSizeDp size) => Layout(card, fontScale, false, out size);

    /// <summary>
    /// The boxes of <paramref name="card"/>, parents before children, in document order. With
    /// <paramref name="allListItems"/>, every item of a list is given, one after the other with the list gap, also
    /// those below the list's box (a renderer scrolls them into it); a list inside such an item still shows only the
    /// items that fit. The card's size is the same either way.
    /// </summary>
    /// <param name="card">The card.</param>
    /// <param name="fontScale">The device's text scale (the layout limits' <c>FontScale</c>).</param>
    /// <param name="allListItems">Whether to give every item of a list, not only those that fit its box.</param>
    /// <param name="size">The card's size, dp.</param>
    public static List<XrUiBox> Layout(XrUiRenderCard card, double fontScale, bool allListItems, out XrUiSizeDp size) =>
        Layout(card, fontScale, allListItems, new Dictionary<string, XrUiConfirm>(), new Dictionary<string, string>(), out size);

    /// <summary>
    /// The boxes of <paramref name="card"/> with the app's registered <paramref name="actions"/> and
    /// <paramref name="names"/>: a button whose action needs a confirmation has a box that holds its face and, beside
    /// it, its registered name (<see cref="NameWidth"/> of it is the name's). In a row the faces share the width evenly
    /// and the names take their own width.
    /// </summary>
    /// <param name="card">The card.</param>
    /// <param name="fontScale">The device's text scale.</param>
    /// <param name="allListItems">Whether to give every item of a list, not only those that fit its box.</param>
    /// <param name="actions">The registered actions and their levels.</param>
    /// <param name="names">The names the app registered for them.</param>
    /// <param name="size">The card's size, dp.</param>
    public static List<XrUiBox> Layout(XrUiRenderCard card, double fontScale, bool allListItems, IReadOnlyDictionary<string, XrUiConfirm> actions,
        IReadOnlyDictionary<string, string> names, out XrUiSizeDp size)
    {
        var estimator = new Estimator(fontScale, new HashSet<string>(StringComparer.Ordinal), XrUiActionNames.Lookup(actions, names));
        size = estimator.Size(card.AsNode());
        var boxes = new List<XrUiBox>();
        double pad = XrUiMetrics.CardPadding;
        Stack(estimator, boxes, card.Children, pad, pad, size.Width - 2 * pad, XrUiMetrics.CardGap, false, double.MaxValue, 0, allListItems);
        return boxes;
    }

    private static void Stack(Estimator e, List<XrUiBox> boxes, IReadOnlyList<XrUiNode> children, double x, double y, double width,
        double spacing, bool listGaps, double bottom, int depth, bool allListItems)
    {
        XrUiNode? prev = null;
        foreach (XrUiNode child in children)
        {
            if (e.Shown(child) is not XrUiNode s) continue;
            XrUiSizeDp z = e.Size(s);
            if (prev != null) y += listGaps ? spacing : e.Gap(prev, s, spacing);
            if (y + z.Height > bottom + 1e-6) break;
            Place(e, boxes, s, x, y, width, z, depth, allListItems);
            y += z.Height;
            prev = s;
        }
    }

    private static void Place(Estimator e, List<XrUiBox> boxes, XrUiNode node, double x, double y, double width, XrUiSizeDp z, int depth,
        bool allListItems)
    {
        switch (node)
        {
            case XrUiRow row:
                boxes.Add(new XrUiBox(row, x, y, width, z.Height, depth));
                Row(e, boxes, row, x, y, width, z.Height, depth + 1, allListItems);
                break;
            case XrUiColumn column:
                boxes.Add(new XrUiBox(column, x, y, width, z.Height, depth));
                Stack(e, boxes, column.Children, x, y, width, XrUiMetrics.CardGap, false, double.MaxValue, depth + 1, allListItems);
                break;
            case XrUiList list:
                boxes.Add(new XrUiBox(list, x, y, width, z.Height, depth));
                // Only the outermost list scrolls: a list inside one of its items shows the items that fit.
                Stack(e, boxes, list.Children, x, y, width, XrUiMetrics.ListGap, true, allListItems ? double.MaxValue : y + z.Height, depth + 1, false);
                break;
            case XrUiText or XrUiStatus or XrUiDivider:
                boxes.Add(new XrUiBox(node, x, y, width, z.Height, depth));
                break;
            default:
                boxes.Add(new XrUiBox(node, x, y, Math.Min(z.Width, width), z.Height, depth));
                break;
        }
    }

    private static void Row(Estimator e, List<XrUiBox> boxes, XrUiRow row, double x, double y, double width, double height, int depth,
        bool allListItems)
    {
        var shown = new List<(XrUiNode Node, XrUiSizeDp Size)>();
        foreach (XrUiNode child in row.Children)
            if (e.Shown(child) is XrUiNode s) shown.Add((s, e.Size(s)));
        double fixedWidth = 0, widest = 0;
        int controls = 0;
        for (int i = 0; i < shown.Count; i++)
        {
            if (i > 0) fixedWidth += e.Gap(shown[i - 1].Node, shown[i].Node, XrUiMetrics.RowGap);
            if (shown[i].Node is XrUiButton nb)
            {
                // The face shares the row; the registered name beside it takes its own width.
                double name = e.NameWidth(nb);
                controls++;
                widest = Math.Max(widest, shown[i].Size.Width - name);
                fixedWidth += name;
            }
            else if (shown[i].Node is XrUiToggle) { controls++; widest = Math.Max(widest, shown[i].Size.Width); }
            else fixedWidth += shown[i].Size.Width;
        }
        double controlWidth = controls == 0 ? 0 : Math.Max(widest, (width - fixedWidth) / controls);
        double at = x;
        for (int i = 0; i < shown.Count; i++)
        {
            if (i > 0) at += e.Gap(shown[i - 1].Node, shown[i].Node, XrUiMetrics.RowGap);
            (XrUiNode n, XrUiSizeDp z) = shown[i];
            double w = n is XrUiButton bn ? controlWidth + e.NameWidth(bn) : n is XrUiToggle ? controlWidth : z.Width;
            Place(e, boxes, n, at, y + (height - z.Height) / 2, w, new XrUiSizeDp(w, z.Height), depth, allListItems);
            at += w;
        }
    }
}
