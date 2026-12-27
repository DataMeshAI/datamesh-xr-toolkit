// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using Xunit;

namespace DataMesh.Xr.Tests;

/// <summary>Mirrors the Kotlin PalmUpRecognizerTest.</summary>
public class PalmUpRecognizerTest
{
    private static readonly Pose3 Head = new(new Vec3(0f, 1.6f, 0f));
    private static readonly Vec3 Eye = Head.Position;
    private static readonly Vec3 LeftPos = new(-0.1f, 1.45f, -0.35f);
    private static readonly Vec3 RightPos = new(0.1f, 1.45f, -0.35f);

    /// <summary>
    /// A hand at <paramref name="pos"/> whose palm normal is the direction to the eye tilted by <paramref name="tiltDeg"/>
    /// (about a horizontal axis), fingers open (tips 12 cm out) or curled (4 cm).
    /// </summary>
    internal static HandFrame Hand(HandSide side, Vec3 pos, float tiltDeg = 0f, bool open = true, bool tracked = true, Vec3? eye = null)
    {
        Vec3 toEye = ((eye ?? Eye) - pos).Normalized();
        Vec3 normal = Quat.AxisAngle(toEye.Cross(Vec3.Up).Normalized(), tiltDeg * MathF.PI / 180f).Rotate(toEye);
        Vec3 fingers = (Vec3.Up - normal * Vec3.Up.Dot(normal)).Normalized();
        var palm = new Pose3(pos, Quat.LookRotation(fingers, -normal));
        float reach = open ? 0.12f : 0.04f;
        var tip = new Pose3(pos + fingers * reach, palm.Rotation);
        return new HandFrame(side, tracked, new Dictionary<HandJoint, Pose3>
        {
            [HandJoint.Palm] = palm, [HandJoint.IndexTip] = tip, [HandJoint.MiddleTip] = tip, [HandJoint.RingTip] = tip,
        });
    }

    private static HandsFrame Frame(long t, HandFrame? left = null, HandFrame? right = null, bool noHead = false) =>
        new(left, right, noHead ? null : Head, t);

    /// <summary><paramref name="h"/> with a thumb tip <paramref name="gapM"/> from its index tip (a pinch when small).</summary>
    private static HandFrame WithThumb(HandFrame h, float gapM)
    {
        Pose3 index = h[HandJoint.IndexTip]!.Value;
        var joints = new Dictionary<HandJoint, Pose3>(h.Joints) { [HandJoint.ThumbTip] = new Pose3(index.Position + new Vec3(gapM, 0f, 0f), index.Rotation) };
        return new HandFrame(h.Side, h.Tracked, joints);
    }

    private static IEnumerable<long> Steps(long from, long to, long step)
    {
        for (long t = from; t <= to; t += step) yield return t;
    }

    [Fact]
    public void PalmNormalIsMinusYOfPalm()
    {
        Assert.Equal(0f, PalmUpRecognizer.PalmFacingAngleDeg(Hand(HandSide.Left, LeftPos)[HandJoint.Palm]!.Value, Eye), 0.5f);
        Assert.Equal(180f, PalmUpRecognizer.PalmFacingAngleDeg(Hand(HandSide.Left, LeftPos, tiltDeg: 180f)[HandJoint.Palm]!.Value, Eye), 0.5f);
    }

    [Fact]
    public void ShowsAfterDwell()
    {
        var r = new PalmUpRecognizer();
        Assert.False(r.Update(Frame(0, left: Hand(HandSide.Left, LeftPos))).Shown);
        Assert.False(r.Update(Frame(299, left: Hand(HandSide.Left, LeftPos))).Shown);
        PalmUpState s = r.Update(Frame(300, left: Hand(HandSide.Left, LeftPos)));
        Assert.True(s.Shown);
        Assert.Equal(HandSide.Left, s.Side);
        Assert.Equal(LeftPos, s.Palm!.Value.Position);
    }

    [Fact]
    public void InterruptedDwellStartsAgain()
    {
        var r = new PalmUpRecognizer();
        r.Update(Frame(0, left: Hand(HandSide.Left, LeftPos)));
        r.Update(Frame(200, left: Hand(HandSide.Left, LeftPos, tiltDeg: 90f)));
        Assert.False(r.Update(Frame(400, left: Hand(HandSide.Left, LeftPos))).Shown);
        Assert.True(r.Update(Frame(700, left: Hand(HandSide.Left, LeftPos))).Shown);
    }

    [Fact]
    public void NotFacingOrClosedOrNoHeadNeverShows()
    {
        foreach (HandFrame h in new[] { Hand(HandSide.Right, RightPos, tiltDeg: 50f), Hand(HandSide.Right, RightPos, tiltDeg: 180f),
                     Hand(HandSide.Right, RightPos, open: false), Hand(HandSide.Right, RightPos, tracked: false) })
        {
            var r = new PalmUpRecognizer();
            foreach (long t in Steps(0, 2000, 100)) Assert.False(r.Update(Frame(t, right: h)).Shown);
        }
        var noHead = new PalmUpRecognizer();
        foreach (long t in Steps(0, 2000, 100)) Assert.False(noHead.Update(Frame(t, right: Hand(HandSide.Right, RightPos), noHead: true)).Shown);
    }

    [Fact]
    public void FacingWithinFortyFiveDegrees()
    {
        var r = new PalmUpRecognizer();
        r.Update(Frame(0, right: Hand(HandSide.Right, RightPos, tiltDeg: 40f)));
        Assert.True(r.Update(Frame(300, right: Hand(HandSide.Right, RightPos, tiltDeg: 40f))).Shown);
    }

    [Fact]
    public void GraceKeepsItShownThenHides()
    {
        var r = new PalmUpRecognizer();
        r.Update(Frame(0, left: Hand(HandSide.Left, LeftPos)));
        Assert.True(r.Update(Frame(300, left: Hand(HandSide.Left, LeftPos))).Shown);
        // Turned away, then lost: still shown within 0.5 s of the last good frame.
        Assert.True(r.Update(Frame(400, left: Hand(HandSide.Left, LeftPos, tiltDeg: 180f))).Shown);
        Assert.True(r.Update(Frame(799, left: Hand(HandSide.Left, LeftPos, tracked: false))).Shown);
        PalmUpState s = r.Update(Frame(800, left: Hand(HandSide.Left, LeftPos, tracked: false)));
        Assert.False(s.Shown);
        Assert.Null(s.Side);
        Assert.Null(s.Palm);
    }

    [Fact]
    public void GraceIsResetByAGoodFrame()
    {
        var r = new PalmUpRecognizer();
        r.Update(Frame(0, left: Hand(HandSide.Left, LeftPos)));
        r.Update(Frame(300, left: Hand(HandSide.Left, LeftPos)));
        r.Update(Frame(600, left: Hand(HandSide.Left, LeftPos, open: false)));
        r.Update(Frame(700, left: Hand(HandSide.Left, LeftPos)));
        Assert.True(r.Update(Frame(1100, left: Hand(HandSide.Left, LeftPos, open: false))).Shown);
        Assert.False(r.Update(Frame(1200, left: Hand(HandSide.Left, LeftPos, open: false))).Shown);
    }

    [Fact]
    public void HysteresisOnTheAngle()
    {
        var r = new PalmUpRecognizer();
        r.Update(Frame(0, left: Hand(HandSide.Left, LeftPos)));
        r.Update(Frame(300, left: Hand(HandSide.Left, LeftPos)));
        // 55 degrees would not show it, but keeps it shown (hide angle 60) well past the grace period.
        foreach (long t in Steps(400, 2000, 100)) Assert.True(r.Update(Frame(t, left: Hand(HandSide.Left, LeftPos, tiltDeg: 55f))).Shown);
        r.Update(Frame(2100, left: Hand(HandSide.Left, LeftPos, tiltDeg: 65f)));
        Assert.False(r.Update(Frame(2600, left: Hand(HandSide.Left, LeftPos, tiltDeg: 65f))).Shown);
        // And 55 degrees from hidden does not show it again.
        foreach (long t in Steps(2700, 4000, 100)) Assert.False(r.Update(Frame(t, left: Hand(HandSide.Left, LeftPos, tiltDeg: 55f))).Shown);
    }

    [Fact]
    public void KeepsTheCurrentSideWhenBothQualify()
    {
        var r = new PalmUpRecognizer();
        HandFrame l = Hand(HandSide.Left, LeftPos), rh = Hand(HandSide.Right, RightPos);
        r.Update(Frame(0, left: l));
        r.Update(Frame(150, left: l, right: rh));
        Assert.Equal(HandSide.Left, r.Update(Frame(300, left: l, right: rh)).Side);
        foreach (long t in Steps(400, 1500, 100)) Assert.Equal(HandSide.Left, r.Update(Frame(t, left: l, right: rh)).Side);
        // The left hand drops: after the grace period and a fresh dwell the right hand takes over.
        r.Update(Frame(1600, right: rh));
        Assert.Equal(HandSide.Left, r.Update(Frame(1999, right: rh)).Side);
        Assert.False(r.Update(Frame(2000, right: rh)).Shown);
        Assert.Equal(HandSide.Right, r.Update(Frame(2300, right: rh)).Side);
    }

    [Fact]
    public void LimitedToOneHand()
    {
        var r = new PalmUpRecognizer { Sides = new HashSet<HandSide> { HandSide.Right } };
        foreach (long t in Steps(0, 1000, 100)) Assert.False(r.Update(Frame(t, left: Hand(HandSide.Left, LeftPos))).Shown);
        r.Update(Frame(1100, right: Hand(HandSide.Right, RightPos)));
        Assert.Equal(HandSide.Right, r.Update(Frame(1400, right: Hand(HandSide.Right, RightPos))).Side);
        // Removing the shown side hides it at the next frame, without the grace time.
        r.Sides = new HashSet<HandSide> { HandSide.Left };
        Assert.False(r.Update(Frame(1500, right: Hand(HandSide.Right, RightPos))).Shown);
    }

    [Fact]
    public void PinchSuppressionIsOffByDefault()
    {
        var r = new PalmUpRecognizer();
        r.Update(Frame(0, left: WithThumb(Hand(HandSide.Left, LeftPos), 0.005f)));
        Assert.True(r.Update(Frame(300, left: WithThumb(Hand(HandSide.Left, LeftPos), 0.005f))).Shown);
    }

    [Fact]
    public void APinchingPalmDoesNotShowAndHidesAtOnce()
    {
        var r = new PalmUpRecognizer { PinchSuppressM = 0.035f };
        foreach (long t in Steps(0, 1000, 100)) Assert.False(r.Update(Frame(t, left: WithThumb(Hand(HandSide.Left, LeftPos), 0.01f))).Shown);
        r.Update(Frame(1100, left: WithThumb(Hand(HandSide.Left, LeftPos), 0.06f)));
        Assert.True(r.Update(Frame(1400, left: WithThumb(Hand(HandSide.Left, LeftPos), 0.06f))).Shown);
        // The palm-up hand pinches (the system gesture): hidden on that frame, no grace.
        Assert.False(r.Update(Frame(1450, left: WithThumb(Hand(HandSide.Left, LeftPos), 0.01f))).Shown);
    }

    [Fact]
    public void AngleHelperMatchesTilt()
    {
        foreach (float deg in new[] { 10f, 30f, 44f, 70f })
            Assert.Equal(deg, PalmUpRecognizer.PalmFacingAngleDeg(Hand(HandSide.Left, LeftPos, tiltDeg: deg)[HandJoint.Palm]!.Value, Eye), 0.5f);
    }
}
