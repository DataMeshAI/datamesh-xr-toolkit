// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Kit.Game;
using Xunit;

namespace DataMesh.Xr.Tests;

/// <summary>The game kit's stick shaping and flight sticks (the conformance cases cover the recordings).</summary>
public class StickShapingTest
{
    private static readonly AxisShape Plain = new();

    [Fact]
    public void DefaultShapesEqualTheSticksOwnAxes()
    {
        var config = new PinchDragStickConfig { CrossConeX = 0.45f, CrossConeY = 0.3f };
        var frame = new Pose3(Vec3.Zero, Quat.AxisAngle(Vec3.Up, 0.4f));
        var stick = new PinchDragStick(config);
        AxisShape x = new(CrossCone: 0.45f), y = new(CrossCone: 0.3f);
        long t = 0;
        stick.Update(TestHands.Pinch(new Vec3(0f, 1f, -0.3f), 0.005f), t, frame);
        for (int k = 1; k <= 30; k++)
        {
            t += 33;
            StickState s = stick.Update(TestHands.Pinch(new Vec3(0.002f * k, 1f + 0.0015f * k, -0.3f + 0.0005f * k), 0.005f), t, frame);
            Vec3 shaped = StickShaping.Shape(s.Offset, frame.Rotation, x, y, Plain);
            Assert.Equal(s.Axes.X, shaped.X, 1e-5f);
            Assert.Equal(s.Axes.Y, shaped.Y, 1e-5f);
            Assert.Equal(s.Axes.Z, shaped.Z, 1e-5f);
        }
    }

    [Fact]
    public void ExpoAndOwnTravelPerAxis()
    {
        var yaw = new AxisShape(0.07f, 0.015f, 0f, 0.5f);
        Assert.Equal(0f, StickShaping.Axis(0.014f, 0f, yaw));
        Assert.Equal(1f, StickShaping.Axis(0.07f, 0f, yaw), 1e-5f);
        float half = (0.0425f - 0.015f) / 0.055f;
        Assert.Equal(half * (0.5f + 0.5f * half * half), StickShaping.Axis(0.0425f, 0f, yaw), 1e-5f);
        Assert.Equal(0f, StickShaping.Shape(new Vec3(0.022f, 0.06f, 0f), Quat.Identity, new AxisShape(CrossCone: 0.45f), Plain, Plain).X);
    }

    [Fact]
    public void RadialKeepsTheDirection()
    {
        Vec3 r = StickShaping.Radial(new Vec3(0.03f, 0.05f, 0.03f), Quat.Identity, Plain);
        float length = MathF.Sqrt(2 * 0.03f * 0.03f), amount = (length - 0.008f) / 0.052f;
        Assert.Equal(amount / MathF.Sqrt(2f), r.X, 1e-5f);
        Assert.Equal(r.X, r.Z, 1e-6f);
        Assert.Equal(0f, r.Y);
        Assert.Equal(Vec3.Zero, StickShaping.Radial(new Vec3(0.005f, 0f, -0.005f), Quat.Identity, Plain) with { });
    }

    [Fact]
    public void LostHandGivesZeroAtOnceAndAShortLossCarriesOn()
    {
        var sticks = new FlightSticks();
        long t = 0;
        var start = new Vec3(-0.2f, 1f, -0.4f);
        FlightAxes Step(Vec3? p) { t += 33; return sticks.Update(new HandsFrame(Left: p is Vec3 v ? TestHands.Pinch(v, 0.005f, HandSide.Left) : null, TimeMs: t)); }
        Step(start);
        FlightAxes a = default;
        for (int k = 0; k < 30; k++) a = Step(start + new Vec3(0f, 0.06f, 0f));
        Assert.True(a.Throttle > 0.8f && a.LeftActive, a.ToString());
        FlightAxes lost = Step(null);
        Assert.True(lost.LeftActive);
        Assert.Equal(0f, lost.Throttle);
        Assert.True(Step(start + new Vec3(0f, 0.06f, 0f)).Throttle > 0.8f);
        for (int k = 0; k < 13; k++) Step(null);
        for (int k = 0; k < 5; k++) a = Step(start + new Vec3(0f, 0.06f, 0f));
        Assert.False(a.LeftActive);
    }

    [Fact]
    public void Mode2HandsKeepsTheToolkitsPinchDefault()
    {
        FlightSticksConfig c = FlightSticks.Mode2Hands;
        Assert.Equal(0.02f, c.Left.Pinch.PinchM);
        Assert.Equal(3f, c.Left.SmoothingHz);
        Assert.Equal(new AxisShape(0.07f, 0.015f, 0.45f, 0.5f), c.Yaw);
        Assert.NotNull(c.RightRadial);
    }
}
