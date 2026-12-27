// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Solvers.Manipulation;

/// <summary>
/// Where an object's app bar goes (laid out by <see cref="Themes.XrAppBarLayout"/>): just below the object's bounds,
/// on the side facing the user, turned to face them about the vertical axis only.
/// </summary>
public static class AppBarPlacement
{
    /// <summary>
    /// The app bar's pose (its centre, +Z out of its face toward <paramref name="eye"/>) for an object with bounds
    /// <paramref name="box"/>: <paramref name="gapM"/> below the lowest corner, at the front of the box as seen from
    /// <paramref name="eye"/>.
    /// </summary>
    public static Pose3 Pose(OrientedBox box, Vec3 eye, float gapM = 0.03f)
    {
        Vec3 c = box.Centre;
        Vec3 toEye = new Vec3(eye.X - c.X, 0f, eye.Z - c.Z).Normalized();
        if (toEye == Vec3.Zero) toEye = -Vec3.Forward;
        float front = float.NegativeInfinity, bottom = float.PositiveInfinity;
        for (int i = 0; i < 8; i++)
        {
            Vec3 corner = box.Pose.TransformPoint(box.CornerLocal(i));
            front = MathF.Max(front, (corner - c).Dot(toEye));
            bottom = MathF.Min(bottom, corner.Y);
        }
        Vec3 at = new Vec3(c.X, bottom - gapM, c.Z) + toEye * front;
        return new Pose3(at, Quat.LookRotation(-toEye));
    }
}
