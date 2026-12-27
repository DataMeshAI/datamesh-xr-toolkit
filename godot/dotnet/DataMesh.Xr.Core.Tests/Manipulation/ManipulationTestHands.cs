// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using Xunit;

namespace DataMesh.Xr.Tests.Manipulation;

/// <summary>The Kotlin manipulation tests' helpers: a minimal hand, vector and rotation asserts.</summary>
internal static class M
{
    /// <summary>The head the Kotlin tests use (HeadPose.DEFAULT): 1.6 m up, looking along -Z.</summary>
    public static readonly Pose3 Head = new(new Vec3(0f, 1.6f, 0f));

    /// <summary>A minimal hand: its pinch point at <paramref name="at"/>, thumb and index tips 1 cm apart when pinching, 6 cm when not.</summary>
    public static HandFrame Hand(HandSide side, Vec3 at, bool pinching, Quat? rotation = null, bool tracked = true)
    {
        Quat r = rotation ?? Quat.Identity;
        float gap = pinching ? 0.005f : 0.03f;
        Pose3 P(Vec3 local) => new(at + r.Rotate(local), r);
        return new HandFrame(side, tracked, new Dictionary<HandJoint, Pose3>
        {
            [HandJoint.ThumbTip] = P(new Vec3(-gap, 0f, 0f)),
            [HandJoint.IndexTip] = P(new Vec3(gap, 0f, 0f)),
            [HandJoint.IndexProximal] = P(new Vec3(0f, 0.02f, 0.05f)),
            [HandJoint.Palm] = P(new Vec3(0f, 0.03f, 0.07f)),
            [HandJoint.Wrist] = P(new Vec3(0f, 0.03f, 0.1f)),
        });
    }

    public static HandFrame Right(Vec3 at, bool pinching) => Hand(HandSide.Right, at, pinching);

    public static HandFrame Left(Vec3 at, bool pinching) => Hand(HandSide.Left, at, pinching);

    public static void Vec(Vec3 expected, Vec3 actual, float tol = 1e-3f)
    {
        Assert.True(System.MathF.Abs(expected.X - actual.X) <= tol, $"x: {expected} vs {actual}");
        Assert.True(System.MathF.Abs(expected.Y - actual.Y) <= tol, $"y: {expected} vs {actual}");
        Assert.True(System.MathF.Abs(expected.Z - actual.Z) <= tol, $"z: {expected} vs {actual}");
    }

    /// <summary>Whether two rotations turn vectors the same way.</summary>
    public static void SameRotation(Quat expected, Quat actual, float tol = 1e-3f)
    {
        foreach (Vec3 v in new[] { Vec3.Right, Vec3.Up, Vec3.Forward }) Vec(expected.Rotate(v), actual.Rotate(v), tol);
    }

    public static float Deg(float d) => KMath.Rad(d);
}
