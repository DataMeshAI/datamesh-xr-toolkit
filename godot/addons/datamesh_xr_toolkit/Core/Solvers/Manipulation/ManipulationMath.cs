// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;

namespace DataMesh.Xr.Solvers.Manipulation;

/// <summary>
/// What a manipulation may change. Shared by <see cref="ManipulationMath"/>, <see cref="ObjectManipulator"/> and
/// <see cref="BoundsControl"/>.
/// </summary>
/// <param name="AllowMove">Whether grabs may move the object.</param>
/// <param name="AllowRotate">Whether grabs and rotate handles may turn the object.</param>
/// <param name="AllowScale">Whether two-handed grabs and scale handles may resize the object.</param>
/// <param name="KeepUpright">Turn only about the vertical (world +Y) axis, so an object that starts upright stays upright.</param>
/// <param name="MinScale">The smallest uniform scale.</param>
/// <param name="MaxScale">The largest uniform scale.</param>
public sealed record ManipulationConstraints(
    bool AllowMove = true,
    bool AllowRotate = true,
    bool AllowScale = true,
    bool KeepUpright = false,
    float MinScale = 0.25f,
    float MaxScale = 4f);

/// <summary>
/// The geometry of grabbing an object, pure and stateless. Each function takes what was true when the grab started
/// (the object's transform and the hands' grip) and the hands now, and returns the object's transform now. Re-start
/// (take a new "start") whenever the set of grabbing hands changes, as <see cref="ObjectManipulator"/> does.
/// </summary>
public static class ManipulationMath
{
    private static readonly ManipulationConstraints Unconstrained = new();

    /// <summary>The pinch point of <paramref name="hand"/>: midway between the thumb and index tips, or null when it is not tracked.</summary>
    public static Vec3? PinchPoint(HandFrame? hand)
    {
        if (hand == null || !hand.Tracked) return null;
        if (hand[HandJoint.ThumbTip] is not Pose3 thumb || hand[HandJoint.IndexTip] is not Pose3 index) return null;
        return (thumb.Position + index.Position) * 0.5f;
    }

    /// <summary>
    /// The grip of <paramref name="hand"/>: its <see cref="PinchPoint"/> turned like the palm (the PALM joint's
    /// rotation, else the wrist's), or null when it is not tracked.
    /// </summary>
    public static Pose3? Grip(HandFrame? hand)
    {
        if (PinchPoint(hand) is not Vec3 at) return null;
        Pose3? palm = hand![HandJoint.Palm] ?? hand[HandJoint.Wrist];
        return palm is Pose3 p ? new Pose3(at, p.Rotation) : null;
    }

    /// <summary>One hand holding the object near: it moves with the grip and turns with the wrist, about the grip point.</summary>
    /// <param name="startGrip">The grip when the grab started.</param>
    /// <param name="grip">The grip now.</param>
    /// <param name="start">The object's transform when the grab started.</param>
    /// <param name="constraints">What may change (everything when null).</param>
    public static ManipulationTransform OneHandNear(Pose3 startGrip, Pose3 grip, ManipulationTransform start, ManipulationConstraints? constraints = null)
    {
        ManipulationConstraints c = constraints ?? Unconstrained;
        Quat turn = c.AllowRotate ? Constrain(grip.Rotation * startGrip.Rotation.Inverse(), c) : Quat.Identity;
        Vec3 position = c.AllowMove ? grip.Position + turn.Rotate(start.Pose.Position - startGrip.Position) : start.Pose.Position;
        return new ManipulationTransform(new Pose3(position, Normalize(turn * start.Pose.Rotation)), start.Scale);
    }

    /// <summary>
    /// One hand holding the object from afar with its ray: the grabbed point stays on the ray, and pulling the hand in
    /// or pushing it out moves the object nearer or farther (<see cref="FarDistance"/>). The object keeps its rotation.
    /// </summary>
    /// <param name="startRay">The hand ray when the grab started.</param>
    /// <param name="startDistance">How far along <paramref name="startRay"/> the object was hit, metres.</param>
    /// <param name="ray">The hand ray now.</param>
    /// <param name="distance">How far along <paramref name="ray"/> the grabbed point is now (see <see cref="FarDistance"/>), metres.</param>
    /// <param name="start">The object's transform when the grab started.</param>
    /// <param name="constraints">What may change (everything when null).</param>
    public static ManipulationTransform OneHandFar(Ray3 startRay, float startDistance, Ray3 ray, float distance, ManipulationTransform start, ManipulationConstraints? constraints = null)
    {
        if (!(constraints ?? Unconstrained).AllowMove) return start;
        Vec3 grabOffset = start.Pose.Position - startRay.At(startDistance);
        return new ManipulationTransform(new Pose3(ray.At(distance) + grabOffset, start.Pose.Rotation), start.Scale);
    }

    /// <summary>
    /// How far along the ray a far-grabbed point is: it starts at <paramref name="startDistance"/> and changes by
    /// <paramref name="gain"/> times how much nearer to or farther from the <paramref name="eye"/> the hand
    /// (<paramref name="handNow"/>, <paramref name="handAtStart"/>) has moved, never nearer than <paramref name="minDistance"/>.
    /// </summary>
    public static float FarDistance(float startDistance, Vec3 eye, Vec3 handAtStart, Vec3 handNow, float gain, float minDistance) =>
        MathF.Max(startDistance + (handNow.DistanceTo(eye) - handAtStart.DistanceTo(eye)) * gain, minDistance);

    /// <summary>
    /// Two hands holding the object: it follows the point between the hands, turns as the line between them turns and
    /// scales as they move apart or together (clamped to <see cref="ManipulationConstraints.MinScale"/> and
    /// <see cref="ManipulationConstraints.MaxScale"/>). Without <see cref="ManipulationConstraints.AllowMove"/> it
    /// turns and scales about its own centre.
    /// </summary>
    /// <param name="startA">The first hand's grab point when the grab started.</param>
    /// <param name="startB">The second hand's grab point when the grab started.</param>
    /// <param name="a">The first hand's grab point now.</param>
    /// <param name="b">The second hand's grab point now.</param>
    /// <param name="start">The object's transform when the grab started.</param>
    /// <param name="constraints">What may change (everything when null).</param>
    public static ManipulationTransform TwoHands(Vec3 startA, Vec3 startB, Vec3 a, Vec3 b, ManipulationTransform start, ManipulationConstraints? constraints = null)
    {
        ManipulationConstraints c = constraints ?? Unconstrained;
        Vec3 startMid = (startA + startB) * 0.5f;
        Vec3 mid = (a + b) * 0.5f;
        Vec3 startSpan = startB - startA;
        Vec3 span = b - a;
        float scale = c.AllowScale && startSpan.Length > 1e-3f ? ClampScale(start.Scale * span.Length / startSpan.Length, c) : start.Scale;
        float ratio = scale / start.Scale;
        Quat turn = c.AllowRotate ? Constrain(FromTo(startSpan, span), c) : Quat.Identity;
        // Without moving, the object turns and scales about its own centre.
        Vec3 position = c.AllowMove ? mid + turn.Rotate((start.Pose.Position - startMid) * ratio) : start.Pose.Position;
        return new ManipulationTransform(new Pose3(position, Normalize(turn * start.Pose.Rotation)), scale);
    }

    /// <summary><paramref name="scale"/> clamped to the constraints' limits.</summary>
    public static float ClampScale(float scale, ManipulationConstraints constraints)
    {
        float min = constraints.MinScale, max = MathF.Max(constraints.MaxScale, constraints.MinScale);
        return scale < min ? min : scale > max ? max : scale;
    }

    /// <summary><paramref name="turn"/> limited by the constraints: only its turn about world +Y when <see cref="ManipulationConstraints.KeepUpright"/>.</summary>
    public static Quat Constrain(Quat turn, ManipulationConstraints constraints) =>
        constraints.KeepUpright ? YawOnly(turn) : turn;

    /// <summary>The part of <paramref name="q"/> that turns about world +Y (the heading change of its forward axis).</summary>
    public static Quat YawOnly(Quat q)
    {
        Vec3 f = q.Rotate(Vec3.Forward);
        // Looking straight up or down: take the heading of the right axis instead.
        if (MathF.Abs(f.Y) > 0.99f)
        {
            Vec3 r = q.Rotate(Vec3.Right);
            f = new Vec3(r.Z, 0f, -r.X);
        }
        float yaw = KMath.Atan2(-f.X, -f.Z);
        return Quat.AxisAngle(Vec3.Up, yaw);
    }

    /// <summary>The shortest turn taking direction <paramref name="from"/> to direction <paramref name="to"/>.</summary>
    public static Quat FromTo(Vec3 from, Vec3 to)
    {
        Vec3 a = from.Normalized();
        Vec3 b = to.Normalized();
        if (a == Vec3.Zero || b == Vec3.Zero) return Quat.Identity;
        float d = a.Dot(b);
        if (d < -0.9999f)
        {
            // Opposite: half a turn about any axis at right angles to a.
            Vec3 axis = Vec3.Right.Cross(a);
            if (axis.Length < 1e-3f) axis = Vec3.Up.Cross(a);
            return Quat.AxisAngle(axis, MathF.PI);
        }
        Vec3 c = a.Cross(b);
        return Normalize(new Quat(c.X, c.Y, c.Z, 1f + d));
    }

    /// <summary>
    /// Runs <paramref name="constraints"/> in list order on <paramref name="proposed"/> (each on the previous one's
    /// result) and returns the last result; <paramref name="proposed"/> itself when the list is empty.
    /// <see cref="ObjectManipulator"/> calls this after its own <see cref="ManipulationConstraints"/>; call
    /// <see cref="TransformConstraint.Start"/> on each constraint first when driving them yourself.
    /// </summary>
    public static ManipulationTransform ApplyConstraints(ManipulationTransform proposed, IReadOnlyList<TransformConstraint> constraints, ConstraintContext context)
    {
        ManipulationTransform t = proposed;
        for (int i = 0; i < constraints.Count; i++) t = constraints[i].Apply(t, context);
        return t;
    }

    internal static Quat Normalize(Quat q)
    {
        float n = MathF.Sqrt(q.X * q.X + q.Y * q.Y + q.Z * q.Z + q.W * q.W);
        return n < 1e-6f ? Quat.Identity : new Quat(q.X / n, q.Y / n, q.Z / n, q.W / n);
    }
}
