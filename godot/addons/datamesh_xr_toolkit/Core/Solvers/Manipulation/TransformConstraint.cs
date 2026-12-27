// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

#nullable enable

using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;

namespace DataMesh.Xr.Solvers.Manipulation;

/// <summary>What a <see cref="TransformConstraint"/> sees besides the transform.</summary>
/// <param name="Eye">The head pose (tracking space) this frame.</param>
/// <param name="Phase">What the manipulation is doing (never <see cref="ManipulationPhase.Idle"/> when <see cref="ObjectManipulator"/> calls).</param>
public readonly record struct ConstraintContext(Pose3 Eye, ManipulationPhase Phase);

/// <summary>
/// One step that limits a manipulation's result: it takes the transform a grab produced this frame and returns the
/// transform the object should have. Set a list of them on <see cref="ObjectManipulator.TransformConstraints"/>, or run
/// a list with <see cref="ManipulationMath.ApplyConstraints"/>.
/// <para>Constraints run in list order, each on the previous one's result, so a later one overrides an earlier one
/// where they disagree (for example <see cref="TransformConstraints.FaceUser"/> followed by
/// <see cref="TransformConstraints.FixedRotationToWorld"/> keeps the start rotation). There is no conflict detection.</para>
/// <para>The built-in constraints keep per-grab state (the transform at <see cref="Start"/>): give each manipulator its
/// own instances.</para>
/// </summary>
public abstract class TransformConstraint
{
    /// <summary>The constrained transform for <paramref name="proposed"/>, this frame's result before this constraint.</summary>
    public abstract ManipulationTransform Apply(ManipulationTransform proposed, ConstraintContext context);

    /// <summary>
    /// A grab began, or the set of grabbing hands changed, with the object at <paramref name="start"/>.
    /// <see cref="ObjectManipulator"/> calls it before the first <see cref="Apply"/> of each grab. A built-in
    /// constraint that never had <c>Start</c> called takes the first transform it is given as the start. The default
    /// does nothing.
    /// </summary>
    public virtual void Start(ManipulationTransform start, ConstraintContext context) { }
}

/// <summary>The frame in which <see cref="TransformConstraints.MoveAxes"/> locks its axes.</summary>
public enum ConstraintSpace
{
    /// <summary>The world (tracking space) axes.</summary>
    World,

    /// <summary>The object's own axes as they were when the grab started.</summary>
    Local,
}

/// <summary>
/// The built-in <see cref="TransformConstraint"/>s, the counterparts of MRTK3's manipulation constraints. Scale limits
/// and "turn about the vertical only" are already in <see cref="ManipulationConstraints"/> (<c>MinScale</c>,
/// <c>MaxScale</c>, <c>KeepUpright</c>), which run before these.
/// <para>Constraints change the transform after the grab geometry has run: a constraint that removes part of a turn
/// does not move the pivot back, so a near grab may still carry the object along the arc the hand made.</para>
/// </summary>
public static class TransformConstraints
{
    /// <summary>Movement only along the allowed axes: each locked axis keeps its value from the start of the grab.</summary>
    /// <param name="x">Whether the object may move along x.</param>
    /// <param name="y">Whether the object may move along y.</param>
    /// <param name="z">Whether the object may move along z.</param>
    /// <param name="space">World axes, or the object's axes at the start of the grab.</param>
    public static TransformConstraint MoveAxes(bool x, bool y, bool z, ConstraintSpace space = ConstraintSpace.World) =>
        new MoveAxesConstraint(x, y, z, space);

    /// <summary>
    /// Turning only about the allowed world axes, measured from the rotation at the start of the grab. With one axis
    /// allowed, the object turns by how far a perpendicular axis of the turn swung round it (for y alone this gives
    /// the same rotation as <see cref="ManipulationConstraints.KeepUpright"/>, though the position is not re-pivoted);
    /// with two, the twist about the locked axis is removed (swing-twist decomposition); with none, the rotation stays
    /// as it started.
    /// </summary>
    /// <param name="x">Whether the object may turn about world x (pitch).</param>
    /// <param name="y">Whether the object may turn about world y (yaw).</param>
    /// <param name="z">Whether the object may turn about world z (roll).</param>
    public static TransformConstraint RotationAxes(bool x, bool y, bool z) => new RotationAxesConstraint(x, y, z);

    /// <summary>The object's face (+Z) turns toward the eye; position and scale are kept.</summary>
    /// <param name="yawOnly">Turn about +Y only, so the object stays upright.</param>
    /// <param name="back">Turn its back (-Z) toward the eye instead.</param>
    public static TransformConstraint FaceUser(bool yawOnly = true, bool back = false) => new FaceUserConstraint(yawOnly, back);

    /// <summary>The object stays as far from the eye as it was when the grab started: it moves only round the head.</summary>
    public static TransformConstraint FixedDistance() => new FixedDistanceConstraint();

    /// <summary>The object keeps the rotation relative to the head that it had when the grab started: it turns as the head turns.</summary>
    public static TransformConstraint FixedRotationToUser() => new FixedRotationToUserConstraint();

    /// <summary>The object keeps the rotation it had when the grab started: it only moves and scales.</summary>
    public static TransformConstraint FixedRotationToWorld() => new FixedRotationToWorldConstraint();

    /// <summary>
    /// <paramref name="constraint"/> only while the manipulation is in one of <paramref name="phases"/> (for example
    /// only two-handed); otherwise the transform passes through. <see cref="TransformConstraint.Start"/> is always
    /// passed on.
    /// </summary>
    public static TransformConstraint OnlyIn(IReadOnlySet<ManipulationPhase> phases, TransformConstraint constraint) =>
        new OnlyInConstraint(phases, constraint);

    /// <summary>A constraint that remembers the transform at <see cref="Start"/>; before any start it takes the first one it sees.</summary>
    private abstract class StartedConstraint : TransformConstraint
    {
        private bool started;

        public sealed override void Start(ManipulationTransform start, ConstraintContext context)
        {
            started = true;
            Begin(start, context);
        }

        public sealed override ManipulationTransform Apply(ManipulationTransform proposed, ConstraintContext context)
        {
            if (!started) Start(proposed, context);
            return Constrain(proposed, context);
        }

        protected abstract void Begin(ManipulationTransform start, ConstraintContext context);

        protected abstract ManipulationTransform Constrain(ManipulationTransform proposed, ConstraintContext context);
    }

    private sealed class MoveAxesConstraint : StartedConstraint
    {
        private readonly bool x, y, z;
        private readonly ConstraintSpace space;
        private Pose3 startPose = Pose3.Identity;

        public MoveAxesConstraint(bool x, bool y, bool z, ConstraintSpace space) { this.x = x; this.y = y; this.z = z; this.space = space; }

        protected override void Begin(ManipulationTransform start, ConstraintContext context) => startPose = start.Pose;

        protected override ManipulationTransform Constrain(ManipulationTransform proposed, ConstraintContext context)
        {
            if (x && y && z) return proposed;
            Vec3 s = startPose.Position, p = proposed.Pose.Position;
            Vec3 position;
            if (space == ConstraintSpace.World)
            {
                position = new Vec3(x ? p.X : s.X, y ? p.Y : s.Y, z ? p.Z : s.Z);
            }
            else
            {
                Vec3 local = startPose.Rotation.Inverse().Rotate(p - s);
                position = s + startPose.Rotation.Rotate(new Vec3(x ? local.X : 0f, y ? local.Y : 0f, z ? local.Z : 0f));
            }
            return new ManipulationTransform(new Pose3(position, proposed.Pose.Rotation), proposed.Scale);
        }
    }

    private sealed class RotationAxesConstraint : StartedConstraint
    {
        private readonly bool x, y, z;
        private Quat startRotation = Quat.Identity;

        public RotationAxesConstraint(bool x, bool y, bool z) { this.x = x; this.y = y; this.z = z; }

        protected override void Begin(ManipulationTransform start, ConstraintContext context) => startRotation = start.Pose.Rotation;

        protected override ManipulationTransform Constrain(ManipulationTransform proposed, ConstraintContext context)
        {
            if (x && y && z) return proposed;
            // The turn since the start, applied on the world side: proposed = turn * start.
            Quat turn = proposed.Pose.Rotation * startRotation.Inverse();
            Quat kept = ConstraintMath.KeepAxes(turn, x, y, z);
            return new ManipulationTransform(new Pose3(proposed.Pose.Position, ManipulationMath.Normalize(kept * startRotation)), proposed.Scale);
        }
    }

    private sealed class FaceUserConstraint : TransformConstraint
    {
        private readonly bool yawOnly, back;

        public FaceUserConstraint(bool yawOnly, bool back) { this.yawOnly = yawOnly; this.back = back; }

        public override ManipulationTransform Apply(ManipulationTransform proposed, ConstraintContext context) =>
            PoseSteps.FaceToward(proposed.Pose.Position, context.Eye.Position, yawOnly, back) is Quat rotation
                ? new ManipulationTransform(new Pose3(proposed.Pose.Position, rotation), proposed.Scale)
                : proposed;
    }

    private sealed class FixedDistanceConstraint : StartedConstraint
    {
        private float distanceM;

        protected override void Begin(ManipulationTransform start, ConstraintContext context) =>
            distanceM = start.Pose.Position.DistanceTo(context.Eye.Position);

        protected override ManipulationTransform Constrain(ManipulationTransform proposed, ConstraintContext context)
        {
            Pose3 eye = context.Eye;
            Vec3 position = PoseSteps.AtDistance(eye.Position, proposed.Pose.Position, distanceM, eye.Forward);
            return new ManipulationTransform(new Pose3(position, proposed.Pose.Rotation), proposed.Scale);
        }
    }

    private sealed class FixedRotationToUserConstraint : StartedConstraint
    {
        private Quat relative = Quat.Identity;

        protected override void Begin(ManipulationTransform start, ConstraintContext context) =>
            relative = context.Eye.Rotation.Inverse() * start.Pose.Rotation;

        protected override ManipulationTransform Constrain(ManipulationTransform proposed, ConstraintContext context) =>
            new(new Pose3(proposed.Pose.Position, ManipulationMath.Normalize(context.Eye.Rotation * relative)), proposed.Scale);
    }

    private sealed class FixedRotationToWorldConstraint : StartedConstraint
    {
        private Quat rotation = Quat.Identity;

        protected override void Begin(ManipulationTransform start, ConstraintContext context) => rotation = start.Pose.Rotation;

        protected override ManipulationTransform Constrain(ManipulationTransform proposed, ConstraintContext context) =>
            new(new Pose3(proposed.Pose.Position, rotation), proposed.Scale);
    }

    private sealed class OnlyInConstraint : TransformConstraint
    {
        private readonly IReadOnlySet<ManipulationPhase> phases;
        private readonly TransformConstraint constraint;

        public OnlyInConstraint(IReadOnlySet<ManipulationPhase> phases, TransformConstraint constraint)
        {
            this.phases = phases ?? throw new ArgumentNullException(nameof(phases));
            this.constraint = constraint ?? throw new ArgumentNullException(nameof(constraint));
        }

        public override void Start(ManipulationTransform start, ConstraintContext context) => constraint.Start(start, context);

        public override ManipulationTransform Apply(ManipulationTransform proposed, ConstraintContext context) =>
            phases.Contains(context.Phase) ? constraint.Apply(proposed, context) : proposed;
    }
}

/// <summary>Rotation helpers for <see cref="TransformConstraints.RotationAxes"/>.</summary>
internal static class ConstraintMath
{
    /// <summary>The part of <paramref name="turn"/> about the allowed world axes (see <see cref="TransformConstraints.RotationAxes"/>).</summary>
    public static Quat KeepAxes(Quat turn, bool x, bool y, bool z)
    {
        int allowed = (x ? 1 : 0) + (y ? 1 : 0) + (z ? 1 : 0);
        switch (allowed)
        {
            case 3: return turn;
            case 0: return Quat.Identity;
            case 1:
                // For y this is ManipulationMath.YawOnly: the heading of forward, or of right when forward is vertical.
                if (y) return TurnAbout(turn, Vec3.Up, Vec3.Forward, Vec3.Right);
                if (x) return TurnAbout(turn, Vec3.Right, Vec3.Forward, Vec3.Up);
                return TurnAbout(turn, Vec3.Forward, Vec3.Up, Vec3.Right);
            default:
                Vec3 locked = !x ? Vec3.Right : !y ? Vec3.Up : Vec3.Forward;
                return ManipulationMath.Normalize(turn * Twist(turn, locked).Inverse());
        }
    }

    /// <summary>
    /// A turn about unit <paramref name="axis"/> by the angle <paramref name="reference"/> (at right angles to it)
    /// swings round <paramref name="axis"/> under <paramref name="q"/>; when <paramref name="reference"/> ends up
    /// (nearly) along the axis, <paramref name="fallback"/> is measured instead.
    /// </summary>
    public static Quat TurnAbout(Quat q, Vec3 axis, Vec3 reference, Vec3 fallback)
    {
        Vec3 refV = reference;
        Vec3 r = q.Rotate(refV);
        if (MathF.Abs(r.Dot(axis)) > 0.99f) { refV = fallback; r = q.Rotate(refV); }
        Vec3 p = r - axis * r.Dot(axis);
        float angle = KMath.Atan2(refV.Cross(p).Dot(axis), refV.Dot(p));
        return Quat.AxisAngle(axis, angle);
    }

    /// <summary>The twist of <paramref name="q"/> about unit <paramref name="axis"/> (swing-twist decomposition, q = swing * twist), or identity for a half-turn swing.</summary>
    public static Quat Twist(Quat q, Vec3 axis)
    {
        float d = q.X * axis.X + q.Y * axis.Y + q.Z * axis.Z;
        float tx = axis.X * d, ty = axis.Y * d, tz = axis.Z * d;
        if (tx * tx + ty * ty + tz * tz + q.W * q.W < 1e-12f) return Quat.Identity;
        return ManipulationMath.Normalize(new Quat(tx, ty, tz, q.W));
    }
}
