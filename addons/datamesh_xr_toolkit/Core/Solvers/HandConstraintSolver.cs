// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

#nullable enable

using System;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;

// Solvers: pure placement maths on the caller's clock (tracking space, metres, +Y up, -Z ahead).
namespace DataMesh.Xr.Solvers;

/// <summary>Tuning of <see cref="HandConstraintSolver.Solve"/>, in metres. Tune on your device.</summary>
/// <param name="PalmHalfWidthM">From the palm joint to the edge of the hand.</param>
/// <param name="GapM">The air between that edge and the menu's near side.</param>
/// <param name="RaiseM">How far the menu sits above the palm.</param>
public sealed record HandConstraintConfig(float PalmHalfWidthM = 0.04f, float GapM = 0.03f, float RaiseM = 0.02f)
{
    /// <summary>The default tuning.</summary>
    public static readonly HandConstraintConfig Default = new();
}

/// <summary>
/// Where a hand menu goes beside a raised palm, following the hand as it moves. Adapted from MRTK3's
/// <c>HandConstraint</c> / <c>HandConstraintPalmUp</c>: the menu sits in the hand's ulnar safe zone, offset in the
/// camera's frame, and faces the camera without rolling with the wrist.
/// <para>Side: the ulnar side. With the palm turned toward the user that is toward the body's centre: the LEFT hand's
/// menu appears to the user's right of the palm, the RIGHT hand's to the left, so the other hand's index finger reaches
/// it without crossing the palm. "Right" is taken from the line of sight (eye to palm) and world up, not from the
/// palm's axes, so twisting the wrist does not swing the menu around.</para>
/// </summary>
public static class HandConstraintSolver
{
    /// <summary>
    /// The menu panel's centre pose for a palm at <paramref name="palm"/> on <paramref name="side"/>, seen from
    /// <paramref name="eye"/>, for a menu <paramref name="menuWidthM"/> x <paramref name="menuHeightM"/>. The pose's +Z
    /// faces the eye and its +Y stays as close to world up as it can (no roll with the wrist).
    /// </summary>
    public static Pose3 Solve(Pose3 palm, HandSide side, Vec3 eye, float menuWidthM, float menuHeightM, HandConstraintConfig? config = null)
    {
        _ = menuHeightM;
        HandConstraintConfig c = config ?? HandConstraintConfig.Default;
        Vec3 right = ViewRight(palm.Position - eye);
        Vec3 lateral = side == HandSide.Left ? right : -right;
        Vec3 centre = palm.Position + lateral * (c.PalmHalfWidthM + c.GapM + menuWidthM / 2) + Vec3.Up * c.RaiseM;
        return new Pose3(centre, Quat.LookRotation(centre - eye, Vec3.Up));
    }

    /// <summary>
    /// Exponential smoothing toward <paramref name="next"/> (position) and nlerp (rotation): after
    /// <paramref name="halfLifeMs"/> the pose has moved half of the way. <paramref name="prev"/> null (the menu just
    /// appeared) returns <paramref name="next"/> as is.
    /// </summary>
    public static Pose3 Smooth(Pose3? prev, Pose3 next, long dtMs, long halfLifeMs = 60)
    {
        if (prev is not Pose3 p || halfLifeMs <= 0L) return next;
        if (dtMs <= 0L) return p;
        float t = 1f - KMath.Pow(0.5f, (float)dtMs / halfLifeMs);
        return new Pose3(p.Position + (next.Position - p.Position) * t, Nlerp(p.Rotation, next.Rotation, t));
    }

    /// <summary>The user's right for a line of sight <paramref name="towardTarget"/>; looking straight up or down, world +X.</summary>
    internal static Vec3 ViewRight(Vec3 towardTarget)
    {
        Vec3 r = towardTarget.Cross(Vec3.Up).Normalized();
        return r == Vec3.Zero ? Vec3.Right : r;
    }

    /// <summary>Normalised linear blend of two unit quaternions along the shorter arc.</summary>
    internal static Quat Nlerp(Quat a, Quat b, float t)
    {
        float dot = a.X * b.X + a.Y * b.Y + a.Z * b.Z + a.W * b.W;
        float s = dot < 0f ? -1f : 1f;
        float x = a.X + (b.X * s - a.X) * t;
        float y = a.Y + (b.Y * s - a.Y) * t;
        float z = a.Z + (b.Z * s - a.Z) * t;
        float w = a.W + (b.W * s - a.W) * t;
        float n = MathF.Sqrt(x * x + y * y + z * z + w * w);
        return MathF.Abs(n) < 1e-6f ? b : new Quat(x / n, y / n, z / n, w / n);
    }
}
