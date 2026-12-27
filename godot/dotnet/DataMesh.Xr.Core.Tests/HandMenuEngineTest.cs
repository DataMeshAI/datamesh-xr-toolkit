// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using Xunit;

namespace DataMesh.Xr.Tests;

/// <summary>
/// The Kotlin HandMenuEngineTest and HandMenuFarSelectTest, with hands built directly (the C# core has no simulated
/// hand source): a left palm toward the eye, and a right hand that pokes or aims.
/// </summary>
public class HandMenuEngineTest
{
    private static readonly Pose3 Head = new(new Vec3(0f, 1.6f, 0f));
    private static readonly Vec3 LeftPos = new(-0.1f, 1.45f, -0.35f);
    private const float MPerDp = 0.000868f * HandMenuEngine.HandMenuScale;
    private const int N = 4;

    private readonly HandFrame palmUp = PalmUpRecognizerTest.Hand(HandSide.Left, LeftPos);
    private long now;

    /// <summary>A right hand with only its index tip at <paramref name="tip"/> (and the thumb 6 cm away: not pinching).</summary>
    private static HandFrame Fingertip(Vec3 tip, bool pinch = false) => new(HandSide.Right, true, new Dictionary<HandJoint, Pose3>
    {
        [HandJoint.IndexTip] = new Pose3(tip), [HandJoint.ThumbTip] = new Pose3(tip + new Vec3(pinch ? 0.005f : 0.06f, 0f, 0f)),
    });

    private HandMenuEngine.HandMenuState Step(HandMenuEngine e, HandFrame? left, HandFrame? right = null)
    {
        now += 33;
        return e.Update(new HandsFrame(left, right, Head, now), N, _ => true, MPerDp);
    }

    private HandMenuEngine.HandMenuState Run(HandMenuEngine e, long ms, HandFrame? left, HandFrame? right = null, List<int>? clicks = null)
    {
        HandMenuEngine.HandMenuState s = Step(e, left, right);
        clicks?.AddRange(s.Clicked is int c0 ? new[] { c0 } : Array.Empty<int>());
        for (long end = now + ms; now < end;)
        {
            s = Step(e, left, right);
            if (s.Clicked is int c) clicks?.Add(c);
        }
        return s;
    }

    /// <summary>Button <paramref name="index"/>'s centre on the shown menu, and the menu's face normal.</summary>
    private static (Vec3 Centre, Vec3 Normal) Button(HandMenuEngine.HandMenuState s, int index)
    {
        RectDp r = HandMenuLayout.Buttons(N)[index];
        Pose3 pose = s.Pose!.Value;
        Vec3 centre = pose.TransformPoint(new PanelMapping(s.WidthDp, s.HeightDp, MPerDp).ToLocal(r.CenterX, r.CenterY));
        return (centre, pose.Rotation.Rotate(new Vec3(0f, 0f, 1f)));
    }

    [Fact]
    public void PalmUpShowsTheMenuAfterTheDwellAndPalmAwayHidesItAfterTheGrace()
    {
        var e = new HandMenuEngine();
        Assert.False(Run(e, 150, palmUp).Shown);
        HandMenuEngine.HandMenuState shown = Run(e, 600, palmUp);
        Assert.True(shown.Shown);
        Assert.Equal(HandSide.Left, shown.Side);
        Vec3 toEye = (Head.Position - shown.Pose!.Value.Position).Normalized();
        Assert.True(shown.Pose!.Value.Rotation.Rotate(new Vec3(0f, 0f, 1f)).Dot(toEye) > 0.9f);
        Assert.Equal(HandMenuLayout.Width(N), shown.WidthDp);
        Assert.Equal(N, shown.Visuals.Count);
        HandFrame away = PalmUpRecognizerTest.Hand(HandSide.Left, LeftPos, tiltDeg: 180f);
        Assert.True(Run(e, 300, away).Shown, "grace keeps it up");
        Assert.False(Run(e, 800, away).Shown);
    }

    [Fact]
    public void MenuSidesLimitsTheMenuToOneHand()
    {
        var e = new HandMenuEngine { MenuSides = new HashSet<HandSide> { HandSide.Right } };
        Assert.Equal(new HashSet<HandSide> { HandSide.Right }, e.MenuSides);
        Assert.False(Run(e, 900, palmUp).Shown);
        e.MenuSides = new HashSet<HandSide> { HandSide.Left, HandSide.Right };
        Assert.True(Run(e, 900, palmUp).Shown);
    }

    [Fact]
    public void PinchSuppressionHidesTheMenuWhileItsHandPinches()
    {
        var e = new HandMenuEngine { PinchSuppressM = 0.035f };
        Assert.True(Run(e, 900, palmUp).Shown);
        Pose3 index = palmUp[HandJoint.IndexTip]!.Value;
        var pinching = new HandFrame(HandSide.Left, true, new Dictionary<HandJoint, Pose3>(palmUp.Joints)
        {
            [HandJoint.ThumbTip] = new Pose3(index.Position + new Vec3(0.01f, 0f, 0f)),
        });
        Assert.False(Step(e, pinching).Shown);
    }

    [Fact]
    public void TheOtherHandsPokeClicksTheButtonUnderIt()
    {
        var e = new HandMenuEngine();
        (Vec3 centre, Vec3 normal) = Button(Run(e, 900, palmUp), 2);
        var clicks = new List<int>();
        // In front, pushed 1 cm through, and back out.
        foreach (float d in new[] { 0.04f, 0.02f, 0.005f, -0.01f, -0.01f, 0.005f, 0.02f, 0.04f })
        {
            HandMenuEngine.HandMenuState s = Step(e, palmUp, Fingertip(centre + normal * d));
            if (s.Clicked is int c) clicks.Add(c);
        }
        Assert.Equal(new[] { 2 }, clicks);
    }

    [Fact]
    public void NoPalmNoMenu()
    {
        var e = new HandMenuEngine();
        HandMenuEngine.HandMenuState s = Run(e, 1000, null, Fingertip(new Vec3(0.1f, 1.4f, -0.3f)));
        Assert.False(s.Shown);
        Assert.Null(s.Pose);
        Assert.Equal(N, s.Visuals.Count);
        Assert.All(s.Visuals, v => Assert.Equal(PressVisual.Idle, v));
    }

    [Fact]
    public void HiddenStatesAreSharedAndDisabledButtonsStayIdle()
    {
        var e = new HandMenuEngine();
        Assert.Same(Step(e, null), Step(e, null));
        (Vec3 centre, Vec3 normal) = Button(Run(e, 900, palmUp), 1);
        now += 33;
        HandMenuEngine.HandMenuState s = e.Update(new HandsFrame(palmUp, Fingertip(centre + normal * 0.02f), Head, now), N, i => i != 1, MPerDp);
        Assert.Equal(PressVisual.Idle, s.Visuals[1]);
        now += 33;
        s = e.Update(new HandsFrame(palmUp, Fingertip(centre + normal * 0.02f), Head, now), N, _ => true, MPerDp);
        Assert.Equal(PressPhase.Near, s.Visuals[1].Phase);
    }

    // ---- Far select ----

    /// <summary>A right hand whose ray (unsmoothed) goes through <paramref name="target"/>, pinching or open.</summary>
    private static HandFrame Aiming(Vec3 target, bool pinch, HandRayConfig ray)
    {
        var knuckle = new Vec3(0.2f, 1.3f, -0.3f);
        for (int i = 0; i < 30; i++)
        {
            Vec3 pivot = HandRay.Pivot(knuckle, Head, HandSide.Right, ray);
            knuckle = pivot + (target - pivot).Normalized() * 0.15f;
        }
        return new HandFrame(HandSide.Right, true, new Dictionary<HandJoint, Pose3>
        {
            [HandJoint.IndexProximal] = new Pose3(knuckle), [HandJoint.Palm] = new Pose3(knuckle + new Vec3(0f, 0f, 0.03f)),
            [HandJoint.IndexTip] = new Pose3(knuckle + new Vec3(0f, -0.03f, -0.05f)),
            [HandJoint.ThumbTip] = new Pose3(knuckle + new Vec3(pinch ? 0.005f : 0.06f, -0.03f, -0.05f)),
        });
    }

    private static readonly FarPointerConfig Far = new() { Ray = new HandRayConfig(SmoothingHalfLifeMs: 0) };

    [Fact]
    public void FarSelectIsOffByDefault()
    {
        var e = new HandMenuEngine();
        (Vec3 centre, _) = Button(Run(e, 900, palmUp), 1);
        var clicks = new List<int>();
        var states = new List<HandMenuEngine.HandMenuState>
        {
            Run(e, 300, palmUp, Aiming(centre, false, Far.Ray), clicks), Run(e, 300, palmUp, Aiming(centre, true, Far.Ray), clicks),
            Run(e, 300, palmUp, Aiming(centre, false, Far.Ray), clicks),
        };
        Assert.Empty(clicks);
        Assert.All(states, s => Assert.Null(s.FarRay));
        Assert.All(states, s => Assert.All(s.Visuals, v => Assert.Equal(PressPhase.Idle, v.Phase)));
    }

    [Fact]
    public void FarSelectHoversPressesAndClicksWithTheOtherHand()
    {
        var e = new HandMenuEngine(farSelect: Far);
        (Vec3 centre, _) = Button(Run(e, 900, palmUp), 1);
        HandMenuEngine.HandMenuState hover = Run(e, 300, palmUp, Aiming(centre, false, Far.Ray));
        Assert.NotNull(hover.FarRay);
        Assert.Equal(1, hover.FarHit!.Value.Button);
        Assert.Equal(new PressVisual(PressPhase.Near, 1f, 0f), hover.Visuals[1]);
        Assert.Equal(PressPhase.Pressed, Run(e, 300, palmUp, Aiming(centre, true, Far.Ray)).Visuals[1].Phase);
        var clicks = new List<int>();
        Run(e, 300, palmUp, Aiming(centre, false, Far.Ray), clicks);
        Assert.Equal(new[] { 1 }, clicks);
    }

    [Fact]
    public void PokeWinsWhenTheFingertipIsNear()
    {
        var e = new HandMenuEngine(farSelect: Far);
        (Vec3 centre, Vec3 normal) = Button(Run(e, 900, palmUp), 2);
        var clicks = new List<int>();
        foreach (float d in new[] { 0.04f, 0.02f, 0.005f, -0.01f, -0.01f, 0.005f, 0.02f, 0.04f })
        {
            HandMenuEngine.HandMenuState s = Step(e, palmUp, Fingertip(centre + normal * d));
            Assert.Null(s.FarRay);
            if (s.Clicked is int c) clicks.Add(c);
        }
        Assert.Equal(new[] { 2 }, clicks);
    }

    [Fact]
    public void APinchHeldThroughAPokeDoesNotPressAfterwards()
    {
        var e = new HandMenuEngine(farSelect: Far);
        (Vec3 centre, Vec3 normal) = Button(Run(e, 900, palmUp), 0);
        Run(e, 300, palmUp, Aiming(centre, false, Far.Ray));
        Assert.Equal(PressPhase.Pressed, Run(e, 200, palmUp, Aiming(centre, true, Far.Ray)).Visuals[0].Phase);
        // The pinching hand moves in close (poke wins): the far press is cancelled and the far ray is gone.
        HandMenuEngine.HandMenuState close = Run(e, 300, palmUp, Fingertip(centre + normal * 0.04f, pinch: true));
        Assert.Null(close.FarRay);
        // Back out there, still pinching, then released: nothing is pressed or clicked.
        HandMenuEngine.HandMenuState back = Run(e, 300, palmUp, Aiming(centre, true, Far.Ray));
        Assert.NotEqual(PressPhase.Pressed, back.Visuals[0].Phase);
        var clicks = new List<int>();
        Run(e, 300, palmUp, Aiming(centre, false, Far.Ray), clicks);
        Assert.Empty(clicks);
    }

    [Fact]
    public void APinchHeldBeforeTheMenuAppearsDoesNotClick()
    {
        var e = new HandMenuEngine(farSelect: Far);
        (Vec3 centre, _) = Button(Run(e, 900, palmUp), 1);
        Run(e, 1500, null);
        Run(e, 400, null, Aiming(centre, true, Far.Ray));
        var states = new List<HandMenuEngine.HandMenuState>();
        for (long end = now + 900; now < end;) states.Add(Step(e, palmUp, Aiming(centre, true, Far.Ray)));
        Assert.True(states[^1].Shown);
        Assert.DoesNotContain(states, s => s.Visuals.Any(v => v.Phase == PressPhase.Pressed));
        var clicks = new List<int>();
        Run(e, 300, palmUp, Aiming(centre, false, Far.Ray), clicks);
        Assert.Empty(clicks);
    }

    [Fact]
    public void HidingTheMenuDropsTheFarState()
    {
        var e = new HandMenuEngine(farSelect: Far);
        (Vec3 centre, _) = Button(Run(e, 900, palmUp), 1);
        Run(e, 300, palmUp, Aiming(centre, false, Far.Ray));
        Run(e, 200, palmUp, Aiming(centre, true, Far.Ray));
        HandMenuEngine.HandMenuState hidden = Run(e, 1000, null, Aiming(centre, true, Far.Ray));
        Assert.False(hidden.Shown);
        Assert.Null(hidden.FarRay);
        // Shown again with the pinch still held: no press until it is released.
        HandMenuEngine.HandMenuState again = Run(e, 900, palmUp, Aiming(centre, true, Far.Ray));
        Assert.True(again.Shown);
        Assert.NotEqual(PressPhase.Pressed, again.Visuals[1].Phase);
    }

    [Fact]
    public void LayoutMatchesTheKotlinGrid()
    {
        Assert.Equal(2, HandMenuLayout.Columns(4));
        Assert.Equal(3, HandMenuLayout.Columns(5));
        Assert.Equal(3, HandMenuLayout.Rows(8));
        Assert.Equal(2 * 12f + 2 * 96f + 8f, HandMenuLayout.Width(4));
        Assert.Equal(2 * 12f, HandMenuLayout.Height(0));
        Assert.Equal(new RectDp(12f + 104f, 12f + 104f, 12f + 104f + 96f, 12f + 104f + 96f), HandMenuLayout.Buttons(4)[3]);
        Assert.Equal(8, HandMenuLayout.Buttons(20).Count);
        Assert.Equal(3, HandMenuLayout.Hit(4, 150f, 150f));
        Assert.Null(HandMenuLayout.Hit(4, 110f, 50f));
    }

    [Fact]
    public void PanelMappingFlipsYAroundTheCentre()
    {
        var m = new PanelMapping(200f, 100f, 0.001f);
        Assert.Equal(new Vec3(-0.1f, 0.05f, 0f), m.ToLocal(0f, 0f));
        Assert.Equal(new RectM(0f, -0.05f, 0.1f, 0f), m.ToLocal(new RectDp(100f, 50f, 200f, 100f)));
        Assert.Equal(new[] { true, false }, m.Buttons(new[] { new RectDp(0, 0, 1, 1), new RectDp(1, 1, 2, 2) }, i => i == 0).Select(b => b.Enabled));
    }
}
