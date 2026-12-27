// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using Xunit;

namespace DataMesh.Xr.Tests;

/// <summary>Mirrors the Kotlin FarPointerTest.</summary>
public class FarPointerTest
{
    private static readonly Vec3 Eye = new(0f, 1.6f, 0f);

    /// <summary>Two 10 cm buttons side by side on a panel 1.5 m ahead facing the user, with a 40 x 20 cm face.</summary>
    private static readonly PokeButton[] Buttons = { new(new RectM(-0.12f, -0.05f, -0.02f, 0.05f)), new(new RectM(0.02f, -0.05f, 0.12f, 0.05f)) };
    private static readonly FarTarget Panel = new(new Pose3(new Vec3(0f, 1.6f, -1.5f)), Buttons, new RectM(-0.2f, -0.1f, 0.2f, 0.1f));

    private static Ray3 RayAt(float x, float y = 1.6f, float z = -1.5f) => Ray3.Of(Eye, new Vec3(x, y, z) - Eye);
    private static readonly Ray3 OnA = RayAt(-0.07f);
    private static readonly Ray3 OnB = RayAt(0.07f);
    private static readonly Ray3 Gap = RayAt(0f);
    private static readonly Ray3 Off = RayAt(1f);
    private static readonly PressVisual Near = new(PressPhase.Near, 1f, 0f);

    private long now;

    private FarPointerResult Step(FarPointer p, Ray3? ray, bool pinch, params FarTarget[] targets)
    {
        now += 16;
        return p.Update(ray, pinch, targets.Length == 0 ? new[] { Panel } : targets, now);
    }

    [Fact]
    public void HoverIsNearWithFullProximity()
    {
        var p = new FarPointer();
        FarPointerResult r = Step(p, OnB, false);
        Assert.Equal(new[] { PressVisual.Idle, Near }, r.Targets[0].Visuals);
        Assert.Equal(1, r.Hit!.Value.Button);
        Assert.Equal(0, r.Hit!.Value.Target);
        Assert.Equal(1.5f, r.Hit!.Value.DistanceM, 0.01f);
        Assert.True(r.Hit!.Value.Point.DistanceTo(new Vec3(0.07f, 1.6f, -1.5f)) < 1e-3f);
        Assert.Equal(new[] { PressVisual.Idle, PressVisual.Idle }, Step(p, Gap, false).Targets[0].Visuals);
    }

    [Fact]
    public void PinchOnAButtonPressesAndReleaseClicksOnce()
    {
        var p = new FarPointer();
        Step(p, OnA, false);
        FarPointerResult down = Step(p, OnA, true);
        Assert.Equal(new PressVisual(PressPhase.Pressed, 1f, 1f), down.Targets[0].Visuals[0]);
        Assert.Null(down.Clicked);
        Assert.Null(Step(p, OnA, true).Clicked);
        FarPointerResult up = Step(p, OnA, false);
        Assert.Equal((0, 0), up.Clicked);
        Assert.Equal(0, up.Targets[0].Clicked);
        Assert.Equal(PressPhase.Near, up.Targets[0].Visuals[0].Phase);
        Assert.Null(Step(p, OnA, false).Clicked);
    }

    [Fact]
    public void DraggingOffCancelsAndComingBackDoesNotRearm()
    {
        var p = new FarPointer();
        Step(p, OnA, false); Step(p, OnA, true);
        Step(p, OnB, true); // dragged onto the neighbour while pinched
        Assert.Equal(PressPhase.Near, Step(p, OnB, true).Targets[0].Visuals[1].Phase);
        Assert.Equal(PressPhase.Near, Step(p, OnA, true).Targets[0].Visuals[0].Phase); // back: still not pressed
        Assert.Null(Step(p, OnA, false).Clicked);
        // Off the panel and released there: no click either.
        Step(p, OnA, true); Step(p, Off, true);
        Assert.Null(Step(p, Off, false).Clicked);
    }

    [Fact]
    public void APinchHeldBeforeTheRayArrivesDoesNothing()
    {
        var p = new FarPointer();
        Step(p, Off, true);
        Assert.Equal(PressPhase.Near, Step(p, OnA, true).Targets[0].Visuals[0].Phase);
        Assert.Null(Step(p, OnA, false).Clicked);
        Step(p, OnA, true);
        Assert.Equal((0, 0), Step(p, OnA, false).Clicked);
    }

    [Fact]
    public void APinchHeldAtTheFirstUpdateOrAcrossAResetDoesNothing()
    {
        var p = new FarPointer();
        Assert.Equal(PressPhase.Near, Step(p, OnA, true).Targets[0].Visuals[0].Phase);
        Assert.Null(Step(p, OnA, false).Clicked);
        Step(p, OnA, true); // a fresh pinch presses
        p.Reset();
        Assert.Equal(PressPhase.Near, Step(p, OnA, true).Targets[0].Visuals[0].Phase);
        Assert.Null(Step(p, OnA, false).Clicked);
    }

    [Fact]
    public void LosingTheRayCancelsAndIsNotARelease()
    {
        var p = new FarPointer();
        Step(p, OnA, false); Step(p, OnA, true);
        FarPointerResult lost = Step(p, null, false);
        Assert.Null(lost.Clicked);
        Assert.Null(lost.Ray);
        Assert.Null(lost.Hit);
        Assert.Equal(new[] { PressVisual.Idle, PressVisual.Idle }, lost.Targets[0].Visuals);
        Assert.Null(Step(p, OnA, false).Clicked);
        // The ray lost while pinched and found again still pinched: the held pinch does not press.
        Step(p, null, true);
        Step(p, OnA, true);
        Assert.Null(Step(p, OnA, false).Clicked);
    }

    [Fact]
    public void DebounceBlocksAQuickSecondPress()
    {
        var p = new FarPointer(new FarPointerConfig(DebounceMs: 250));
        Step(p, OnA, false); Step(p, OnA, true);
        Assert.Equal((0, 0), Step(p, OnA, false).Clicked);
        Step(p, OnA, true);
        Assert.Null(Step(p, OnA, false).Clicked);
        now += 300;
        Step(p, OnA, true);
        Assert.Equal((0, 0), Step(p, OnA, false).Clicked);
    }

    [Fact]
    public void DisabledButtonsStayIdleButStopTheRay()
    {
        FarTarget disabled = Panel with { Buttons = new[] { Buttons[0] with { Enabled = false }, Buttons[1] } };
        var behind = new FarTarget(new Pose3(new Vec3(0f, 1.6f, -3f)), new[] { new PokeButton(new RectM(-0.5f, -0.5f, 0.5f, 0.5f)) });
        var p = new FarPointer();
        FarPointerResult r = Step(p, OnA, false, disabled, behind);
        Assert.Equal(PressVisual.Idle, r.Targets[0].Visuals[0]);
        Assert.Equal(PressVisual.Idle, r.Targets[1].Visuals[0]);
        Assert.Equal(0, r.Hit!.Value.Target);
        Assert.Equal(0, r.Hit!.Value.Button);
        Step(p, OnA, true, disabled, behind);
        Assert.Null(Step(p, OnA, false, disabled, behind).Clicked);
    }

    [Fact]
    public void NearestHitWinsAndBoundsOcclude()
    {
        var far = new FarTarget(new Pose3(new Vec3(0f, 1.6f, -3f)), new[] { new PokeButton(new RectM(-0.5f, -0.5f, 0.5f, 0.5f)) });
        var p = new FarPointer();
        FarPointerResult r = Step(p, OnA, false, far, Panel);
        Assert.Equal(1, r.Hit!.Value.Target);
        Assert.Equal(PressVisual.Idle, r.Targets[0].Visuals[0]);
        Assert.Equal(PressPhase.Near, r.Targets[1].Visuals[0].Phase);
        // Between the near panel's buttons, its bounds block the far target.
        FarPointerResult g = Step(p, Gap, false, far, Panel);
        Assert.Equal(1, g.Hit!.Value.Target);
        Assert.Null(g.Hit!.Value.Button);
        Assert.Equal(PressVisual.Idle, g.Targets[0].Visuals[0]);
        // Without bounds the ray passes between buttons to the far target.
        FarPointerResult h = Step(p, Gap, false, far, Panel with { Bounds = null });
        Assert.Equal(0, h.Hit!.Value.Target);
        Assert.Equal(PressPhase.Near, h.Targets[0].Visuals[0].Phase);
    }

    [Fact]
    public void BackFacesAndFarTargetsAreIgnored()
    {
        var p = new FarPointer();
        Assert.Null(Step(p, OnA, false, Panel with { Pose = new Pose3(Panel.Pose.Position, Quat.AxisAngle(Vec3.Up, MathF.PI)) }).Hit);
        Assert.Null(Step(p, OnA, false, Panel with { Pose = new Pose3(new Vec3(0f, 1.6f, 1.5f)) }).Hit);
        Assert.Null(Step(new FarPointer(new FarPointerConfig(MaxDistanceM: 1f)), OnA, false).Hit);
    }

    [Fact]
    public void MovingTargetsKeepThePressButAChangedButtonListCancelsIt()
    {
        var p = new FarPointer();
        Step(p, OnA, false); Step(p, OnA, true);
        FarTarget moved = Panel with { Pose = new Pose3(Panel.Pose.Position + new Vec3(0.005f, 0f, 0f)) };
        Assert.Equal(PressPhase.Pressed, Step(p, OnA, true, moved).Targets[0].Visuals[0].Phase);
        Assert.Equal((0, 0), Step(p, OnA, false, moved).Clicked);
        now += 300;
        Step(p, OnA, true);
        FarTarget changed = Panel with { Buttons = new[] { Buttons[0], Buttons[1], new PokeButton(new RectM(0.5f, 0.5f, 0.6f, 0.6f)) } };
        Assert.Equal(PressPhase.Near, Step(p, OnA, true, changed).Targets[0].Visuals[0].Phase);
        Assert.Null(Step(p, OnA, false, changed).Clicked);
    }

    [Fact]
    public void AnEqualButtonListInANewListKeepsThePress()
    {
        var p = new FarPointer();
        Step(p, OnA, false); Step(p, OnA, true);
        FarTarget copy = Panel with { Buttons = new List<PokeButton>(Buttons) };
        Assert.Equal((0, 0), Step(p, OnA, false, copy).Clicked);
    }

    [Fact]
    public void HandUpdateUsesHandRayAndPinch()
    {
        var head = new Pose3(Eye);
        var config = new FarPointerConfig { Ray = new HandRayConfig(SmoothingHalfLifeMs: 0) };
        var p = new FarPointer(config);
        // A knuckle on the line from its own pivot to button A's centre.
        var target = new Vec3(-0.07f, 1.6f, -1.5f);
        var knuckle = new Vec3(0.15f, 1.35f, -0.45f);
        for (int i = 0; i < 20; i++)
        {
            Vec3 pivot = HandRay.Pivot(knuckle, head, HandSide.Right, config.Ray);
            knuckle = pivot + (target - pivot).Normalized() * 0.4f;
        }
        HandFrame Hand(float gap) => new(HandSide.Right, true, new Dictionary<HandJoint, Pose3>
        {
            [HandJoint.IndexProximal] = new Pose3(knuckle), [HandJoint.Palm] = new Pose3(knuckle + new Vec3(0f, 0f, 0.03f)),
            [HandJoint.IndexTip] = new Pose3(knuckle + new Vec3(0f, -0.03f, -0.05f)),
            [HandJoint.ThumbTip] = new Pose3(knuckle + new Vec3(gap, -0.03f, -0.05f)),
        });
        var panel = new[] { Panel };
        now += 16;
        FarPointerResult hover = p.Update(Hand(0.06f), head, panel, now);
        Assert.Equal(PressPhase.Near, hover.Targets[0].Visuals[0].Phase);
        Assert.False(hover.Pinching);
        now += 16;
        Assert.Equal(PressPhase.Pressed, p.Update(Hand(0.005f), head, panel, now).Targets[0].Visuals[0].Phase);
        now += 16;
        Assert.Equal((0, 0), p.Update(Hand(0.06f), head, panel, now).Clicked);
        // A lost hand while pinched cancels: no click.
        now += 300; p.Update(Hand(0.005f), head, panel, now);
        now += 16;
        Assert.Null(p.Update(null, head, panel, now).Clicked);
    }
}
