// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using Xunit;

namespace DataMesh.Xr.Tests;

/// <summary>Mirrors the Kotlin HandRayTest.</summary>
public class HandRayTest
{
    private static readonly Pose3 Head = new(new Vec3(0f, 1.6f, 0f));

    /// <summary>A hand with its knuckle at <paramref name="knuckle"/> and the palm facing down, or the <paramref name="palm"/> rotation.</summary>
    internal static HandFrame Hand(Vec3 knuckle, HandSide side = HandSide.Right, Quat? palm = null, bool tracked = true) =>
        new(side, tracked, new Dictionary<HandJoint, Pose3>
        {
            [HandJoint.IndexProximal] = new Pose3(knuckle),
            [HandJoint.Palm] = new Pose3(knuckle + new Vec3(0f, 0f, 0.03f), palm ?? Quat.Identity),
        });

    private static void Near(Vec3 a, Vec3 b, float eps = 1e-4f) => Assert.True(a.DistanceTo(b) < eps, $"{a} vs {b}");

    [Fact]
    public void StartsAtTheKnuckleAndPointsAwayFromTheShoulderPivot()
    {
        var knuckle = new Vec3(0.15f, 1.35f, -0.4f);
        Ray3 ray = HandRay.Compute(Hand(knuckle), Head)!.Value;
        Near(knuckle, ray.Origin);
        Near((knuckle - HandRay.Pivot(knuckle, Head, HandSide.Right)).Normalized(), ray.Direction);
        Assert.Equal(1f, ray.Direction.Length, 1e-4f);
        Assert.True(ray.Direction.Z < -0.5f, "points ahead");
    }

    [Fact]
    public void PivotIsBelowTheEyeOnTheHandsOwnSideAndClamped()
    {
        Vec3 r = HandRay.Pivot(new Vec3(0.15f, 1.35f, -0.4f), Head, HandSide.Right);
        Vec3 l = HandRay.Pivot(new Vec3(-0.15f, 1.35f, -0.4f), Head, HandSide.Left);
        Assert.True(r.X > 0f && l.X < 0f);
        Assert.Equal(r.X, -l.X, 1e-5f);
        // Hand 0.25 m below the eye: y = -0.1 + 0.65 * -0.25 = -0.2625; x = 0.03 + 0.65 * 0.15 = 0.1275.
        Near(new Vec3(0.1275f, 1.6f - 0.2625f, -0.08f), r);
        // Far to the side and low: clamped to x 0.15, y -0.6.
        Near(new Vec3(0.15f, 1.0f, -0.08f), HandRay.Pivot(new Vec3(1f, 0.2f, -0.4f), Head, HandSide.Right));
        // Above the eye: y stays at -0.2 (max).
        Assert.Equal(1.4f, HandRay.Pivot(new Vec3(0.1f, 1.9f, -0.4f), Head, HandSide.Right).Y, 1e-5f);
    }

    [Fact]
    public void PivotTurnsWithTheHead()
    {
        var turned = new Pose3(Head.Position, Quat.AxisAngle(Vec3.Up, MathF.PI / 2)); // looking along -X
        Vec3 p = HandRay.Pivot(turned.TransformPoint(new Vec3(0.15f, -0.25f, -0.4f)), turned, HandSide.Right);
        Near(turned.TransformPoint(new Vec3(0.1275f, -0.2625f, -0.08f)), p);
    }

    [Fact]
    public void NoRayWithoutHandHeadOrWithPalmTowardTheUserOrUp()
    {
        var k = new Vec3(0.15f, 1.35f, -0.4f);
        Assert.Null(HandRay.Compute(null, Head));
        Assert.Null(HandRay.Compute(Hand(k, tracked: false), Head));
        Assert.Null(HandRay.Compute(Hand(k), null));
        // Palm normal (-Y of PALM) toward +Z, back toward the user: -90 degrees about X turns -Y into +Z.
        Quat towardUser = Quat.AxisAngle(Vec3.Right, -MathF.PI / 2);
        Assert.Null(HandRay.Compute(Hand(k, palm: towardUser), Head));
        // Palm up: 180 degrees about Z.
        Assert.Null(HandRay.Compute(Hand(k, palm: Quat.AxisAngle(Vec3.Forward, MathF.PI)), Head));
        Assert.NotNull(HandRay.Compute(Hand(k), Head));
        // Checks off: the palm toward the user still points.
        Assert.NotNull(HandRay.Compute(Hand(k, palm: towardUser), Head, new HandRayConfig(PalmTowardHeadMax: -1f, PalmUpMax: -1f)));
    }

    [Fact]
    public void SmoothingFollowsWithItsHalfLifeAndRestartsAfterLoss()
    {
        var r = new HandRay(new HandRayConfig(SmoothingHalfLifeMs: 100));
        Vec3 a = new(0.15f, 1.35f, -0.4f), b = new(0.25f, 1.35f, -0.4f);
        Near(a, r.Update(Hand(a), Head, 0)!.Value.Origin);
        Ray3 half = r.Update(Hand(b), Head, 100)!.Value;
        Near(a + (b - a) * 0.5f, half.Origin);
        Assert.Equal(1f, half.Direction.Length, 1e-4f);
        long t = 100;
        for (int i = 0; i < 20; i++) { t += 100; r.Update(Hand(b), Head, t); }
        Near(b, r.Ray!.Value.Origin, 1e-3f);
        Assert.Null(r.Update(null, Head, t + 10));
        Assert.Null(r.Ray);
        Near(a, r.Update(Hand(a), Head, t + 20)!.Value.Origin); // no smoothing from the stale ray
    }

    [Fact]
    public void ZeroHalfLifeIsUnsmoothed()
    {
        var r = new HandRay(new HandRayConfig(SmoothingHalfLifeMs: 0));
        r.Update(Hand(new Vec3(0.15f, 1.35f, -0.4f)), Head, 0);
        var b = new Vec3(0.3f, 1.3f, -0.5f);
        Near(b, r.Update(Hand(b), Head, 16)!.Value.Origin);
    }
}
