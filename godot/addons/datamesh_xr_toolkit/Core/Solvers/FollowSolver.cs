// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

#nullable enable

using System;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Solvers;

/// <summary>
/// Thresholds for <see cref="FollowSolver"/>. The defaults suit a near menu within arm's reach; they are starting
/// points to tune on a device.
/// </summary>
/// <param name="DistanceM">How far from the eye the content rests when it catches up, metres.</param>
/// <param name="MinDistanceM">Closer than this (the wearer walked up to it) and it catches up, metres.</param>
/// <param name="MaxDistanceM">Farther than this (the wearer walked away) and it catches up, metres.</param>
/// <param name="BelowGazeDeg">The rest spot sits this far below the gaze (or below the horizon when <paramref name="YawOnly"/>), degrees.</param>
/// <param name="MaxYawDeg">The content may drift this far left or right of the rest direction before it catches up, degrees.</param>
/// <param name="MaxPitchDeg">The content may drift this far up or down from the rest direction before it catches up, degrees.</param>
/// <param name="HalfLifeMs">While catching up, the remaining distance halves every this many milliseconds.</param>
/// <param name="SettleM">Catching up ends once the content is this close to its rest spot, metres.</param>
/// <param name="YawOnly">True: the rest spot ignores the head's pitch (the content stays at a fixed height relative to
/// the eye and turns only about +Y); false: it follows where the head looks, up and down too.</param>
public sealed record FollowConfig(
    float DistanceM = 0.45f,
    float MinDistanceM = 0.3f,
    float MaxDistanceM = 0.65f,
    float BelowGazeDeg = 15f,
    float MaxYawDeg = 30f,
    float MaxPitchDeg = 25f,
    float HalfLifeMs = 120f,
    float SettleM = 0.005f,
    bool YawOnly = true);

/// <summary>
/// A lazy head follow, the behaviour of MRTK3's Follow solver as near menus use it: the content stays where it is while
/// it is inside a view cone around the rest direction and inside a distance band from the eye; once it leaves either,
/// it glides to its rest spot (<see cref="FollowConfig.DistanceM"/> ahead, <see cref="FollowConfig.BelowGazeDeg"/>
/// down) and stays there until it leaves again. It always faces the eye (turned about +Y only).
/// <para>Pure maths on a caller's clock: call <see cref="Update"/> once per frame with the head pose and the time.</para>
/// </summary>
public sealed class FollowSolver
{
    private long? lastMs;

    /// <summary>A follow with <paramref name="config"/> (default <see cref="FollowConfig"/>).</summary>
    public FollowSolver(FollowConfig? config = null) => Config = config ?? new FollowConfig();

    /// <summary>The thresholds.</summary>
    public FollowConfig Config { get; set; }

    /// <summary>The content's pose after the last <see cref="Update"/> or <see cref="Snap"/>, or null before the first.</summary>
    public Pose3? Pose { get; private set; }

    /// <summary>Whether the content is gliding to its rest spot.</summary>
    public bool CatchingUp { get; private set; }

    /// <summary>The rest spot for <paramref name="head"/>: where the content goes when it catches up.</summary>
    public Pose3 Target(Pose3 head)
    {
        Vec3 eye = head.Position;
        Vec3 f = head.Forward;
        float heading = KMath.Atan2(-f.X, -f.Z);
        float gazePitch = Config.YawOnly ? 0f : KMath.Atan2(f.Y, KMath.Hypot(f.X, f.Z));
        float pitch = gazePitch - KMath.Rad(Config.BelowGazeDeg);
        var dir = new Vec3(-KMath.Sin(heading) * KMath.Cos(pitch), KMath.Sin(pitch), -KMath.Cos(heading) * KMath.Cos(pitch));
        return Facing(eye + dir * Config.DistanceM, eye);
    }

    /// <summary>
    /// Whether content at <paramref name="position"/> is out of bounds for <paramref name="head"/>: outside the distance
    /// band, or outside the view cone around the rest direction.
    /// </summary>
    public bool OutOfBounds(Pose3 head, Vec3 position)
    {
        Vec3 eye = head.Position;
        float d = position.DistanceTo(eye);
        if (d < Config.MinDistanceM || d > Config.MaxDistanceM) return true;
        Vec3 r = position - eye;
        Vec3 t = Target(head).Position - eye;
        float yaw = Wrap(Heading(r.X, r.Z) - Heading(t.X, t.Z));
        float pitch = Pitch(r.X, r.Y, r.Z) - Pitch(t.X, t.Y, t.Z);
        return MathF.Abs(yaw) > Config.MaxYawDeg || MathF.Abs(pitch) > Config.MaxPitchDeg;
    }

    /// <summary>Puts the content at its rest spot for <paramref name="head"/> now, with no glide.</summary>
    public Pose3 Snap(Pose3 head, long nowMs)
    {
        CatchingUp = false;
        lastMs = nowMs;
        Pose3 p = Target(head);
        Pose = p;
        return p;
    }

    /// <summary>
    /// Holds the content at <paramref name="at"/> (for example where a pinned menu was left) without changing the
    /// follow state; the next <see cref="Update"/> decides from there.
    /// </summary>
    public void Hold(Pose3 at, long nowMs)
    {
        Pose = at;
        CatchingUp = false;
        lastMs = nowMs;
    }

    /// <summary>Advances to <paramref name="nowMs"/> with the head at <paramref name="head"/>; returns the content's pose. The first call snaps.</summary>
    public Pose3 Update(Pose3 head, long nowMs)
    {
        if (Pose is not Pose3 current) return Snap(head, nowMs);
        long dt = Math.Max(nowMs - (lastMs ?? nowMs), 0L);
        lastMs = nowMs;
        if (!CatchingUp && OutOfBounds(head, current.Position)) CatchingUp = true;
        Pose3 result;
        if (!CatchingUp)
        {
            result = Facing(current.Position, head.Position);
        }
        else
        {
            Vec3 goal = Target(head).Position;
            float k = Config.HalfLifeMs <= 0f ? 1f : 1f - KMath.Exp(-KMath.Ln(2f) * dt / Config.HalfLifeMs);
            Vec3 p = current.Position + (goal - current.Position) * k;
            if (p.DistanceTo(goal) <= Config.SettleM) CatchingUp = false;
            result = Facing(p, head.Position);
        }
        Pose = result;
        return result;
    }

    /// <summary>A pose at <paramref name="position"/> whose face (+Z) turns toward <paramref name="eye"/> about +Y.</summary>
    internal static Pose3 Facing(Vec3 position, Vec3 eye)
    {
        var away = new Vec3(position.X - eye.X, 0f, position.Z - eye.Z);
        Quat rot = away.Length < 1e-4f ? Quat.Identity : Quat.LookRotation(away);
        return new Pose3(position, rot);
    }

    /// <summary>Heading (degrees) of a direction: 0 = -Z, positive = turning left.</summary>
    internal static float Heading(float dx, float dz) => KMath.Deg(KMath.Atan2(-dx, -dz));

    /// <summary>Pitch (degrees) of a direction: positive = up.</summary>
    internal static float Pitch(float dx, float dy, float dz) => KMath.Deg(KMath.Atan2(dy, KMath.Hypot(dx, dz)));

    /// <summary>An angle in degrees wrapped to (-180, 180].</summary>
    internal static float Wrap(float degrees)
    {
        float a = degrees % 360f;
        if (a > 180f) a -= 360f;
        if (a <= -180f) a += 360f;
        return a;
    }
}
