// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using DataMesh.Xr.Tests.Spec;
using Xunit;

namespace DataMesh.Xr.Tests.Render;

/// <summary>
/// <see cref="XrUiViewTransition"/>, as Kotlin's <c>XrUiViewTransitionTest</c>: a new view waits for the hands (queue and
/// timeout), the old view's claims are released, same-ID nodes are kept, and the new cards fade in. The
/// <c>view-transition</c> conformance cases pin the same logic to Kotlin's.
/// </summary>
public class XrUiViewTransitionTest
{
    private static readonly LayoutLimits Limits = LayoutLimits.Of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).OrThrow();
    private static readonly IReadOnlySet<string> None = new HashSet<string>();
    private static readonly Pose3 Head = new(new Vec3(0f, 1.6f, 0f));

    private static XrUiDoc Fixture(string name) => XrUiDoc.Parse(File.ReadAllBytes(Path.Combine(UiConformanceTest.UiDir, name + ".json"))).OrThrow();

    [Fact]
    public void TheFirstViewIsShownAtOnceWithoutAFade()
    {
        var tr = new XrUiViewTransition();
        Assert.True(tr.Submit("a", new HashSet<string> { "action:x" }));
        Assert.Equal("a", tr.ShownId);
        Assert.Null(tr.PendingId);
        Assert.Equal(1f, tr.Fade(0));
        Assert.False(tr.Update(0, busy: true));
    }

    [Fact]
    public void AViewWaitsWhileAHandIsBusyAndOnlyTheLatestIsKept()
    {
        var tr = new XrUiViewTransition();
        tr.Submit("a", None);
        Assert.False(tr.Submit("b", None));
        Assert.False(tr.Update(0, busy: true));
        Assert.Equal("a", tr.ShownId);
        Assert.Equal("b", tr.PendingId);
        tr.Submit("c", None);
        Assert.False(tr.Update(500, busy: true));
        Assert.Equal("c", tr.PendingId);
        Assert.True(tr.Update(516));
        Assert.Equal("c", tr.ShownId);
        Assert.Null(tr.PendingId);
        Assert.False(tr.Forced);
        Assert.False(tr.Update(532));
    }

    [Fact]
    public void AHandHeldPastDeferMaxMsForcesTheSwapCountedFromTheFirstViewQueued()
    {
        var tr = new XrUiViewTransition();
        tr.Submit("a", None);
        tr.Submit("b", None);
        Assert.False(tr.Update(1000, busy: true));
        tr.Submit("c", None);
        Assert.False(tr.Update(2999, busy: true));
        Assert.True(tr.Update(3000, busy: true));
        Assert.Equal("c", tr.ShownId);
        Assert.True(tr.Forced);
    }

    [Fact]
    public void AnOwnerInTheArbiterIsABusyHand()
    {
        var arbiter = new InputArbiter();
        var tr = new XrUiViewTransition(arbiter: arbiter);
        tr.Submit("a", None);
        arbiter.Claim(HandSide.Left, "other engine", 0, 1f);
        tr.Submit("b", None);
        Assert.True(tr.HandsBusy);
        Assert.False(tr.Update(0));
        arbiter.Release(HandSide.Left, "other engine");
        Assert.True(tr.Update(16));
    }

    [Fact]
    public void ConfigIsChecked()
    {
        Assert.Throws<ArgumentException>(() => new XrUiViewTransitionConfig(deferMaxMs: -1));
        Assert.Throws<ArgumentException>(() => new XrUiViewTransitionConfig(fadeMs: -1));
        Assert.Throws<ArgumentException>(() => new XrUiViewTransitionConfig(maxJumpDeg: -0.1));
        var d = new XrUiViewTransitionConfig();
        Assert.Equal(2000L, d.DeferMaxMs);
        Assert.Equal(200L, d.FadeMs);
        Assert.Equal(2.0, d.MaxJumpDeg);
    }

    [Fact]
    public void TheSwapReleasesTheOldViewsClaimsOnBothHandsAndNoOtherEngines()
    {
        var arbiter = new InputArbiter();
        var tr = new XrUiViewTransition(arbiter: arbiter);
        object oldEngines = new(), menu = new();
        tr.Submit("a", None);
        tr.Own(oldEngines);
        arbiter.Claim(HandSide.Right, oldEngines, 0, 0.5f, engaged: true);
        arbiter.Claim(HandSide.Left, menu, 10, 0.3f, engaged: true);
        tr.Submit("b", None);
        Assert.False(tr.Update(0));
        Assert.True(tr.Update(2000));
        Assert.Null(arbiter.Owner(HandSide.Right));
        Assert.Same(menu, arbiter.Owner(HandSide.Left));
        // The new view's owners are its own: an old owner registered before the swap is not released again.
        arbiter.Claim(HandSide.Right, oldEngines, 0, 0.5f);
        arbiter.Release(HandSide.Left, menu);
        tr.Submit("c", None);
        Assert.False(tr.Update(2016));
        arbiter.Release(HandSide.Right, oldEngines);
        Assert.True(tr.Update(2032));
    }

    [Fact]
    public void ClearReleasesTheOwnersAndShowsTheNextViewAtOnce()
    {
        var arbiter = new InputArbiter();
        var tr = new XrUiViewTransition(arbiter: arbiter);
        object engines = new();
        tr.Submit("a", None);
        tr.Own(engines);
        arbiter.Claim(HandSide.Left, engines, 0, 0.5f, engaged: true);
        tr.Clear();
        Assert.Null(arbiter.Owner(HandSide.Left));
        Assert.Null(tr.ShownId);
        Assert.True(tr.Submit("b", None));
    }

    [Fact]
    public void NodeIdsAreTheIdsTheNodesCarry()
    {
        Assert.Equal(new[] { "action:view.details", "action:view.record", "card:below:anchor:a1" },
            XrUiViewTransition.NodeIds(Fixture("pump-overview")).OrderBy(s => s, StringComparer.Ordinal));
        Assert.Equal(new[] { "action:record.submit", "action:view.note", "action:view.overview", "card:below:anchor:a1" },
            XrUiViewTransition.NodeIds(Fixture("pump-record")).OrderBy(s => s, StringComparer.Ordinal));
    }

    [Fact]
    public void AKeyTwoNodesShareIdentifiesNeither()
    {
        const string json = """
            {"schema":"datamesh-xr-ui/1.0","id":"twice","root":{"type":"column","children":[
              {"type":"card","children":[{"type":"button","label":"Back","action":"view.overview"},
                                         {"type":"button","label":"Note","action":"view.note"}]},
              {"type":"card","children":[{"type":"button","label":"Back again","action":"view.overview"},
                                         {"type":"value","label":"Temperature","bind":"data:pump-b.temp"}]}]}}
            """;
        Assert.Equal(new[] { "action:view.note", "card:below:action:view.note", "card:below:data:pump-b.temp", "data:pump-b.temp" },
            XrUiViewTransition.NodeIds(XrUiDoc.Parse(json).OrThrow()).OrderBy(s => s, StringComparer.Ordinal));
    }

    [Fact]
    public void RetainedAreTheIdsInBothViews()
    {
        var tr = new XrUiViewTransition();
        tr.Submit(Fixture("pump-record"));
        tr.Submit(Fixture("pump-note"));
        Assert.True(tr.Update(0));
        var expected = XrUiViewTransition.NodeIds(Fixture("pump-record")).Intersect(XrUiViewTransition.NodeIds(Fixture("pump-note")));
        Assert.Equal(expected.OrderBy(s => s, StringComparer.Ordinal), tr.Retained.OrderBy(s => s, StringComparer.Ordinal));
    }

    private static (XrUiPlacement Placement, string?[] Ids) Placed(XrUiDoc d, XrUiPlacementConfig? config = null)
    {
        XrUiPlacement p = XrUiPlacement.Place(d, Limits, Head, config: config);
        string?[] cards = XrUiViewTransition.Ids(XrUiCards.Of(d, Limits.DefaultSlot, new List<XrUiIssue>())).Cards;
        Assert.Equal(p.Cards.Count, cards.Length);
        return (p, cards);
    }

    private static double JumpDeg(XrUiCardPose a, XrUiCardPose b)
    {
        Vec3 u = (a.Pose!.Value.Position - Head.Position).Normalized(), v = (b.Pose!.Value.Position - Head.Position).Normalized();
        return Math.Acos(Math.Clamp((double)u.Dot(v), -1.0, 1.0)) * 180 / Math.PI;
    }

    /// <summary>The row lowered by <paramref name="deg"/> from where it goes by default.</summary>
    private static XrUiPlacementConfig Lowered(XrUiDoc d, double deg) =>
        XrUiPlacementConfig.Default with { RowTopDeg = Math.Abs(Placed(d).Placement.Cards[0].TopDeg) + deg };

    [Fact]
    public void ACardInBothViewsKeepsItsPoseWithinMaxJumpDeg()
    {
        XrUiDoc record = Fixture("pump-record");
        var (a, aIds) = Placed(record);
        var (b, bIds) = Placed(record, Lowered(record, 1.0));
        double jump = JumpDeg(a.Cards[0], b.Cards[0]);
        Assert.InRange(jump, 0.5, 2.0);
        var (kept, keeps) = XrUiViewTransition.Settle(a, aIds, b, bIds, 2.0);
        Assert.True(keeps[0]);
        Assert.Equal(a.Cards[0].Pose, kept.Cards[0].Pose);
        // Moved farther than maxJumpDeg: drawn as new, where it is placed.
        var (far, farIds) = Placed(record, Lowered(record, 5.0));
        Assert.True(JumpDeg(a.Cards[0], far.Cards[0]) > 2.0);
        var (moved, keeps2) = XrUiViewTransition.Settle(a, aIds, far, farIds, 2.0);
        Assert.False(keeps2[0]);
        Assert.Equal(far.Cards[0].Pose, moved.Cards[0].Pose);
        // No view before, or another centre of view: nothing kept.
        Assert.False(XrUiViewTransition.Settle(null, Array.Empty<string?>(), b, bIds, 2.0).Keeps[0]);
        XrUiPlacement turned = XrUiPlacement.Place(record, Limits, new Pose3(Head.Position, Quat.AxisAngle(Vec3.Up, 0.01f)));
        Assert.False(XrUiViewTransition.Settle(a, aIds, turned, aIds, 2.0).Keeps[0]);
    }

    [Fact]
    public void ACardWithAnotherIdOrSizeIsNotKept()
    {
        var (a, aIds) = Placed(Fixture("pump-record"));
        var (b, bIds) = Placed(Fixture("pump-overview"));
        Assert.DoesNotContain(true, XrUiViewTransition.Settle(a, aIds, b, bIds, 2.0).Keeps);
        var (c, _) = Placed(Fixture("pump-note"));
        Assert.NotEqual(a.Cards[0].SizeDp, c.Cards[0].SizeDp);
        Assert.False(XrUiViewTransition.Settle(a, aIds, c, aIds.Take(1).ToArray(), 90.0).Keeps[0]);
    }

    private static XrUiDoc TwoCards(string text) => XrUiDoc.Parse(
        "{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"two\",\"root\":{\"type\":\"column\",\"children\":[" +
        "{\"type\":\"card\",\"children\":[{\"type\":\"button\",\"label\":\"Back\",\"action\":\"view.overview\"}]}," +
        "{\"type\":\"card\",\"children\":[{\"type\":\"text\",\"text\":\"" + text + "\"},{\"type\":\"button\",\"label\":\"Note\",\"action\":\"view.note\"}]}]}}").OrThrow();

    [Fact]
    public void AKeptCardNeverOverlapsANeighbourPlacedAnew()
    {
        var (a, aIds) = Placed(TwoCards("Short"));
        bool sawOverlapDropped = false;
        for (int n = 1; n <= 40; n++)
        {
            var (b, bIds) = Placed(TwoCards("Wider " + new string('w', n)));
            var (kept, keeps) = XrUiViewTransition.Settle(a, aIds, b, bIds, 2.0);
            for (int i = 0; i < keeps.Length; i++)
            {
                for (int k = 0; k < keeps.Length; k++)
                {
                    if (i == k || !keeps[i] || keeps[k]) continue;
                    XrUiCardPose p = kept.Cards[i], q = kept.Cards[k];
                    bool apart = Math.Min(p.RightDeg, p.LeftDeg) >= Math.Max(q.RightDeg, q.LeftDeg) || Math.Min(q.RightDeg, q.LeftDeg) >= Math.Max(p.RightDeg, p.LeftDeg);
                    Assert.True(apart, $"{n}: kept card {i} overlaps card {k}");
                }
            }
            // The Back card moved less than maxJumpDeg but its old place is under the grown neighbour.
            if (!keeps[0] && JumpDeg(a.Cards[0], b.Cards[0]) <= 2.0) sawOverlapDropped = true;
        }
        Assert.True(sawOverlapDropped, "no width made the neighbour reach the kept card");
    }

    [Fact]
    public void TheNewViewFadesInOverFadeMsAndKeptCardsDoNot()
    {
        var tr = new XrUiViewTransition();
        tr.Submit("a", None);
        tr.Submit("b", None);
        Assert.True(tr.Update(1000));
        Assert.Equal(0f, tr.Fade(1000));
        Assert.Equal(0.5f, tr.Fade(1100), 1e-6f);
        Assert.Equal(1f, tr.Fade(1200));
        Assert.Equal(1f, tr.Alpha(keeps: true, timeMs: 1000));
        var none = new XrUiViewTransition(new XrUiViewTransitionConfig(fadeMs: 0));
        none.Submit("a", None);
        none.Submit("b", None);
        none.Update(0);
        Assert.Equal(1f, none.Fade(0));
    }

    [Fact]
    public void NoneSwapsAtOnceWithoutAFadeEvenWithAHandBusy()
    {
        var tr = new XrUiViewTransition(XrUiViewTransition.None.Config);
        tr.Submit("a", None);
        tr.Submit("b", None);
        Assert.True(tr.Update(0, busy: true));
        Assert.Equal(1f, tr.Fade(0));
    }
}
