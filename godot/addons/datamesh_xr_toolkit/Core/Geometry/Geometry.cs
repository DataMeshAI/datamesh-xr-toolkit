// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;

// Small vector maths for the pure parts of the toolkit, in float like the Kotlin implementation. Frames follow OpenXR
// and Godot's XROrigin3D: right-handed, metres, +Y up, -Z ahead.
namespace DataMesh.Xr.Geometry;

/// <summary>A point or a direction, in metres.</summary>
/// <param name="X">The x component (right).</param>
/// <param name="Y">The y component (up).</param>
/// <param name="Z">The z component (toward the viewer; -Z is ahead).</param>
public readonly record struct Vec3(float X, float Y, float Z)
{
    /// <summary>(0, 0, 0).</summary>
    public static readonly Vec3 Zero = new(0f, 0f, 0f);

    /// <summary>World up, +Y.</summary>
    public static readonly Vec3 Up = new(0f, 1f, 0f);

    /// <summary>Ahead, -Z.</summary>
    public static readonly Vec3 Forward = new(0f, 0f, -1f);

    /// <summary>Right, +X.</summary>
    public static readonly Vec3 Right = new(1f, 0f, 0f);

    /// <summary>The component-wise sum.</summary>
    public static Vec3 operator +(Vec3 a, Vec3 b) => new(a.X + b.X, a.Y + b.Y, a.Z + b.Z);

    /// <summary>The component-wise difference.</summary>
    public static Vec3 operator -(Vec3 a, Vec3 b) => new(a.X - b.X, a.Y - b.Y, a.Z - b.Z);

    /// <summary>The vector scaled by <paramref name="s"/>.</summary>
    public static Vec3 operator *(Vec3 v, float s) => new(v.X * s, v.Y * s, v.Z * s);

    /// <summary>The vector pointing the other way.</summary>
    public static Vec3 operator -(Vec3 v) => new(-v.X, -v.Y, -v.Z);

    /// <summary>The dot product of this vector and <paramref name="o"/>.</summary>
    public float Dot(Vec3 o) => X * o.X + Y * o.Y + Z * o.Z;

    /// <summary>The cross product of this vector and <paramref name="o"/> (right-handed).</summary>
    public Vec3 Cross(Vec3 o) => new(Y * o.Z - Z * o.Y, Z * o.X - X * o.Z, X * o.Y - Y * o.X);

    /// <summary>The Euclidean length.</summary>
    public float Length => MathF.Sqrt(Dot(this));

    /// <summary>This direction at length 1. A (near) zero vector returns <see cref="Zero"/>.</summary>
    public Vec3 Normalized()
    {
        float l = Length;
        return l < 1e-6f ? Zero : this * (1f / l);
    }

    /// <summary>The distance from this point to <paramref name="o"/>.</summary>
    public float DistanceTo(Vec3 o) => (this - o).Length;
}

/// <summary>
/// A unit rotation quaternion. <c>new Quat()</c> is the identity; note that <c>default(Quat)</c> is all zeros, which
/// <see cref="Rotate"/> treats as no rotation but which is not a valid quaternion otherwise.
/// </summary>
/// <param name="X">The x component of the vector part.</param>
/// <param name="Y">The y component of the vector part.</param>
/// <param name="Z">The z component of the vector part.</param>
/// <param name="W">The scalar part.</param>
public readonly record struct Quat(float X, float Y, float Z, float W)
{
    /// <summary>No rotation.</summary>
    public static readonly Quat Identity = new(0f, 0f, 0f, 1f);

    /// <summary>The identity rotation.</summary>
    public Quat() : this(0f, 0f, 0f, 1f) { }

    /// <summary>The rotation that applies <paramref name="o"/> first and then <paramref name="q"/>.</summary>
    public static Quat operator *(Quat q, Quat o) => new(
        q.W * o.X + q.X * o.W + q.Y * o.Z - q.Z * o.Y,
        q.W * o.Y - q.X * o.Z + q.Y * o.W + q.Z * o.X,
        q.W * o.Z + q.X * o.Y - q.Y * o.X + q.Z * o.W,
        q.W * o.W - q.X * o.X - q.Y * o.Y - q.Z * o.Z);

    /// <summary>The inverse rotation (the conjugate, as this is a unit quaternion).</summary>
    public Quat Inverse() => new(-X, -Y, -Z, W);

    /// <summary><paramref name="v"/> turned by this rotation.</summary>
    public Vec3 Rotate(Vec3 v)
    {
        // v' = v + w t + q x t with t = 2 (q x v).
        var q = new Vec3(X, Y, Z);
        Vec3 t = q.Cross(v) * 2f;
        return v + t * W + q.Cross(t);
    }

    /// <summary>A turn of <paramref name="radians"/> about <paramref name="axis"/> (normalised here).</summary>
    public static Quat AxisAngle(Vec3 axis, float radians)
    {
        Vec3 a = axis.Normalized();
        float s = MathF.Sin(radians / 2), c = MathF.Cos(radians / 2);
        return new Quat(a.X * s, a.Y * s, a.Z * s, c);
    }

    /// <summary>
    /// The rotation whose -Z points along <paramref name="forward"/> and whose +Y is as close to <paramref name="up"/>
    /// as it can be (<see cref="Vec3.Up"/> when null).
    /// </summary>
    public static Quat LookRotation(Vec3 forward, Vec3? up = null)
    {
        Vec3 zAxis = -forward.Normalized();
        Vec3 xAxis = (up ?? Vec3.Up).Cross(zAxis).Normalized();
        if (xAxis == Vec3.Zero)
        {
            xAxis = Vec3.Right.Cross(zAxis).Normalized();
            if (xAxis == Vec3.Zero) xAxis = Vec3.Right;
        }
        Vec3 yAxis = zAxis.Cross(xAxis);
        return FromAxes(xAxis, yAxis, zAxis);
    }

    /// <summary>The rotation taking the unit axes to the given orthonormal, right-handed axes.</summary>
    public static Quat FromAxes(Vec3 xAxis, Vec3 yAxis, Vec3 zAxis)
    {
        float m00 = xAxis.X, m01 = yAxis.X, m02 = zAxis.X;
        float m10 = xAxis.Y, m11 = yAxis.Y, m12 = zAxis.Y;
        float m20 = xAxis.Z, m21 = yAxis.Z, m22 = zAxis.Z;
        float trace = m00 + m11 + m22;
        if (trace > 0f)
        {
            float s = MathF.Sqrt(trace + 1f) * 2f;
            return new Quat((m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s, 0.25f * s);
        }
        if (m00 > m11 && m00 > m22)
        {
            float s = MathF.Sqrt(1f + m00 - m11 - m22) * 2f;
            return new Quat(0.25f * s, (m01 + m10) / s, (m02 + m20) / s, (m21 - m12) / s);
        }
        if (m11 > m22)
        {
            float s = MathF.Sqrt(1f + m11 - m00 - m22) * 2f;
            return new Quat((m01 + m10) / s, 0.25f * s, (m12 + m21) / s, (m02 - m20) / s);
        }
        else
        {
            float s = MathF.Sqrt(1f + m22 - m00 - m11) * 2f;
            return new Quat((m02 + m20) / s, (m12 + m21) / s, 0.25f * s, (m10 - m01) / s);
        }
    }
}

/// <summary>
/// A position and a rotation: the pose of a hand joint, the head or a panel in some parent frame. <c>new Pose3()</c>
/// is the identity pose.
/// </summary>
/// <param name="Position">Where the local origin is, in the parent frame.</param>
/// <param name="Rotation">How the local axes are turned relative to the parent's.</param>
public readonly record struct Pose3(Vec3 Position, Quat Rotation)
{
    /// <summary>The identity pose: at the origin, not rotated.</summary>
    public static readonly Pose3 Identity = new(Vec3.Zero, Quat.Identity);

    /// <summary>The identity pose.</summary>
    public Pose3() : this(Vec3.Zero, Quat.Identity) { }

    /// <summary>A pose at <paramref name="position"/>, not rotated.</summary>
    public Pose3(Vec3 position) : this(position, Quat.Identity) { }

    /// <summary>A point given in this pose's local frame, expressed in the parent frame.</summary>
    public Vec3 TransformPoint(Vec3 local) => Position + Rotation.Rotate(local);

    /// <summary>A point of the parent frame, expressed in this pose's local frame.</summary>
    public Vec3 InverseTransformPoint(Vec3 p) => Rotation.Inverse().Rotate(p - Position);

    /// <summary><paramref name="child"/> (given in this pose's frame) expressed in the parent frame.</summary>
    public Pose3 Compose(Pose3 child) => new(TransformPoint(child.Position), Rotation * child.Rotation);

    /// <summary>The pose that undoes this one.</summary>
    public Pose3 Inverse()
    {
        Quat r = Rotation.Inverse();
        return new Pose3(r.Rotate(-Position), r);
    }

    /// <summary>The local -Z axis in the parent frame (where this pose looks).</summary>
    public Vec3 Forward => Rotation.Rotate(Vec3.Forward);

    /// <summary>The local +Y axis in the parent frame.</summary>
    public Vec3 Up => Rotation.Rotate(Vec3.Up);

    /// <summary>The local +X axis in the parent frame.</summary>
    public Vec3 Right => Rotation.Rotate(Vec3.Right);
}

/// <summary>A ray: a start point and a direction, in some frame.</summary>
/// <param name="Origin">Where the ray starts.</param>
/// <param name="Direction">Where it points; unit length when built with <see cref="Of"/>.</param>
public readonly record struct Ray3(Vec3 Origin, Vec3 Direction)
{
    /// <summary>The point <paramref name="t"/> along the ray (metres when the direction is unit length).</summary>
    public Vec3 At(float t) => Origin + Direction * t;

    /// <summary>
    /// The distance along the ray to the plane through <paramref name="point"/> with normal <paramref name="normal"/>,
    /// or null when the ray runs parallel to the plane or the plane is behind the origin.
    /// </summary>
    public float? IntersectPlane(Vec3 point, Vec3 normal)
    {
        float denom = Direction.Dot(normal);
        if (MathF.Abs(denom) < 1e-6f) return null;
        float t = (point - Origin).Dot(normal) / denom;
        return t >= 0f ? t : null;
    }

    /// <summary>This ray expressed in the local frame of <paramref name="pose"/>, from the parent frame.</summary>
    public Ray3 ToLocal(Pose3 pose) => new(pose.InverseTransformPoint(Origin), pose.Rotation.Inverse().Rotate(Direction));

    /// <summary>A ray from <paramref name="origin"/> along <paramref name="direction"/>, normalised.</summary>
    public static Ray3 Of(Vec3 origin, Vec3 direction) => new(origin, direction.Normalized());
}
