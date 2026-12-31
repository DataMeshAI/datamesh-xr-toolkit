// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using DataMesh.Xr.Entity;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using DataMesh.Xr.Tests.Spec;
using Xunit;

namespace DataMesh.Xr.Tests.Render;

/// <summary>
/// The slot poses beyond the ui-place cases (which pin the numbers to Kotlin's): invariants per slot and profile, the
/// cards and the renderer's own check, and the cases a fixture cannot pin (looking straight down, an entity dead ahead).
/// </summary>
public class XrUiPlacementTest
{
    private static readonly Vec3 Eye = new(0f, 1.6f, 0f);

    private static readonly string[] PumpViews = { "pump-overview", "pump-details", "pump-sensor", "pump-record", "pump-note" };

    private static Pose3 Head(float yawDeg = 0f, float pitchDeg = 0f) =>
        new(Eye, Quat.AxisAngle(Vec3.Up, yawDeg * MathF.PI / 180f) * Quat.AxisAngle(Vec3.Right, pitchDeg * MathF.PI / 180f));

    private static XrUiDoc Fixture(string name) => XrUiDoc.Parse(File.ReadAllBytes(Path.Combine(UiConformanceTest.UiDir, name + ".json"))).OrThrow();

    private static XrUiDoc Doc(string json) => XrUiDoc.Parse(json).OrThrow();

    private static LayoutLimits Limits(DeviceProfile device, RuleProfile? rule = null) => LayoutLimits.Of(rule ?? RuleProfiles.IndustrialGlasses, device).OrThrow();

    private static EntityFix Fix(Vec3 offset, float size = 0.3f) => new(new Pose3(Eye + offset), new Vec3(size, size, size), FixConfidence.Locked, 0L);

    [Fact]
    public void ThePumpViewsFitEveryBuiltInProfileFromSeveralHeadPoses()
    {
        foreach (DeviceProfile device in BuiltInDeviceProfiles.All)
        {
            LayoutLimits limits = Limits(device);
            foreach (string view in PumpViews)
            {
                foreach (Pose3 head in new[] { Head(), Head(40f, -15f), Head(-120f, 25f) })
                {
                    // With the pump's registry: the held Submit is sized with its name beside it.
                    XrUiPlacement p = XrUiPlacement.Place(Fixture(view), limits, head, null, null, null, PumpRegistry());
                    Assert.True(p.InBudget, $"{device.Id} {view}: {p}");
                    Assert.True(p.ClearOfKeepOut, $"{device.Id} {view}: {p}");
                    foreach (XrUiCardPose c in p.Cards)
                    {
                        Assert.NotNull(c.Pose);
                        Assert.InRange(c.DistanceM, (float)limits.PanelDistanceM.Start - 1e-4f, (float)limits.PanelDistanceM.EndInclusive + 1e-4f);
                        // The card faces the eye: its +Z points back at it.
                        Vec3 back = (Eye - c.Pose!.Value.Position).Normalized();
                        Assert.True(c.Pose.Value.Rotation.Rotate(new Vec3(0f, 0f, 1f)).Dot(back) > 0.95f, $"{device.Id} {view} #{c.Index}");
                    }
                }
            }
        }
    }

    [Fact]
    public void EachSlotGoesWhereTheRendererPutsIt()
    {
        LayoutLimits industrial = Limits(BuiltInDeviceProfiles.MetaQuest3);
        XrUiPlacement p = XrUiPlacement.Place(Fixture("slots"), industrial, Head());
        Assert.Equal(new[] { XrUiSlot.Below, XrUiSlot.Hand, XrUiSlot.World, XrUiSlot.Below }, p.Cards.Select(c => c.Slot));
        Assert.Null(p.Cards[1].Pose); // the hand card follows the hand
        Assert.Null(p.Cards[2].Pose); // IndustrialGlasses does not allow world cards
        Assert.True(double.IsNaN(p.Cards[1].LeftDeg));
        Assert.False(p.Cards[1].InView);
        // The two below cards are one row, left to right in document order, at the same height.
        Assert.True(p.Cards[0].RightDeg < p.Cards[3].LeftDeg);
        Assert.Equal(p.Cards[0].Pose!.Value.Position.Y, p.Cards[3].Pose!.Value.Position.Y, 4);

        LayoutLimits immersive = Limits(BuiltInDeviceProfiles.MetaQuest3, RuleProfiles.ImmersiveVR);
        XrUiCardPose world = XrUiPlacement.Place(Fixture("slots"), immersive, Head()).Cards[2];
        Assert.NotNull(world.Pose);
        Assert.Equal(1.5f, world.DistanceM, 4);
        // Its bottom edge's middle is at the keep-out above the centre of view; its corners come a little lower.
        Assert.InRange(world.BottomDeg, immersive.CentralKeepOutDeg - 1.0, immersive.CentralKeepOutDeg + 1e-3);
    }

    [Fact]
    public void WithinReachEveryCornerOfTheRowIsWithinArmsReach()
    {
        LayoutLimits limits = Limits(BuiltInDeviceProfiles.MetaQuest3);
        XrUiPlacement p = XrUiPlacement.Place(Fixture("pump-record"), limits, Head(), config: new XrUiPlacementConfig(WithinReach: true));
        XrUiCardPose c = p.Cards[0];
        Pose3 pose = c.Pose!.Value;
        foreach ((float x, float y) in new[] { (-1f, -1f), (-1f, 1f), (1f, -1f), (1f, 1f) })
        {
            Vec3 corner = pose.TransformPoint(new Vec3(x * c.WidthM / 2, y * c.HeightM / 2, 0f));
            Assert.True(corner.DistanceTo(Eye) <= limits.NearReachM + 1e-3, $"{corner.DistanceTo(Eye)} m");
        }
    }

    [Fact]
    public void LookingStraightDownTheHeadingComesFromTheTopOfTheHead()
    {
        // Straight down, the forward has no heading: the top of the head points ahead.
        Pose3 heading = SlotPlacer.Heading(Head(-60f, -90f));
        Pose3 expected = SlotPlacer.Heading(Head(-60f));
        Assert.True(heading.Forward.DistanceTo(expected.Forward) < 1e-3f, $"{heading.Forward} vs {expected.Forward}");
        // Straight up, the top of the head points behind.
        Assert.True(SlotPlacer.Heading(Head(-60f, 90f)).Forward.DistanceTo(expected.Forward) < 1e-3f);
    }

    [Fact]
    public void TheRowGoesOnTheLineOfSightToTheAnchoredEntity()
    {
        LayoutLimits limits = Limits(BuiltInDeviceProfiles.XrealAura);
        XrUiDoc doc = Fixture("pump-overview");
        EntityFix floor = Fix(new Vec3(0.6f, -1.2f, -5f));
        XrUiPlacement onEntity = XrUiPlacement.Place(doc, limits, Head(), _ => floor);
        XrUiPlacement onHeading = XrUiPlacement.Place(doc, limits, Head(), _ => floor, new XrUiPlacementConfig(Reference: XrUiPlacementReference.Heading));
        Assert.Equal(XrUiPlacementReference.AnchoredEntity, onEntity.Reference);
        Assert.Equal(XrUiPlacementReference.Heading, onHeading.Reference);
        Assert.True(onEntity.Cards[0].Pose!.Value.Position.Y < onHeading.Cards[0].Pose!.Value.Position.Y - 0.1f);
        // Measured from the line of sight, the card is where it was from the heading.
        Assert.Equal(onHeading.Cards[0].TopDeg, onEntity.Cards[0].TopDeg, 2);

        // An entity dead ahead at eye height: its line of sight is the heading, and it is still the reference.
        XrUiPlacement ahead = XrUiPlacement.Place(doc, limits, Head(), _ => Fix(new Vec3(0f, 0f, -3f)));
        Assert.Equal(XrUiPlacementReference.AnchoredEntity, ahead.Reference);

        // Lost, nearly overhead, or not found: the heading.
        Assert.Equal(XrUiPlacementReference.Heading, XrUiPlacement.Place(doc, limits, Head(), _ => EntityFix.Lost(0L)).Reference);
        Assert.Equal(XrUiPlacementReference.Heading, XrUiPlacement.Place(doc, limits, Head(), _ => Fix(new Vec3(0.1f, 3f, 0.1f))).Reference);
        Assert.Equal(XrUiPlacementReference.Heading, XrUiPlacement.Place(doc, limits, Head()).Reference);
    }

    [Fact]
    public void ABesideAnchorCardSitsBesideItsEntityAndOffTheRow()
    {
        LayoutLimits limits = Limits(BuiltInDeviceProfiles.MetaQuest3);
        XrUiDoc doc = Fixture("gauge-beside");
        var cfg = new XrUiPlacementConfig(Reference: XrUiPlacementReference.Heading);
        // The gauge right where the row goes: the row moves aside, nothing overlaps.
        XrUiPlacement p = XrUiPlacement.Place(doc, limits, Head(), a => a.Id == "a1" ? Fix(new Vec3(0.05f, -0.3f, -1f), 0.1f) : null, cfg);
        XrUiCardPose row = p.Cards[0], beside = p.Cards[1];
        Assert.Equal(XrUiSlot.BesideAnchor, beside.Slot);
        Assert.False(beside.InRowInstead, p.ToString());
        Assert.Empty(p.Notes);
        XrUiCardPose alone = XrUiPlacement.Place(doc, limits, Head(), null, cfg).Cards[0];
        Assert.True(Math.Abs((row.LeftDeg + row.RightDeg) / 2 - (alone.LeftDeg + alone.RightDeg) / 2) > 1.0, $"the row moved: {p}");
        bool overlap = row.LeftDeg < beside.RightDeg && beside.LeftDeg < row.RightDeg && row.BottomDeg < beside.TopDeg && beside.BottomDeg < row.TopDeg;
        Assert.False(overlap, p.ToString());
        Assert.True(p.InBudget, p.ToString());
    }

    [Fact]
    public void ABesideAnchorCardThatFitsNowhereGoesInTheRow()
    {
        LayoutLimits limits = Limits(BuiltInDeviceProfiles.XrealAura);
        var cfg = new XrUiPlacementConfig(Reference: XrUiPlacementReference.Heading);
        // A wide entity just ahead: its card fits on neither side within the Aura's field of view.
        var wide = new EntityFix(new Pose3(Eye + new Vec3(0f, -0.2f, -1f)), new Vec3(1.2f, 0.4f, 0.4f), FixConfidence.Locked, 0L);
        XrUiPlacement p = XrUiPlacement.Place(Fixture("gauge-beside"), limits, Head(), a => a.Id == "a1" ? wide : null, cfg);
        XrUiCardPose card = p.Cards[1];
        Assert.True(card.InRowInstead, p.ToString());
        Assert.Equal(XrUiSlot.BesideAnchor, card.Slot);
        Assert.True(card.ClearOfKeepOut && p.ClearOfKeepOut, p.ToString());
        Assert.Contains("card 1 (beside-anchor, anchor a1) fits on neither side", Assert.Single(p.Notes));
        Assert.True(card.TopDeg < 0 && p.Cards[0].TopDeg < 0, p.ToString());
        // The limits come from the field of view: half of it less a degree.
        Assert.Equal((float)(BuiltInDeviceProfiles.XrealAura.Display.FovVDeg!.Value / 2 - 1), limits.BesideAnchorConfig().MaxPitchFromGazeDeg, 3);
    }

    [Fact]
    public void ABesideAnchorCardWithoutAnEntityGoesInTheRowAsABelowCard()
    {
        LayoutLimits limits = Limits(BuiltInDeviceProfiles.XrealAura);
        foreach (EntityFix? fix in new[] { null, EntityFix.Lost(0L) })
        {
            XrUiPlacement p = XrUiPlacement.Place(Fixture("gauge-beside"), limits, Head(), _ => fix);
            XrUiCardPose below = p.Cards[0], beside = p.Cards[1];
            Assert.Equal(XrUiSlot.Below, below.Slot);
            Assert.Equal(XrUiSlot.BesideAnchor, beside.Slot);
            // In the band beside the row's other card (document order), level with it, the keep-out applied: as when it
            // fits beside its entity on neither side.
            Assert.True(beside.InRowInstead, p.ToString());
            Assert.Equal(below.Pose!.Value.Position.Y, beside.Pose!.Value.Position.Y, 3);
            Assert.True(below.RightDeg < beside.LeftDeg, p.ToString());
            Assert.True(beside.NearestToCentreDeg >= limits.CentralKeepOutDeg - 1e-3, p.ToString());
            Assert.Equal("card 1 (beside-anchor, anchor a1): its entity is not found; placed in the below row", Assert.Single(p.Notes));
            Assert.True(p.InBudget && p.ClearOfKeepOut, p.ToString());
        }
    }

    [Fact]
    public void TheCardsAreTheRenderersAndAKitNodeNeedsAFallback()
    {
        var issues = new List<XrUiIssue>();
        List<XrUiRenderCard> cards = XrUiCards.Of(Fixture("validate-kit-no-fallback"), XrUiSlot.Below, issues);
        XrUiIssue issue = Assert.Single(issues);
        Assert.Equal(XrUiCards.Unsupported, issue.Code);
        Assert.Equal("root.children[0].type", issue.Path);
        Assert.Equal(XrUiSeverity.Error, issue.Severity);
        Assert.Single(cards); // the beside-anchor card; the kit node shows nothing

        issues.Clear();
        XrUiDoc fallbacks = Doc("""
            {"schema":"datamesh-xr-ui/1.0","id":"f","kits":["industrial/1.0"],"root":{"type":"column","children":[
              {"type":"industrial.trend","fallback":{"type":"text","role":"caption","text":"Rising"}},
              {"type":"industrial.cutaway","fallback":{"type":"card","slot":"dock","children":[{"type":"hint","text":"No cutaway"}]}},
              {"type":"card","children":[{"type":"industrial.gauge","fallback":{"type":"status","level":"normal","text":"OK"}}]}]}}
            """);
        cards = XrUiCards.Of(fallbacks, XrUiSlot.Below, issues);
        Assert.Empty(issues);
        Assert.Equal(new[] { XrUiSlot.Below, XrUiSlot.Dock, XrUiSlot.Below }, cards.Select(c => c.Slot));
        Assert.IsType<XrUiText>(Assert.Single(cards[0].Children));
        Assert.IsType<XrUiStatus>(XrUiCards.Shown(cards[2].Children[0]));
    }

    private static XrActionRegistry PumpRegistry()
    {
        var r = new XrActionRegistry();
        foreach (string id in new[] { "view.sensor", "view.details", "view.note", "view.record", "view.overview" })
            r.Register(new XrAction(id, XrUiConfirm.None, _ => { }));
        return r.Register(new XrAction("record.submit", XrUiConfirm.Hold, "Submit record", _ => { }));
    }
}
