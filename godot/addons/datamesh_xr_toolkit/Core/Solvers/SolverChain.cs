// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Solvers;

/// <summary>What every <see cref="PoseStep"/> of a <see cref="SolverChain"/> sees this frame.</summary>
/// <param name="Head">The head pose (tracking space); its position is the eye.</param>
/// <param name="NowMs">The caller's clock, milliseconds.</param>
public readonly record struct SolverFrame(Pose3 Head, long NowMs);

/// <summary>
/// One placement rule in a <see cref="SolverChain"/>: takes the goal pose so far and returns a new one. A step is pure
/// and does no smoothing; the chain smooths once at its end.
/// </summary>
/// <param name="goal">The goal pose so far.</param>
/// <param name="frame">This frame's head and time.</param>
public delegate Pose3 PoseStep(Pose3 goal, SolverFrame frame);

/// <summary>
/// The built-in <see cref="PoseStep"/>s. For the lazy follow (stay put until the content drifts out of view) use
/// <see cref="FollowSolver"/> itself. The Kotlin toolkit also has a surface step; the Godot plugin has no world-anchor
/// hit test, so it is left out here (use Godot's physics ray casts in your own step).
/// </summary>
public static class PoseSteps
{
    /// <summary>Closer to the eye than this, metres, and there is no direction to face or to place along.</summary>
    internal const float MinM = 1e-4f;

    /// <summary>This step, then <paramref name="next"/> on its result.</summary>
    public static PoseStep Then(this PoseStep first, PoseStep next) => (goal, frame) => next(first(goal, frame), frame);

    /// <summary>The rest spot of <see cref="FollowSolver"/> for this head (<see cref="FollowSolver.Target"/>); ignores the goal so far.</summary>
    public static PoseStep FollowTarget(FollowConfig? config = null)
    {
        var solver = new FollowSolver(config);
        return (_, frame) => solver.Target(frame.Head);
    }

    /// <summary>
    /// The goal moved along the line from the eye through it to <paramref name="distanceM"/> from the eye (straight
    /// ahead of the head when the goal is at the eye); its rotation is kept.
    /// </summary>
    public static PoseStep FixedDistance(float distanceM) => (goal, frame) =>
        new Pose3(AtDistance(frame.Head.Position, goal.Position, distanceM, frame.Head.Forward), goal.Rotation);

    /// <summary>
    /// The goal turned so its face (+Z) points at the eye, about +Y only when <paramref name="yawOnly"/>; its position
    /// is kept, and so is its rotation when it is at the eye (horizontally, for <paramref name="yawOnly"/>).
    /// </summary>
    public static PoseStep FaceUser(bool yawOnly = true) => (goal, frame) =>
        FaceToward(goal.Position, frame.Head.Position, yawOnly) is Quat r ? new Pose3(goal.Position, r) : goal;

    /// <summary>
    /// The rotation whose face (+Z) points at <paramref name="eye"/> from <paramref name="position"/> (with
    /// <paramref name="back"/>, away from it), or null when at the eye.
    /// </summary>
    internal static Quat? FaceToward(Vec3 position, Vec3 eye, bool yawOnly, bool back = false)
    {
        float s = back ? -1f : 1f;
        float dx = (position.X - eye.X) * s, dy = yawOnly ? 0f : (position.Y - eye.Y) * s, dz = (position.Z - eye.Z) * s;
        if (dx * dx + dy * dy + dz * dz < MinM * MinM) return null;
        return Quat.LookRotation(new Vec3(dx, dy, dz));
    }

    /// <summary>The point <paramref name="distanceM"/> from <paramref name="eye"/> toward <paramref name="position"/>; along <paramref name="fallback"/> when at the eye.</summary>
    internal static Vec3 AtDistance(Vec3 eye, Vec3 position, float distanceM, Vec3 fallback)
    {
        float dx = position.X - eye.X, dy = position.Y - eye.Y, dz = position.Z - eye.Z;
        float len = MathF.Sqrt(dx * dx + dy * dy + dz * dz);
        if (len < MinM) return eye + fallback.Normalized() * distanceM;
        float k = distanceM / len;
        return new Vec3(eye.X + dx * k, eye.Y + dy * k, eye.Z + dz * k);
    }
}

/// <summary>
/// Placement rules run in order, then smoothed once: for example "the follow rest spot, at 1.2 m, facing the user".
/// Each <see cref="Update"/> runs the steps from a start pose (the head by default) and eases the result toward the new
/// goal; smoothing only at the end avoids the lag that smoothing in every step would add up to. Pure maths on the
/// caller's clock.
/// </summary>
public sealed class SolverChain
{
    private readonly PoseStep[] steps;
    private Pose3? pose;
    private long lastMs;

    /// <summary>A chain of <paramref name="steps"/> (copied; run first to last), smoothed with <paramref name="halfLifeMs"/>.</summary>
    public SolverChain(IReadOnlyList<PoseStep> steps, float halfLifeMs = 80f)
    {
        this.steps = new PoseStep[steps.Count];
        for (int i = 0; i < this.steps.Length; i++) this.steps[i] = steps[i];
        HalfLifeMs = halfLifeMs;
    }

    /// <summary>Smoothing: the gap to the goal halves every this many milliseconds; 0 snaps every frame.</summary>
    public float HalfLifeMs { get; set; }

    /// <summary>
    /// Runs the steps from <paramref name="start"/> (the head when null) with <paramref name="frame"/> and returns the
    /// smoothed pose. The first call, and the first after <see cref="Reset"/>, returns the goal as it is.
    /// </summary>
    public Pose3 Update(SolverFrame frame, Pose3? start = null)
    {
        Pose3 goal = start ?? frame.Head;
        for (int i = 0; i < steps.Length; i++) goal = steps[i](goal, frame);
        long dt = Math.Max(frame.NowMs - lastMs, 0L);
        lastMs = frame.NowMs;
        if (pose is not Pose3 current || HalfLifeMs <= 0f) { pose = goal; return goal; }
        float k = 1f - KMath.Exp(-KMath.Ln(2f) * dt / HalfLifeMs);
        Vec3 p = current.Position, g = goal.Position;
        var result = new Pose3(new Vec3(p.X + (g.X - p.X) * k, p.Y + (g.Y - p.Y) * k, p.Z + (g.Z - p.Z) * k),
            HandConstraintSolver.Nlerp(current.Rotation, goal.Rotation, k));
        pose = result;
        return result;
    }

    /// <summary>Forgets the smoothed pose: the next <see cref="Update"/> snaps to its goal.</summary>
    public void Reset() => pose = null;
}
