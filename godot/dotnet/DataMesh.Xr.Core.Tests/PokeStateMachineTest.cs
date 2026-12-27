// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

using System.Linq;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using Xunit;

namespace DataMesh.Xr.Tests;

public class PokeStateMachineTest
{
    private static PokeButton[] Buttons(bool secondEnabled = true) => new[]
    {
        new PokeButton(new RectM(-0.05f, -0.02f, -0.01f, 0.02f)),
        new PokeButton(new RectM(0.01f, -0.02f, 0.05f, 0.02f), secondEnabled),
    };

    private static Vec3 Tip(float x, float z) => new(x, 0f, z);

    [Fact]
    public void FrontPressClicksOnRelease()
    {
        var poke = new PokeStateMachine();
        PokeResult far = poke.Update(Tip(-0.03f, 0.1f), Buttons(), 0);
        Assert.Equal(PressPhase.Idle, far.Visuals[0].Phase);
        PokeResult near = poke.Update(Tip(-0.03f, 0.025f), Buttons(), 16);
        Assert.Equal(PressPhase.Near, near.Visuals[0].Phase);
        Assert.Equal(0.5f, near.Visuals[0].Proximity, 5);
        PokeResult pressed = poke.Update(Tip(-0.03f, -0.009f), Buttons(), 32);
        Assert.Equal(PressPhase.Pressed, pressed.Visuals[0].Phase);
        Assert.Equal(1f, pressed.Visuals[0].Proximity);
        Assert.Equal(0.75f, pressed.Visuals[0].Depth, 5);
        Assert.True(poke.Latched);
        Assert.Null(pressed.Clicked);
        PokeResult released = poke.Update(Tip(-0.03f, -0.002f), Buttons(), 48);
        Assert.Equal(0, released.Clicked);
        Assert.Equal(PressPhase.Near, released.Visuals[0].Phase);
        Assert.Equal(PressPhase.Idle, released.Visuals[1].Phase);
    }

    [Fact]
    public void EnteringFromBehindDoesNothing()
    {
        var poke = new PokeStateMachine();
        Assert.All(poke.Update(Tip(-0.03f, -0.01f), Buttons(), 0).Visuals, v => Assert.Equal(PressVisual.Idle, v));
        Assert.Null(poke.Update(Tip(-0.03f, -0.001f), Buttons(), 16).Clicked);
        Assert.False(poke.Latched);
    }

    [Fact]
    public void SlidingOffOrLosingTheTipCancels()
    {
        var poke = new PokeStateMachine();
        poke.Update(Tip(-0.03f, 0.01f), Buttons(), 0);
        poke.Update(Tip(-0.03f, -0.01f), Buttons(), 16);
        Assert.True(poke.Latched);
        poke.Update(Tip(0f, -0.01f), Buttons(), 32);
        Assert.Null(poke.Update(Tip(-0.03f, 0f), Buttons(), 48).Clicked);

        poke.Update(Tip(-0.03f, 0.01f), Buttons(), 64);
        poke.Update(Tip(-0.03f, -0.01f), Buttons(), 80);
        poke.Update(null, Buttons(), 96);
        Assert.False(poke.Latched);
    }

    [Fact]
    public void DebounceBlocksAQuickSecondPress()
    {
        var poke = new PokeStateMachine();
        long t = 0;
        int? Press()
        {
            poke.Update(Tip(-0.03f, 0.01f), Buttons(), t += 16);
            poke.Update(Tip(-0.03f, -0.01f), Buttons(), t += 16);
            return poke.Update(Tip(-0.03f, 0.01f), Buttons(), t += 16).Clicked;
        }
        Assert.Equal(0, Press());
        Assert.Null(Press());
        t += 300;
        Assert.Equal(0, Press());
    }

    [Fact]
    public void DisabledButtonStaysIdle()
    {
        var poke = new PokeStateMachine();
        poke.Update(Tip(0.03f, 0.01f), Buttons(false), 0);
        PokeResult r = poke.Update(Tip(0.03f, -0.01f), Buttons(false), 16);
        Assert.Equal(PressVisual.Idle, r.Visuals[1]);
        Assert.False(poke.Latched);
    }

    [Fact]
    public void AnEqualButtonListBuiltEachFrameKeepsThePress()
    {
        var poke = new PokeStateMachine();
        poke.Update(Tip(-0.03f, 0.01f), Buttons(), 0);
        poke.Update(Tip(-0.03f, -0.01f), Buttons(), 16);
        Assert.Equal(0, poke.Update(Tip(-0.03f, 0.01f), Buttons().ToList(), 32).Clicked);
    }

    [Fact]
    public void AChangedButtonListCancels()
    {
        var poke = new PokeStateMachine();
        poke.Update(Tip(-0.03f, 0.01f), Buttons(), 0);
        poke.Update(Tip(-0.03f, -0.01f), Buttons(), 16);
        Assert.Null(poke.Update(Tip(-0.03f, 0.01f), Buttons(false), 32).Clicked);
    }
}
