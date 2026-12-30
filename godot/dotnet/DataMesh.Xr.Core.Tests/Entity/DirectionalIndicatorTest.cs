// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Solvers;
using Xunit;

namespace DataMesh.Xr.Tests.Entity;

/// <summary>Mirrors the Kotlin DirectionalIndicatorTest: out of view with hysteresis, edge position, rotation, head roll, behind.</summary>
public class DirectionalIndicatorTest
{
    private static readonly Vec3 Eye = new(0f, 1.6f, 0f);
    private static readonly Pose3 Head = new(Eye, Quat.Identity);

    /// <summary>A point 2 m away, <paramref name="yawDeg"/> left of ahead (negative = right) and <paramref name="pitchDeg"/> up.</summary>
    private static Vec3 Dir(float yawDeg, float pitchDeg = 0f)
    {
        float y = KMath.Rad(yawDeg), p = KMath.Rad(pitchDeg);
        return Eye + new Vec3(-KMath.Sin(y) * KMath.Cos(p), KMath.Sin(p), -KMath.Cos(y) * KMath.Cos(p)) * 2f;
    }

    [Fact]
    public void TargetAheadIsInView()
    {
        IndicatorState s = new DirectionalIndicator().Update(Head, Dir(0f));
        Assert.False(s.OutOfView);
        Assert.Equal(0f, s.Offset.Yaw, 1e-3f);
    }

    [Fact]
    public void TargetToTheRightPutsTheArrowOnTheRightEdgePointingRight()
    {
        IndicatorState s = new DirectionalIndicator().Update(Head, Dir(-60f));
        Assert.True(s.OutOfView);
        Assert.Equal(0.9f, s.X, 1e-4f);
        Assert.Equal(0f, s.Y, 1e-4f);
        Assert.Equal(0f, s.RotationDeg, 1e-3f);
    }

    [Fact]
    public void TargetToTheLeftPointsLeft()
    {
        IndicatorState s = new DirectionalIndicator().Update(Head, Dir(60f));
        Assert.Equal(-0.9f, s.X, 1e-4f);
        Assert.Equal(180f, MathF.Abs(s.RotationDeg), 1e-3f);
    }

    [Fact]
    public void TargetAbovePutsTheArrowOnTheTopEdgePointingUp()
    {
        IndicatorState s = new DirectionalIndicator().Update(Head, Dir(0f, 45f));
        Assert.True(s.OutOfView);
        Assert.Equal(0f, s.X, 1e-4f);
        Assert.Equal(0.9f, s.Y, 1e-4f);
        Assert.Equal(90f, s.RotationDeg, 1e-3f);
    }

    [Fact]
    public void DiagonalTargetsMeetTheCornerSide()
    {
        IndicatorState s = new DirectionalIndicator().Update(Head, Dir(-35f, -40f));
        Assert.True(s.OutOfView);
        Assert.Equal(-0.9f, s.Y, 1e-4f);
        Assert.True(s.X > 0f && s.X < 0.9f);
        Assert.True(s.RotationDeg < 0f && s.RotationDeg > -90f);
    }

    [Fact]
    public void HysteresisHoldsTheArrowNearTheEdge()
    {
        var ind = new DirectionalIndicator(new DirectionalIndicatorConfig(HalfFovHorizontalDeg: 30f, HysteresisDeg: 3f));
        Assert.False(ind.Update(Head, Dir(-29f)).OutOfView);
        Assert.True(ind.Update(Head, Dir(-31f)).OutOfView);
        Assert.True(ind.Update(Head, Dir(-28f)).OutOfView); // inside the limit, not past the hysteresis
        Assert.False(ind.Update(Head, Dir(-26f)).OutOfView);
        Assert.False(ind.Update(Head, Dir(-29f)).OutOfView);
    }

    [Fact]
    public void HeadRollIsInTheHeadFrame()
    {
        // The head rolled 90 degrees about +Z: its right points up, so a target to the world's right is below its gaze.
        var rolled = new Pose3(Eye, Quat.AxisAngle(new Vec3(0f, 0f, 1f), KMath.Rad(90f)));
        IndicatorState s = new DirectionalIndicator().Update(rolled, Dir(-60f));
        Assert.True(s.OutOfView);
        Assert.Equal(0f, s.X, 1e-3f);
        Assert.Equal(-0.9f, s.Y, 1e-3f);
    }

    [Fact]
    public void TargetBehindKeepsItsSideThroughJitter()
    {
        var ind = new DirectionalIndicator();
        Assert.True(ind.Update(Head, Dir(-120f)).X > 0f);
        Assert.True(ind.Update(Head, Dir(-170f)).X > 0f);
        foreach (float yaw in new[] { 179f, -179f, 178f, -178.5f, 179.5f })
        {
            IndicatorState s = ind.Update(Head, Dir(yaw));
            Assert.True(s.X > 0f, $"yaw {yaw}");
            Assert.True(s.OutOfView);
        }
        Assert.True(ind.Update(Head, Dir(140f)).X < 0f);
    }

    [Fact]
    public void TargetStraightBehindWithNoHistoryStillGetsASide()
    {
        IndicatorState s = new DirectionalIndicator().Update(Head, Dir(180f));
        Assert.True(s.OutOfView);
        Assert.Equal(0.9f, MathF.Max(MathF.Abs(s.X), MathF.Abs(s.Y)), 1e-4f);
    }

    [Fact]
    public void EdgeInsetZeroIsOnTheEdge() =>
        Assert.Equal(1f, DirectionalIndicator.Edge(new CardPlacement.Offset(-90f, 0f), true, new DirectionalIndicatorConfig(EdgeInset: 0f)).X, 1e-5f);

    [Fact]
    public void ResetForgetsHysteresis()
    {
        var ind = new DirectionalIndicator();
        ind.Update(Head, Dir(-31f));
        ind.Reset();
        Assert.False(ind.Update(Head, Dir(-28.5f)).OutOfView);
    }

    [Fact]
    public void WrapAndOffsets()
    {
        Assert.Equal(180f, CardPlacement.Wrap(-180f));
        Assert.Equal(-170f, CardPlacement.Wrap(190f));
        Assert.Equal(10f, CardPlacement.Wrap(370f));
        Assert.True(new CardPlacement.Offset(31f, 0f).IsOutOfView);
        Assert.False(new CardPlacement.Offset(29f, 19f).IsOutOfView);
    }
}
