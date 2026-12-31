// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Kit.Game;

/// <summary>
/// The shape of one stick axis: how far the hand moves for a full axis, how far it may drift without moving it, how
/// much the other axis suppresses it, and how gently it starts. The defaults are those of
/// <see cref="DataMesh.Xr.Input.PinchDragStickConfig"/> (6 cm travel, 8 mm dead zone, no cone, linear): starting points
/// to tune on your device.
/// </summary>
/// <param name="TravelM">The drag along the axis that gives a full axis (1), metres.</param>
/// <param name="DeadZoneM">Drags shorter than this along the axis give 0, metres.</param>
/// <param name="CrossCone">Widens the dead zone by this times the drag across the axis (0 turns it off); see <see cref="StickShaping.Shape"/>.</param>
/// <param name="Expo">How gently the axis starts, 0 (linear) to 1 (cubic): the shaped value <c>s</c> becomes <c>s * (1 - expo + expo * s * s)</c>.</param>
public sealed record AxisShape(float TravelM = 0.06f, float DeadZoneM = 0.008f, float CrossCone = 0f, float Expo = 0f);

/// <summary>
/// Shapes a stick's drag (for example <see cref="DataMesh.Xr.Input.StickState.Offset"/>) into axes -1..1, with a shape
/// per axis (<see cref="Shape"/>) or one shape for the drag's length in a plane (<see cref="Radial"/>). Pure functions
/// in <c>float</c> that allocate nothing. The maths is the <c>flight-sticks</c> conformance subject
/// (conformance/README.md), the same as the Kotlin game kit's <c>StickShaping</c>.
/// </summary>
public static class StickShaping
{
    /// <summary>
    /// <paramref name="offset"/> (tracking space, metres) measured in <paramref name="frame"/> (x right, y up, z toward
    /// the user) and shaped per axis. The cross cones compare the other axis as <see cref="DataMesh.Xr.Input.PinchDragStick"/>
    /// does: x's dead zone grows with |y|, y's with |x|, and z's with the larger of |x| and |y|. With default shapes and
    /// no expo this equals the stick's own axes.
    /// </summary>
    public static Vec3 Shape(Vec3 offset, Quat frame, AxisShape x, AxisShape y, AxisShape z)
    {
        Vec3 l = frame.Inverse().Rotate(offset);
        return new Vec3(
            Axis(l.X, MathF.Abs(l.Y), x),
            Axis(l.Y, MathF.Abs(l.X), y),
            Axis(l.Z, MathF.Max(MathF.Abs(l.X), MathF.Abs(l.Y)), z));
    }

    /// <summary>
    /// <paramref name="offset"/> measured in <paramref name="frame"/>, with y dropped, shaped by its length in the frame's
    /// horizontal (x-z) plane: the dead zone, travel and expo of <paramref name="shape"/> apply to the length, and the
    /// direction is kept. Returns (x, 0, z), at most 1 long. The shape's cross cone is not used.
    /// </summary>
    public static Vec3 Radial(Vec3 offset, Quat frame, AxisShape shape)
    {
        Vec3 l = frame.Inverse().Rotate(offset);
        float length = MathF.Sqrt(l.X * l.X + l.Z * l.Z);
        float amount = Axis(length, 0f, shape);
        float k = length > 0f ? amount / length : 0f;
        return new Vec3(l.X * k, 0f, l.Z * k);
    }

    /// <summary>
    /// One axis: <paramref name="along"/> (the drag along it, metres) with <paramref name="across"/> (the drag its cone
    /// compares, metres): <c>s = sign(along) * clamp((|along| - dead) / max(travel - dead, 0.01), 0, 1)</c> with
    /// <c>dead = max(deadZone, crossCone * across)</c>, then the expo.
    /// </summary>
    public static float Axis(float along, float across, AxisShape shape)
    {
        float dead = MathF.Max(shape.DeadZoneM, shape.CrossCone * across);
        float s = MathF.Sign(along) * Math.Clamp((MathF.Abs(along) - dead) / MathF.Max(shape.TravelM - dead, 0.01f), 0f, 1f);
        float e = shape.Expo;
        return e == 0f ? s : s * (1f - e + e * s * s);
    }
}
