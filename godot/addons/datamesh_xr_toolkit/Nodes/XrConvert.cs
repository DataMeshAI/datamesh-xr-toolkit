// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Themes;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>Conversions between the core's maths and colour types and Godot's. Both use metres, Y up and -Z forward.</summary>
public static class XrConvert
{
    /// <summary>As a Godot vector.</summary>
    public static Vector3 ToGodot(this Vec3 v) => new(v.X, v.Y, v.Z);

    /// <summary>As a core vector.</summary>
    public static Vec3 ToXr(this Vector3 v) => new(v.X, v.Y, v.Z);

    /// <summary>As a Godot quaternion.</summary>
    public static Quaternion ToGodot(this Quat q) => new(q.X, q.Y, q.Z, q.W);

    /// <summary>As a core quaternion.</summary>
    public static Quat ToXr(this Quaternion q) => new(q.X, q.Y, q.Z, q.W);

    /// <summary>As a Godot transform (no scale).</summary>
    public static Transform3D ToGodot(this Pose3 p) => new(new Basis(p.Rotation.ToGodot()), p.Position.ToGodot());

    /// <summary>As a core pose: the origin and the rotation of the orthonormalised basis (scale is dropped).</summary>
    public static Pose3 ToXr(this Transform3D t) => new(t.Origin.ToXr(), t.Basis.Orthonormalized().GetRotationQuaternion().ToXr());

    /// <summary>As a Godot colour.</summary>
    public static Color ToGodot(this XrColor c) => new(c.R, c.G, c.B, c.A);
}
