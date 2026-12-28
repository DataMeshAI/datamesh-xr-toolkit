// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

using System;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using Xunit;

namespace DataMesh.Xr.Tests;

public class PinchDragStickTest
{
    private static readonly Vec3 Start = new(0.2f, 1.1f, -0.3f);
    private const float Gap = 0.01f;

    private static HandFrame At(Vec3 offset, float gap = Gap) => TestHands.Pinch(Start + offset, gap);

    /// <summary>Pinches at the start, then holds the hand at <paramref name="offset"/> for <paramref name="ms"/> at 60 Hz.</summary>
    private static StickState Drag(PinchDragStick stick, Vec3 offset, long ms = 2000, Pose3? frame = null)
    {
        stick.Update(At(Vec3.Zero), 0, frame);
        StickState s = default;
        for (long t = 16; t <= ms; t += 16) s = stick.Update(At(offset), t, frame);
        return s;
    }

    [Fact]
    public void PinchStartsAStickAtThePinchPoint()
    {
        var stick = new PinchDragStick();
        Assert.Equal(StickState.Inactive, stick.Update(At(Vec3.Zero, 0.05f), 0));
        StickState s = stick.Update(At(Vec3.Zero), 16);
        Assert.True(s.Active);
        Assert.True(s.Anchor!.Value.DistanceTo(TestHands.Point(Start, Gap)) < 1e-6f);
        Assert.Equal(Vec3.Zero, s.Offset);
        Assert.Equal(Vec3.Zero, s.Axes);
    }

    [Fact]
    public void DragConvergesAndShapesAxes()
    {
        // 0.034 m right: (0.034 - 0.008) / (0.06 - 0.008) = 0.5.
        StickState s = Drag(new PinchDragStick(), new Vec3(0.034f, 0f, 0f));
        Assert.Equal(0.034f, s.Offset.X, 4);
        Assert.Equal(0.5f, s.Axes.X, 3);
        Assert.Equal(0f, s.Axes.Y);
        // Beyond the travel: clamped to -1.
        Assert.Equal(-1f, Drag(new PinchDragStick(), new Vec3(0f, -0.1f, 0f)).Axes.Y, 4);
        // Inside the dead zone: 0.
        Assert.Equal(0f, Drag(new PinchDragStick(), new Vec3(0f, 0f, 0.007f)).Axes.Z);
    }

    [Fact]
    public void AxesAreRelativeToTheFrame()
    {
        // The frame turned 90 degrees left about Y: its +X is world -Z. Dragging toward world -Z is +X in the frame.
        var frame = new Pose3(Vec3.Zero, Quat.AxisAngle(Vec3.Up, MathF.PI / 2));
        StickState s = Drag(new PinchDragStick(), new Vec3(0f, 0f, -0.06f), frame: frame);
        Assert.Equal(1f, s.Axes.X, 3);
        Assert.Equal(0f, s.Axes.Z, 3);
    }

    [Fact]
    public void CrossConeSuppressesTheOtherAxis()
    {
        var offset = new Vec3(0.012f, 0.05f, 0f);
        Assert.True(Drag(new PinchDragStick(), offset).Axes.X > 0f);
        // CrossConeX 0.3: the X dead zone becomes 0.3 * 0.05 = 0.015 > 0.012.
        Assert.Equal(0f, Drag(new PinchDragStick(new PinchDragStickConfig() with { CrossConeX = 0.3f }), offset).Axes.X);
    }

    /// <summary>Pinches at the start, then holds the hand at each offset for a second; returns the last state of each.</summary>
    private static StickState[] Path(PinchDragStick stick, params Vec3[] offsets)
    {
        stick.Update(At(Vec3.Zero), 0);
        var states = new StickState[offsets.Length];
        long t = 0;
        for (int i = 0; i < offsets.Length; i++)
            for (int k = 0; k < 63; k++) states[i] = stick.Update(At(offsets[i]), t += 16);
        return states;
    }

    [Fact]
    public void OvershootMustBeUndoneByDefault()
    {
        var stick = new PinchDragStick();
        StickState[] s = Path(stick, new Vec3(0.12f, 0f, 0f), new Vec3(0.08f, 0f, 0f));
        Assert.Equal(1f, s[0].Axes.X);
        Assert.Equal(1f, s[1].Axes.X);
        Assert.Equal(Vec3.Zero, stick.Center);
    }

    [Fact]
    public void FollowHandEasesTheStickAsSoonAsTheHandTurnsBack()
    {
        var stick = new PinchDragStick { FollowHand = true };
        // Out 12 cm: the centre follows to 6 cm. Back 2.6 cm: (34 - 8) / (60 - 8) = 0.5 is left. Past the pinch start
        // the centre stays there, so 3.4 cm to the left is -0.5.
        StickState[] s = Path(stick, new Vec3(0.12f, 0f, 0f), new Vec3(0.094f, 0f, 0f), new Vec3(0.03f, 0f, 0f), new Vec3(-0.034f, 0f, 0f));
        Assert.Equal(1f, s[0].Axes.X, 3);
        Assert.Equal(0.5f, s[1].Axes.X, 3);
        Assert.Equal(0f, s[2].Axes.X);
        Assert.Equal(-0.5f, s[3].Axes.X, 3);
        Assert.Equal(0.094f, s[1].Offset.X, 4);
        Assert.Equal(0f, stick.Center.X, 5);
    }

    [Fact]
    public void FollowHandChangesNothingWithinTheTravel()
    {
        Vec3[] offsets = { new(0.05f, 0.02f, -0.03f), new(0.01f, -0.04f, 0.05f), new(-0.055f, 0f, 0f) };
        PinchDragStickConfig config = new PinchDragStickConfig() with { CrossConeY = 0.3f, CrossConeX = 0.45f };
        var following = new PinchDragStick(config) { FollowHand = true };
        Assert.Equal(Path(new PinchDragStick(config), offsets), Path(following, offsets));
        Assert.Equal(Vec3.Zero, following.Center);
    }

    [Fact]
    public void OpeningFingersFreezeTheDragAtMostOpeningFreezeMs()
    {
        var stick = new PinchDragStick();
        Drag(stick, Vec3.Zero, 200);
        // Fingers open fast (0.5 m/s) while the pinch point drops: frozen for up to 120 ms.
        float gap = Gap;
        StickState s = default;
        for (long t = 216; t <= 296; t += 16)
        {
            gap += 0.008f / 2f; // keeps below the 0.035 release for the whole window
            s = stick.Update(TestHands.Pinch(Start + new Vec3(0f, gap - Gap, 0f), gap), t);
            Assert.True(s.Active);
        }
        Assert.True(s.Offset.Length < 1e-4f, $"drag should stay frozen, was {s.Offset}");
        for (long t = 312; t <= 360; t += 16) s = stick.Update(TestHands.Pinch(Start + new Vec3(0f, gap - Gap, 0f), gap), t);
        Assert.True(s.Offset.Length > 1e-3f, $"drag should follow again, was {s.Offset}");
    }

    [Fact]
    public void ShortLossKeepsTheStickLongLossReleasesUntilThePinchEnds()
    {
        var stick = new PinchDragStick();
        Drag(stick, new Vec3(0.03f, 0f, 0f), 500);
        StickState lost = stick.Update(TestHands.Lost(), 700);
        Assert.True(lost.Active);
        Assert.Equal(Vec3.Zero, lost.Axes);
        Assert.True(lost.Offset.X > 0.02f);
        Assert.True(stick.Update(At(new Vec3(0.03f, 0f, 0f)), 716).Active);

        Assert.True(stick.Update(TestHands.Lost(), 900).Active);
        Assert.False(stick.Update(TestHands.Lost(), 1017).Active); // 301 ms after the last tracked frame
        Assert.False(stick.Update(At(Vec3.Zero), 1033).Active); // still pinching: must open first
        Assert.False(stick.Update(At(Vec3.Zero, 0.05f), 1049).Active);
        Assert.True(stick.Update(At(Vec3.Zero), 1065).Active);
    }

    [Fact]
    public void ReleaseWhilePinchingNeedsANewPinch()
    {
        var stick = new PinchDragStick();
        Drag(stick, Vec3.Zero, 100);
        stick.Release();
        Assert.False(stick.Update(At(Vec3.Zero), 116).Active);
        stick.Update(At(Vec3.Zero, 0.05f), 132);
        Assert.True(stick.Update(At(Vec3.Zero), 148).Active);
    }

    [Theory]
    [InlineData(0.004f, 0.008f, 0.06f, 0f)]
    [InlineData(-0.034f, 0.008f, 0.06f, -0.5f)]
    [InlineData(0.5f, 0.008f, 0.06f, 1f)]
    [InlineData(0.02f, 0.01f, 0.015f, 1f)] // travel - dead below 0.01: divides by 0.01
    public void ShapeFollowsTheSpec(float v, float dead, float travel, float expected) =>
        Assert.Equal(expected, PinchDragStick.Shape(v, dead, travel), 5);

    [Fact]
    public void BlendFollowsTheSpec() =>
        Assert.Equal(1 - Math.Exp(-2 * Math.PI * 6 * 0.016), PinchDragStick.Blend(6f, 16), 5);
}
