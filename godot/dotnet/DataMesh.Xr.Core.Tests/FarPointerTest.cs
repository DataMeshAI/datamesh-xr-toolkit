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

    // The press slop: 1 degree at 1.5 m from the eye (the rays' origin here) is a margin of about 26 mm.
    private static FarPointer Slipping() => new() { PressSlopDeg = 1f };
    private static readonly PressVisual Pressed = new(PressPhase.Pressed, 1f, 1f);

    [Fact]
    public void ARayThatSlipsWithinTheSlopKeepsThePressAndClicks()
    {
        var p = Slipping();
        Step(p, OnA, false); Step(p, OnA, true);
        FarPointerResult slipped = Step(p, RayAt(-0.005f), true); // 15 mm off A's right edge, in the gap
        Assert.Equal(new[] { Pressed, PressVisual.Idle }, slipped.Targets[0].Visuals);
        FarPointerResult up = Step(p, RayAt(-0.005f), false);
        Assert.Equal((0, 0), up.Clicked);
        Assert.Equal(new[] { PressVisual.Idle, PressVisual.Idle }, up.Targets[0].Visuals);
        // Without the slop the same slip cancels.
        var strict = new FarPointer();
        Step(strict, OnA, false); Step(strict, OnA, true); Step(strict, RayAt(-0.005f), true);
        Assert.Null(Step(strict, RayAt(-0.005f), false).Clicked);
    }

    [Fact]
    public void ARayThatSlipsBeyondTheSlopCancelsAndComingBackDoesNotRearm()
    {
        var p = Slipping();
        Step(p, OnA, false); Step(p, OnA, true);
        Step(p, RayAt(0.01f), true); // 30 mm off A: beyond the slop, in the gap
        Assert.Equal(PressPhase.Near, Step(p, OnA, true).Targets[0].Visuals[0].Phase);
        Assert.Null(Step(p, OnA, false).Clicked);
        // Onto the neighbour and released there: neither clicks.
        Step(p, OnA, true); Step(p, OnB, true);
        Assert.Null(Step(p, OnB, false).Clicked);
    }

    [Fact]
    public void ASlipOntoANeighboursEdgeKeepsThePressOnTheButtonItStartedOn()
    {
        // A 10 mm gap, narrower than the slop: the ray crosses onto B's edge and stays within A's margin.
        var close = new FarTarget(Panel.Pose, new[] { new PokeButton(new RectM(-0.11f, -0.05f, -0.005f, 0.05f)), new PokeButton(new RectM(0.005f, -0.05f, 0.11f, 0.05f)) });
        var p = Slipping();
        Ray3 onCloseA = RayAt(-0.05f), onBEdge = RayAt(0.01f);
        Step(p, onCloseA, false, close); Step(p, onCloseA, true, close);
        FarPointerResult over = Step(p, onBEdge, true, close);
        Assert.Equal(1, over.Hit!.Value.Button);
        Assert.Equal(new[] { Pressed, PressVisual.Idle }, over.Targets[0].Visuals);
        Assert.Equal((0, 0), Step(p, onBEdge, false, close).Clicked);
        // A pinch that starts on B's edge is B's.
        Step(p, onBEdge, true, close);
        now += 300;
        Step(p, onBEdge, false, close);
        Step(p, onBEdge, true, close);
        Assert.Equal((0, 1), Step(p, onBEdge, false, close).Clicked);
    }

    [Fact]
    public void TheSlopStillCancelsOnALostRayOrANewLayout()
    {
        var p = Slipping();
        Step(p, OnA, false); Step(p, OnA, true); Step(p, null, true);
        Assert.Null(Step(p, OnA, false).Clicked);
        Step(p, OnA, true);
        Step(p, RayAt(-0.005f), true, Panel with { Buttons = new[] { Buttons[1], Buttons[0] } });
        Assert.Null(Step(p, RayAt(-0.005f), false).Clicked);
    }

    [Fact]
    public void TheSlopMustBeAnAngleBelow45Degrees()
    {
        var p = new FarPointer();
        Assert.Equal(0f, p.PressSlopDeg);
        Assert.Throws<ArgumentOutOfRangeException>(() => p.PressSlopDeg = -1f);
        Assert.Throws<ArgumentOutOfRangeException>(() => p.PressSlopDeg = 45f);
        Assert.Throws<ArgumentOutOfRangeException>(() => p.PressSlopDeg = float.NaN);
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
