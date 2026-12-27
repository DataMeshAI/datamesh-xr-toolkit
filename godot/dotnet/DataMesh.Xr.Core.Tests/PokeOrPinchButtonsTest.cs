// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using Xunit;

namespace DataMesh.Xr.Tests;

public class PokeOrPinchButtonsTest
{
    // The panel 0.5 m ahead, facing the user (+Z toward the viewer): local = world - (0, 1.2, -0.5).
    private static readonly Pose3 Panel = new(new Vec3(0f, 1.2f, -0.5f));

    private static readonly PokeButton[] Buttons =
    {
        new(new RectM(-0.05f, -0.02f, -0.01f, 0.02f)),
        new(new RectM(0.01f, -0.02f, 0.05f, 0.02f)),
        new(new RectM(0.07f, -0.02f, 0.11f, 0.02f), Enabled: false),
    };

    /// <summary>A hand whose index tip is at panel-local (x, y, z), with the given gap.</summary>
    private static HandFrame Hand(float x, float y, float z, float gap) => TestHands.Pinch(Panel.TransformPoint(new Vec3(x, y, z)), gap);

    [Fact]
    public void PinchAtAButtonClicksWhenThePinchEnds()
    {
        var b = new PokeOrPinchButtons();
        PokeOrPinchResult aim = b.Update(Hand(0.03f, 0f, 0.04f, 0.05f), Panel, Buttons, 0);
        Assert.Equal(1, aim.Aimed);
        Assert.Null(aim.Pressed);
        PokeOrPinchResult down = b.Update(Hand(0.03f, 0f, 0.04f, 0.01f), Panel, Buttons, 16);
        Assert.Equal(1, down.Pressed);
        Assert.Equal(new PressVisual(PressPhase.Pressed, 1f, 0f), down.Visuals[1]);
        Assert.Null(down.Clicked);
        Assert.Equal(1, b.Update(Hand(0.03f, 0f, 0.04f, 0.01f), Panel, Buttons, 32).Pressed);
        PokeOrPinchResult up = b.Update(Hand(0.03f, 0f, 0.04f, 0.05f), Panel, Buttons, 48);
        Assert.Equal(1, up.Clicked);
        Assert.Null(up.Pressed);
    }

    [Fact]
    public void AimGraceCoversADriftingPinch()
    {
        var b = new PokeOrPinchButtons();
        b.Update(Hand(-0.03f, 0f, 0.04f, 0.05f), Panel, Buttons, 0);
        Assert.Null(b.Update(Hand(-0.03f, 0.2f, 0.04f, 0.05f), Panel, Buttons, 100).Aimed);
        Assert.Equal(0, b.Update(Hand(-0.03f, 0.2f, 0.04f, 0.01f), Panel, Buttons, 200).Pressed);

        var late = new PokeOrPinchButtons();
        late.Update(Hand(-0.03f, 0f, 0.04f, 0.05f), Panel, Buttons, 0);
        late.Update(Hand(-0.03f, 0.2f, 0.04f, 0.05f), Panel, Buttons, 100);
        Assert.Null(late.Update(Hand(-0.03f, 0.2f, 0.04f, 0.01f), Panel, Buttons, 201).Pressed);
    }

    [Fact]
    public void DisabledButtonsAreNotAimedAndNearestWins()
    {
        var b = new PokeOrPinchButtons();
        Assert.Null(b.Update(Hand(0.09f, 0f, 0.02f, 0.05f), Panel, Buttons, 0).Aimed);
        // Tip 0.012 from button 0's right edge and 0.008 from button 1's left edge: both in the grown rectangles.
        Assert.Equal(1, b.Update(Hand(0.002f, 0f, 0.02f, 0.05f), Panel, Buttons, 16).Aimed);
        Assert.Null(b.Update(Hand(0.03f, 0f, 0.07f, 0.05f), Panel, Buttons, 32).Aimed); // beyond aimDepthM
    }

    [Fact]
    public void LosingTheHandCancelsAPinchPress()
    {
        var b = new PokeOrPinchButtons();
        b.Update(Hand(0.03f, 0f, 0.04f, 0.05f), Panel, Buttons, 0);
        b.Update(Hand(0.03f, 0f, 0.04f, 0.01f), Panel, Buttons, 16);
        PokeOrPinchResult lost = b.Update(TestHands.Lost(), Panel, Buttons, 32);
        Assert.Null(lost.Pressed);
        Assert.Null(lost.Aimed);
        Assert.Null(b.Update(Hand(0.03f, 0f, 0.04f, 0.05f), Panel, Buttons, 48).Clicked);
    }

    [Fact]
    public void PokeStillWorksAndBlocksAPinchPress()
    {
        var b = new PokeOrPinchButtons();
        b.Update(Hand(-0.03f, 0f, 0.01f, 0.05f), Panel, Buttons, 0);
        PokeOrPinchResult pushed = b.Update(Hand(-0.03f, 0f, -0.01f, 0.05f), Panel, Buttons, 16);
        Assert.Equal(0, pushed.Pressed);
        Assert.Equal(PressPhase.Pressed, pushed.Visuals[0].Phase);
        Assert.Equal(0, b.Update(Hand(-0.03f, 0f, 0.01f, 0.05f), Panel, Buttons, 32).Clicked);
    }

    [Fact]
    public void AChangedButtonListCancelsAPinchPress()
    {
        var b = new PokeOrPinchButtons();
        b.Update(Hand(0.03f, 0f, 0.04f, 0.05f), Panel, Buttons, 0);
        b.Update(Hand(0.03f, 0f, 0.04f, 0.01f), Panel, Buttons, 16);
        PokeButton[] changed = { Buttons[0], Buttons[1] };
        Assert.Null(b.Update(Hand(0.03f, 0f, 0.04f, 0.01f), Panel, changed, 32).Pressed);
        Assert.Null(b.Update(Hand(0.03f, 0f, 0.04f, 0.05f), Panel, changed, 48).Clicked);
    }
}
