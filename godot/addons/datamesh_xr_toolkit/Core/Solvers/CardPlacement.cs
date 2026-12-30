// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Solvers;

/// <summary>
/// The part of the Kotlin <c>CardPlacement</c> that the edge-of-view arrow needs: the view limits and a target's
/// angular offset from the gaze. The rest of the Kotlin object (card spots, recentring, the off-view watch) is not
/// ported.
/// </summary>
public static class CardPlacement
{
    /// <summary>A target is out of view beyond this far from the gaze yaw, degrees.</summary>
    public const float OffViewYawDeg = 30f;

    /// <summary>A target is out of view beyond this far from the gaze pitch, degrees.</summary>
    public const float OffViewPitchDeg = 20f;

    /// <summary>A target's angular offset from where the head looks.</summary>
    /// <param name="Yaw">Degrees, positive to the left, in (-180, 180].</param>
    /// <param name="Pitch">Degrees, positive up.</param>
    public readonly record struct Offset(float Yaw, float Pitch)
    {
        /// <summary>Whether the target is out of view at the default limits.</summary>
        public bool IsOutOfView => OutOfView();

        /// <summary>Whether the target is out of view beyond <paramref name="yawDeg"/> or <paramref name="pitchDeg"/>.</summary>
        public bool OutOfView(float yawDeg = OffViewYawDeg, float pitchDeg = OffViewPitchDeg) => MathF.Abs(Yaw) > yawDeg || MathF.Abs(Pitch) > pitchDeg;
    }

    /// <summary>The <see cref="Offset"/> of <paramref name="local"/>, a point in the head's own frame (the eye at the origin, looking along -Z).</summary>
    public static Offset OffsetOf(Vec3 local) => new(Wrap(Heading(local.X, local.Z)), Pitch(local.X, local.Y, local.Z));

    /// <summary>Heading (degrees) of a direction on the floor: 0 = -Z (ahead), positive = to the left.</summary>
    public static float Heading(float dx, float dz) => KMath.Deg(KMath.Atan2(-dx, -dz));

    /// <summary>Pitch (degrees) of a direction: positive = up.</summary>
    public static float Pitch(float dx, float dy, float dz) => KMath.Deg(KMath.Atan2(dy, KMath.Hypot(dx, dz)));

    /// <summary>An angle wrapped into (-180, 180] degrees.</summary>
    public static float Wrap(float degrees)
    {
        float a = degrees % 360f;
        if (a > 180f) a -= 360f;
        if (a <= -180f) a += 360f;
        return a;
    }
}
