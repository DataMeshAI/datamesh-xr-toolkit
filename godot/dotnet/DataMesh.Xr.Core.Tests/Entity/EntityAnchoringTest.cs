// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Entity;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Solvers;
using Xunit;

namespace DataMesh.Xr.Tests.Entity;

/// <summary>Mirrors the highlight and arrow part of the Kotlin EntityAnchoringTest and HighlightAngleTest, with the same numbers.</summary>
[Collection(AllocationCollection.Name)]
public class EntityAnchoringTest
{
    private static readonly Vec3 Eye = new(0f, 1.6f, 0f);
    private static readonly Vec3 PumpAt = new(0f, 1.0f, -2.5f);
    private static readonly Vec3 PumpSize = new(0.6f, 0.9f, 0.6f);
    private static Pose3 Head(float yawDeg, float pitchDeg = 0f) => BesideAnchorTest.Head(yawDeg, pitchDeg);
    private static EntityFix Fix(FixConfidence c = FixConfidence.Locked, Vec3? at = null, bool noExtent = false) => BesideAnchorTest.Fix(c, at, noExtent);

    [Fact]
    public void HighlightTable()
    {
        foreach (HighlightStyle style in Enum.GetValues<HighlightStyle>())
        {
            EntityHighlight locked = EntityHighlight.Of(style, FixConfidence.Locked);
            EntityHighlight approx = EntityHighlight.Of(style, FixConfidence.Approximate);
            EntityHighlight lost = EntityHighlight.Of(style, FixConfidence.Lost);
            bool drawn = style != HighlightStyle.None;
            Assert.Equal(drawn, locked.Visible); Assert.False(locked.Dashed); Assert.False(locked.Captioned);
            Assert.Equal(drawn, approx.Visible); Assert.Equal(drawn, approx.Dashed); Assert.Equal(drawn, approx.Captioned);
            Assert.False(lost.Visible || lost.Dashed || lost.Captioned);
            Assert.Equal(style, locked.Style);
        }
        // An approximate fix is never drawn like a locked one.
        Assert.NotEqual(EntityHighlight.Of(HighlightStyle.Outline, FixConfidence.Approximate), EntityHighlight.Of(HighlightStyle.Outline, FixConfidence.Locked));
        Assert.False(EntityHighlight.Of(HighlightStyle.Glow, (EntityFix?)null).Visible);
        Assert.False(EntityHighlight.Of(HighlightStyle.Glow, new EntityFix(new Pose3(PumpAt), null, FixConfidence.Lost, 0)).Visible);
        Assert.True(EntityHighlight.Of(HighlightStyle.Glow, Fix(FixConfidence.Approximate)).Dashed);
    }

    [Fact]
    public void HighlightFrameSitsInFrontAndFacesTheEye()
    {
        HighlightFrame f = HighlightFrame.Of(Eye, Fix(), marginM: 0.05f)!.Value;
        Assert.Equal(-2.2f, f.Pose.Position.Z, 1e-4f); // the near face of a 0.6 m deep box at 2.5 m
        Assert.Equal(0.7f, f.WidthM, 1e-4f);
        Assert.Equal(1.0f, f.HeightM, 1e-4f);
        Assert.Equal(1f, f.Pose.Rotation.Rotate(new Vec3(0f, 0f, 1f)).Z, 1e-4f);
        // Turned 45 degrees about +Y, the box looks wider: its diagonal.
        var turned = new EntityFix(new Pose3(PumpAt, Quat.AxisAngle(Vec3.Up, KMath.Rad(45f))), PumpSize, FixConfidence.Locked, 0);
        Assert.Equal(2 * 0.6f * 0.70711f + 0.1f, HighlightFrame.Of(Eye, turned)!.Value.WidthM, 1e-3f);
        Assert.Null(HighlightFrame.Of(Eye, EntityFix.Lost(0)));
        Assert.Equal(0.4f, HighlightFrame.Of(Eye, Fix(noExtent: true), defaultExtentM: 0.3f)!.Value.WidthM, 1e-4f);
    }

    [Fact]
    public void HighlightFrameGivesSizesForAnAngleAtItsDistance()
    {
        HighlightFrame f = HighlightFrame.Of(Eye, Fix(), marginM: 0.05f)!.Value;
        Assert.Equal((f.Pose.Position - Eye).Length, f.DistanceM, 1e-5f);
        foreach (float d in new[] { 1f, 3f, 6f })
        {
            HighlightFrame g = HighlightFrame.Of(Eye, Fix(at: new Vec3(0f, 1.6f, -d - 0.3f)))!.Value;
            Assert.Equal(d, g.DistanceM, 1e-3f);
            float size = g.SizeForAngleM(0.2f);
            Assert.Equal(0.2, Math.Atan2(size, g.DistanceM) * 180.0 / Math.PI, 1e-4);
        }
        Assert.Equal(0f, f.SizeForAngleM(0f));
        // HighlightAngleTest: a far entity's line covers several times the metres of a near one's.
        float near = HighlightFrame.Of(Eye, Fix(at: new Vec3(0f, 1.6f, -1.55f), noExtent: false))!.Value.SizeForAngleM(0.2f);
        float far = HighlightFrame.Of(Eye, Fix(at: new Vec3(0f, 1.6f, -4.15f), noExtent: false))!.Value.SizeForAngleM(0.2f);
        Assert.True(far > 3f * near, $"{near} {far}");
    }

    [Fact]
    public void ArrowFollowsTheLocatorAsTheHeadTurns()
    {
        var locator = new FixedPoseLocator(new Dictionary<string, EntityFix> { ["pump"] = Fix(at: new Vec3(0f, 1.6f, -2.5f)) });
        var arrow = new EntityIndicator(new DirectionalIndicatorConfig(HalfFovHorizontalDeg: 25f, HalfFovVerticalDeg: 15f));
        Assert.False(arrow.Update(Head(0f), locator.Locate("pump")).OutOfView);
        Assert.False(arrow.Update(Head(20f), locator.Locate("pump")).OutOfView);
        IndicatorState right = arrow.Update(Head(40f), locator.Locate("pump"));
        Assert.True(right.OutOfView);
        Assert.Equal(0.9f, right.X, 1e-3f);
        Assert.Equal(0f, right.RotationDeg, 1e-3f);
        // Hysteresis: back at 23 degrees (inside 25, not inside 22) the arrow stays.
        Assert.True(arrow.Update(Head(23f), locator.Locate("pump")).OutOfView);
        Assert.False(arrow.Update(Head(21f), locator.Locate("pump")).OutOfView);
        // The entity moves behind the wearer on the left: the arrow points left.
        locator.Set("pump", Fix(at: new Vec3(-2f, 1.6f, 0.5f)));
        IndicatorState left = arrow.Update(Head(0f), locator.Locate("pump"));
        Assert.True(left.OutOfView && left.X < 0f);
        // Lost: the arrow hides, and does not come back toward the stale spot.
        locator.Set("pump", EntityFix.Lost(10));
        Assert.Equal(EntityIndicator.Hidden, arrow.Update(Head(0f), locator.Locate("pump")));
        Assert.Equal(EntityIndicator.Hidden, arrow.Update(Head(0f), null));
        // An approximate fix still shows the direction.
        locator.Set("pump", Fix(FixConfidence.Approximate, at: new Vec3(3f, 1.6f, 0f)));
        Assert.True(arrow.Update(Head(0f), locator.Locate("pump")).OutOfView);
    }

    [Fact]
    public void TheDefaultHalfAnglesAreKept()
    {
        var a = new EntityIndicator();
        Assert.Equal(new DirectionalIndicatorConfig(), a.Indicator.Config);
        Assert.False(a.Update(Head(28f), Fix(at: new Vec3(0f, 1.6f, -2.5f))).OutOfView);
        Assert.True(a.Update(Head(32f), Fix(at: new Vec3(0f, 1.6f, -2.5f))).OutOfView);
        Assert.Equal(new IndicatorState(false, 0f, -1f, -90f, new CardPlacement.Offset(0f, 0f)), EntityIndicator.Hidden);
    }

    [Fact]
    public void PerFrameCallsAllocateNothing()
    {
        var arrow = new EntityIndicator();
        EntityFix fix = Fix();
        Pose3[] heads = new Pose3[180];
        for (int i = 0; i < heads.Length; i++) heads[i] = Head(i * 2 - 180);
        Assert.Equal(0, EntityAllocation.PerCall(i => arrow.Update(heads[i % heads.Length], fix)));
        Assert.Equal(0, EntityAllocation.PerCall(i => EntityHighlight.Of(HighlightStyle.Outline, i % 2 == 0 ? fix : null)));
        Assert.Equal(0, EntityAllocation.PerCall(i => HighlightFrame.Of(heads[i % heads.Length].Position, fix)));
    }
}
