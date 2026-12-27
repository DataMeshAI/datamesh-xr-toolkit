// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

using System;
using DataMesh.Xr.Geometry;
using Xunit;

namespace DataMesh.Xr.Tests;

public class GeometryTest
{
    private static void Near(Vec3 e, Vec3 a, float tol = 1e-5f) => Assert.True(e.DistanceTo(a) <= tol, $"expected {e}, actual {a}");

    [Fact]
    public void DefaultConstructorsAreIdentity()
    {
        Assert.Equal(Quat.Identity, new Quat());
        Assert.Equal(Pose3.Identity, new Pose3());
        Near(new Vec3(1, 2, 3), new Pose3().TransformPoint(new Vec3(1, 2, 3)));
    }

    [Fact]
    public void RotateAboutYTurnsForwardToLeft()
    {
        Quat q = Quat.AxisAngle(Vec3.Up, MathF.PI / 2);
        Near(new Vec3(-1, 0, 0), q.Rotate(Vec3.Forward));
        Near(Vec3.Forward, q.Inverse().Rotate(q.Rotate(Vec3.Forward)));
    }

    [Fact]
    public void PoseTransformsRoundTrip()
    {
        var pose = new Pose3(new Vec3(0.1f, 1.2f, -0.5f), Quat.AxisAngle(new Vec3(1, 1, 0), 0.7f));
        var p = new Vec3(0.3f, -0.2f, 0.05f);
        Near(p, pose.InverseTransformPoint(pose.TransformPoint(p)));
        Near(p, pose.Inverse().TransformPoint(pose.TransformPoint(p)));
        Near(pose.TransformPoint(p), pose.Compose(new Pose3(p)).Position);
    }

    [Fact]
    public void LookRotationPointsMinusZAlongForward()
    {
        var dir = new Vec3(1, 0, -1).Normalized();
        Near(dir, new Pose3(Vec3.Zero, Quat.LookRotation(dir)).Forward);
        Near(Vec3.Up, new Pose3(Vec3.Zero, Quat.LookRotation(dir)).Up);
    }

    [Fact]
    public void RayHitsPlane()
    {
        Ray3 r = Ray3.Of(Vec3.Zero, new Vec3(0, 0, -2));
        Assert.Equal(1f, r.IntersectPlane(new Vec3(0, 0, -1), new Vec3(0, 0, 1)));
        Assert.Null(r.IntersectPlane(new Vec3(0, 0, 1), new Vec3(0, 0, 1)));
        Assert.Null(r.IntersectPlane(new Vec3(0, 1, 0), new Vec3(1, 0, 0)));
    }

    [Fact]
    public void NormalizedZeroIsZero() => Assert.Equal(Vec3.Zero, new Vec3(0, 1e-8f, 0).Normalized());
}
