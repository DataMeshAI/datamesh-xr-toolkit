// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Solvers.Manipulation;

/// <summary>
/// Where a manipulated object is: a pose in tracking space and a uniform scale. This is what
/// <see cref="ObjectManipulator"/> and <see cref="BoundsControl"/> produce for the caller to apply. <c>new
/// ManipulationTransform()</c> is the identity pose at scale 1; note that <c>default(ManipulationTransform)</c> has
/// scale 0.
/// </summary>
/// <param name="Pose">The object's pose (its centre and rotation) in tracking space.</param>
/// <param name="Scale">The object's uniform scale; 1 is its authored size.</param>
public readonly record struct ManipulationTransform(Pose3 Pose, float Scale = 1f)
{
    /// <summary>The identity pose at scale 1.</summary>
    public ManipulationTransform() : this(Pose3.Identity, 1f) { }
}

/// <summary>A box turned by a pose: an object's bounds in tracking space.</summary>
/// <param name="Pose">The box's centre and rotation.</param>
/// <param name="HalfExtents">Half the box's size along its local x, y and z axes, metres (already scaled).</param>
public readonly record struct OrientedBox(Pose3 Pose, Vec3 HalfExtents)
{
    /// <summary>The box's centre.</summary>
    public Vec3 Centre => Pose.Position;

    /// <summary>
    /// The eight corners in tracking space (a new list on each call). Corner <c>i</c> has local sign +x when bit 0 of
    /// <c>i</c> is set, +y for bit 1 and +z for bit 2 (so corner 0 is (-x, -y, -z) and corner 7 is (+x, +y, +z)).
    /// </summary>
    public IReadOnlyList<Vec3> Corners
    {
        get
        {
            var corners = new Vec3[8];
            for (int i = 0; i < 8; i++) corners[i] = Pose.TransformPoint(CornerLocal(i));
            return corners;
        }
    }

    /// <summary>Corner <paramref name="i"/> in the box's own frame (see <see cref="Corners"/>).</summary>
    public Vec3 CornerLocal(int i) => new(
        (i & 1) != 0 ? HalfExtents.X : -HalfExtents.X,
        (i & 2) != 0 ? HalfExtents.Y : -HalfExtents.Y,
        (i & 4) != 0 ? HalfExtents.Z : -HalfExtents.Z);

    /// <summary>Whether <paramref name="point"/> is inside the box (or on its surface).</summary>
    public bool Contains(Vec3 point) => DistanceTo(point) == 0f;

    /// <summary>The point of the box (on its surface, or <paramref name="point"/> itself inside it) nearest to <paramref name="point"/>.</summary>
    internal Vec3 ClosestPoint(Vec3 point)
    {
        Vec3 l = Pose.InverseTransformPoint(point);
        return Pose.TransformPoint(new Vec3(Math.Clamp(l.X, -HalfExtents.X, HalfExtents.X), Math.Clamp(l.Y, -HalfExtents.Y, HalfExtents.Y),
            Math.Clamp(l.Z, -HalfExtents.Z, HalfExtents.Z)));
    }

    /// <summary>The distance from <paramref name="point"/> to the box, metres: 0 inside.</summary>
    public float DistanceTo(Vec3 point)
    {
        Vec3 l = Pose.InverseTransformPoint(point);
        float dx = MathF.Max(MathF.Abs(l.X) - HalfExtents.X, 0f);
        float dy = MathF.Max(MathF.Abs(l.Y) - HalfExtents.Y, 0f);
        float dz = MathF.Max(MathF.Abs(l.Z) - HalfExtents.Z, 0f);
        return MathF.Sqrt(dx * dx + dy * dy + dz * dz);
    }

    /// <summary>
    /// The distance along <paramref name="ray"/> to where it enters the box, or null when it misses or the box is
    /// behind the origin. A ray that starts inside the box hits it at 0.
    /// </summary>
    public float? Intersect(Ray3 ray)
    {
        Ray3 local = ray.ToLocal(Pose);
        float near = float.NegativeInfinity, far = float.PositiveInfinity;
        for (int a = 0; a < 3; a++)
        {
            float o = a == 0 ? local.Origin.X : a == 1 ? local.Origin.Y : local.Origin.Z;
            float d = a == 0 ? local.Direction.X : a == 1 ? local.Direction.Y : local.Direction.Z;
            float h = a == 0 ? HalfExtents.X : a == 1 ? HalfExtents.Y : HalfExtents.Z;
            if (MathF.Abs(d) < 1e-8f)
            {
                if (MathF.Abs(o) > h) return null;
            }
            else
            {
                float t1 = (-h - o) / d, t2 = (h - o) / d;
                if (t1 > t2) (t1, t2) = (t2, t1);
                near = MathF.Max(near, t1);
                far = MathF.Min(far, t2);
                if (near > far) return null;
            }
        }
        if (far < 0f) return null;
        return MathF.Max(near, 0f);
    }

    /// <summary>
    /// The bounds of an object whose unscaled half size is <paramref name="halfExtents"/>, placed and scaled by
    /// <paramref name="transform"/>.
    /// </summary>
    public static OrientedBox Of(ManipulationTransform transform, Vec3 halfExtents) =>
        new(transform.Pose, halfExtents * transform.Scale);
}
