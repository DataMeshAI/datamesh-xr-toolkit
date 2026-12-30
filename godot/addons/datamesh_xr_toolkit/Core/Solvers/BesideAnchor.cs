// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using DataMesh.Xr.Entity;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Solvers;

/// <summary>
/// Thresholds for <see cref="BesideAnchor"/>. The numbers come from the app (for example from the layout limits of the
/// rule and device profiles); this type does not read profiles.
/// </summary>
public sealed class BesideAnchorConfig
{
    /// <summary>The thresholds; see each property.</summary>
    /// <exception cref="ArgumentException">Distances that are not 0 &lt; min &lt;= max, or a negative threshold.</exception>
    public BesideAnchorConfig(float gapDeg = 2f, float minDistanceM = 0.8f, float maxDistanceM = 2.5f, float maxYawFromGazeDeg = 27.5f,
        bool preferRight = true, float defaultExtentM = 0.3f)
    {
        if (!(minDistanceM > 0f && maxDistanceM >= minDistanceM)) throw new ArgumentException("need 0 < minDistanceM <= maxDistanceM");
        if (!(gapDeg >= 0f && maxYawFromGazeDeg > 0f && defaultExtentM >= 0f)) throw new ArgumentException("negative thresholds");
        GapDeg = gapDeg;
        MinDistanceM = minDistanceM;
        MaxDistanceM = maxDistanceM;
        MaxYawFromGazeDeg = maxYawFromGazeDeg;
        PreferRight = preferRight;
        DefaultExtentM = defaultExtentM;
    }

    /// <summary>The gap between the entity's edge and the card's, as seen from the eye, degrees.</summary>
    public float GapDeg { get; }

    /// <summary>The card is never nearer the eye than this, metres.</summary>
    public float MinDistanceM { get; }

    /// <summary>The card is never farther from the eye than this, metres. Between the two it sits at the entity's distance.</summary>
    public float MaxDistanceM { get; }

    /// <summary>
    /// The card's outer edge should stay within this angle of the gaze, left or right, degrees: when it would not on its
    /// side and would on the other side, the card moves to the other side.
    /// </summary>
    public float MaxYawFromGazeDeg { get; }

    /// <summary>Whether the card starts on the entity's right (as seen from the eye).</summary>
    public bool PreferRight { get; }

    /// <summary>The entity's size when its fix has no extent, metres.</summary>
    public float DefaultExtentM { get; }

    /// <inheritdoc />
    public override string ToString() =>
        $"BesideAnchorConfig(gapDeg={GapDeg}, minDistanceM={MinDistanceM}, maxDistanceM={MaxDistanceM}, maxYawFromGazeDeg={MaxYawFromGazeDeg}, preferRight={PreferRight}, defaultExtentM={DefaultExtentM})";
}

/// <summary>
/// Where a card goes beside an anchored entity (the <c>beside-anchor</c> slot): level with the entity's centre, just
/// past its left or right edge as seen from the eye, facing the eye (about +Y only), so it never covers the entity. The
/// angular gap holds at any card distance, so a card nearer than the entity does not cover it either.
/// </summary>
/// <remarks>
/// The card keeps its side until that side would put it beyond <see cref="BesideAnchorConfig.MaxYawFromGazeDeg"/>
/// while the other side would not, so it does not swap sides (and sweep across the entity) as the head moves. Use it on
/// its own, or as the first step of a <see cref="SolverChain"/> (<see cref="Step"/>), which smooths the result. Pure
/// maths, in the same space as the head and the fix (the XROrigin3D's local space, or world space for both).
/// </remarks>
public sealed class BesideAnchor
{
    private bool? right;

    /// <summary>A solver with <paramref name="config"/> (the defaults when null).</summary>
    public BesideAnchor(BesideAnchorConfig? config = null) => Config = config ?? new BesideAnchorConfig();

    /// <summary>The thresholds.</summary>
    public BesideAnchorConfig Config { get; set; }

    /// <summary>Whether the card is on the entity's right (as seen from the eye) after the last <see cref="Update"/>.</summary>
    public bool OnRight => right ?? Config.PreferRight;

    /// <summary>
    /// The card's pose for a card <paramref name="cardWidthM"/> wide beside <paramref name="fix"/> seen from
    /// <paramref name="head"/>, or null when the fix is not found (keep the card where it was, or hide it).
    /// </summary>
    public Pose3? Update(Pose3 head, EntityFix fix, float cardWidthM)
    {
        if (fix.Pose is not Pose3 pose || !fix.Found) return null;
        BesideAnchorConfig config = Config;
        Vec3 eye = head.Position;
        Vec3 c = pose.Position;
        Vec3 e = fix.ExtentM ?? new Vec3(config.DefaultExtentM, config.DefaultExtentM, config.DefaultExtentM);
        var flat = new Vec3(c.X - eye.X, 0f, c.Z - eye.Z);
        float dFlat = flat.Length;
        Vec3 away = dFlat < PoseSteps.MinM ? Vec3.Forward : flat.Normalized();
        var across = new Vec3(-away.Z, 0f, away.X);
        float halfW = EntityBox.Span(pose, e, across) / 2f;
        float halfD = EntityBox.Span(pose, e, away) / 2f;
        // The entity's half width as an angle; the near face is what the eye sees.
        float near = MathF.Max(dFlat - halfD, PoseSteps.MinM);
        float alpha = KMath.Atan2(halfW, near);
        float distance = Math.Clamp(c.DistanceTo(eye), config.MinDistanceM, config.MaxDistanceM);
        float pitch = KMath.Atan2(c.Y - eye.Y, MathF.Max(dFlat, PoseSteps.MinM));
        float beta = KMath.Atan2(cardWidthM / 2f, distance * KMath.Cos(pitch));
        float heading = KMath.Atan2(-away.X, -away.Z); // yaw of the entity, positive to the left
        float step = alpha + KMath.Rad(config.GapDeg) + beta;
        Vec3 f = head.Forward;
        float gaze = KMath.Hypot(f.X, f.Z) < 1e-4f ? heading : KMath.Atan2(-f.X, -f.Z);
        float Outer(bool r)
        {
            float yaw = r ? heading - step : heading + step;
            return MathF.Abs(KMath.Deg(Wrap(yaw - gaze))) + KMath.Deg(beta);
        }
        bool side = right ?? config.PreferRight;
        float limit = config.MaxYawFromGazeDeg;
        if (Outer(side) > limit && Outer(!side) <= limit) side = !side;
        right = side;
        float y = side ? heading - step : heading + step;
        var dir = new Vec3(-KMath.Sin(y) * KMath.Cos(pitch), KMath.Sin(pitch), -KMath.Cos(y) * KMath.Cos(pitch));
        return FollowSolver.Facing(eye + dir * distance, eye);
    }

    /// <summary>Forgets the side: the next <see cref="Update"/> starts on the preferred side.</summary>
    public void Reset() => right = null;

    /// <summary>
    /// A <see cref="SolverChain"/> step that puts the goal beside the entity <paramref name="fix"/> returns now, for a
    /// card <paramref name="cardWidthM"/> wide; the goal passes through while the entity is not found. The step keeps
    /// this solver's side memory.
    /// </summary>
    public PoseStep Step(float cardWidthM, Func<EntityFix?> fix) => (goal, frame) =>
        fix() is EntityFix f && Update(frame.Head, f, cardWidthM) is Pose3 p ? p : goal;

    private static float Wrap(float r)
    {
        float a = r;
        float tau = (float)(2.0 * Math.PI);
        while (a > Math.PI) a -= tau;
        while (a < -Math.PI) a += tau;
        return a;
    }
}

/// <summary>An entity's box: its extent along the axes its pose turns.</summary>
internal static class EntityBox
{
    /// <summary>The length of the box (<paramref name="extent"/> along <paramref name="pose"/>'s axes) projected on the unit <paramref name="axis"/>.</summary>
    public static float Span(Pose3 pose, Vec3 extent, Vec3 axis)
    {
        Quat r = pose.Rotation;
        return MathF.Abs(r.Rotate(Vec3.Right).Dot(axis)) * extent.X + MathF.Abs(r.Rotate(Vec3.Up).Dot(axis)) * extent.Y +
            MathF.Abs(r.Rotate(Vec3.Forward).Dot(axis)) * extent.Z;
    }
}
