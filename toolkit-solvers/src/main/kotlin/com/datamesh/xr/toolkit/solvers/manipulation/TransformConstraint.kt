// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.PlacementGeometry
import kotlin.math.abs
import kotlin.math.atan2

/**
 * What a [TransformConstraint] sees besides the transform.
 *
 * @property eye the head pose (ActivitySpace) this frame.
 * @property phase what the manipulation is doing (never [ManipulationPhase.IDLE] when [ObjectManipulator] calls).
 */
public data class ConstraintContext(val eye: Pose3, val phase: ManipulationPhase)

/**
 * One step that limits a manipulation's result: it takes the transform a grab produced this frame and returns the
 * transform the object should have. Set a list of them on [ObjectManipulator.transformConstraints], or run a list with
 * [ManipulationMath.applyConstraints].
 *
 * Constraints run in list order, each on the previous one's result, so a later one overrides an earlier one where they
 * disagree (for example [TransformConstraints.faceUser] followed by [TransformConstraints.fixedRotationToWorld] keeps
 * the start rotation). There is no conflict detection.
 *
 * The built-in constraints keep per-grab state (the transform at [start]): give each manipulator its own instances.
 */
public fun interface TransformConstraint {
    /** The constrained transform for [proposed], this frame's result before this constraint. */
    public fun apply(proposed: ManipulationTransform, context: ConstraintContext): ManipulationTransform

    /**
     * A grab began, or the set of grabbing hands changed, with the object at [start]. [ObjectManipulator] calls it
     * before the first [apply] of each grab. A built-in constraint that never had `start` called takes the first
     * transform it is given as the start. The default does nothing.
     */
    public fun start(start: ManipulationTransform, context: ConstraintContext) {}
}

/** The frame in which [TransformConstraints.moveAxes] locks its axes. */
public enum class ConstraintSpace {
    /** The world (ActivitySpace) axes. */
    WORLD,

    /** The object's own axes as they were when the grab started. */
    LOCAL,
}

/**
 * The built-in [TransformConstraint]s, the counterparts of MRTK3's manipulation constraints (see docs/manipulation.md).
 * Scale limits and "turn about the vertical only" are already in [ManipulationConstraints] (`minScale`, `maxScale`,
 * `keepUpright`), which run before these.
 *
 * Constraints change the transform after the grab geometry has run: a constraint that removes part of a turn does not
 * move the pivot back, so a near grab may still carry the object along the arc the hand made.
 */
public object TransformConstraints {
    /**
     * Movement only along the allowed axes: each locked axis keeps its value from the start of the grab.
     *
     * @param x whether the object may move along x.
     * @param y whether the object may move along y.
     * @param z whether the object may move along z.
     * @param space world axes, or the object's axes at the start of the grab.
     */
    public fun moveAxes(x: Boolean, y: Boolean, z: Boolean, space: ConstraintSpace = ConstraintSpace.WORLD): TransformConstraint =
        MoveAxes(x, y, z, space)

    /**
     * Turning only about the allowed world axes, measured from the rotation at the start of the grab. With one axis
     * allowed, the object turns by how far a perpendicular axis of the turn swung round it (for y alone this gives
     * the same rotation as [ManipulationConstraints.keepUpright], though the position is not re-pivoted); with two,
     * the twist about the locked axis is removed (swing-twist decomposition); with none, the rotation stays as it
     * started.
     *
     * @param x whether the object may turn about world x (pitch).
     * @param y whether the object may turn about world y (yaw).
     * @param z whether the object may turn about world z (roll).
     */
    public fun rotationAxes(x: Boolean, y: Boolean, z: Boolean): TransformConstraint = RotationAxes(x, y, z)

    /**
     * The object's face (+Z) turns toward the eye; position and scale are kept.
     *
     * @param yawOnly turn about +Y only, so the object stays upright.
     * @param back turn its back (-Z) toward the eye instead.
     */
    public fun faceUser(yawOnly: Boolean = true, back: Boolean = false): TransformConstraint = FaceUser(yawOnly, back)

    /** The object stays as far from the eye as it was when the grab started: it moves only round the head. */
    public fun fixedDistance(): TransformConstraint = FixedDistance()

    /** The object keeps the rotation relative to the head that it had when the grab started: it turns as the head turns. */
    public fun fixedRotationToUser(): TransformConstraint = FixedRotationToUser()

    /** The object keeps the rotation it had when the grab started: it only moves and scales. */
    public fun fixedRotationToWorld(): TransformConstraint = FixedRotationToWorld()

    /**
     * [constraint] only while the manipulation is in one of [phases] (for example only two-handed); otherwise the
     * transform passes through. [TransformConstraint.start] is always passed on.
     */
    public fun onlyIn(phases: Set<ManipulationPhase>, constraint: TransformConstraint): TransformConstraint = OnlyIn(phases, constraint)
}

/** A constraint that remembers the transform at [start]; before any start it takes the first one it sees. */
private abstract class StartedConstraint : TransformConstraint {
    private var started = false

    final override fun start(start: ManipulationTransform, context: ConstraintContext) {
        started = true
        begin(start, context)
    }

    final override fun apply(proposed: ManipulationTransform, context: ConstraintContext): ManipulationTransform {
        if (!started) start(proposed, context)
        return constrain(proposed, context)
    }

    abstract fun begin(start: ManipulationTransform, context: ConstraintContext)

    abstract fun constrain(proposed: ManipulationTransform, context: ConstraintContext): ManipulationTransform
}

private class MoveAxes(val x: Boolean, val y: Boolean, val z: Boolean, val space: ConstraintSpace) : StartedConstraint() {
    private var startPose = Pose3()

    override fun begin(start: ManipulationTransform, context: ConstraintContext) { startPose = start.pose }

    override fun constrain(proposed: ManipulationTransform, context: ConstraintContext): ManipulationTransform {
        if (x && y && z) return proposed
        val s = startPose.position
        val p = proposed.pose.position
        val position = if (space == ConstraintSpace.WORLD) {
            Vec3(if (x) p.x else s.x, if (y) p.y else s.y, if (z) p.z else s.z)
        } else {
            val local = startPose.rotation.inverse().rotate(p - s)
            s + startPose.rotation.rotate(Vec3(if (x) local.x else 0f, if (y) local.y else 0f, if (z) local.z else 0f))
        }
        return ManipulationTransform(Pose3(position, proposed.pose.rotation), proposed.scale)
    }
}

private class RotationAxes(val x: Boolean, val y: Boolean, val z: Boolean) : StartedConstraint() {
    private var startRotation = Quat.IDENTITY

    override fun begin(start: ManipulationTransform, context: ConstraintContext) { startRotation = start.pose.rotation }

    override fun constrain(proposed: ManipulationTransform, context: ConstraintContext): ManipulationTransform {
        if (x && y && z) return proposed
        // The turn since the start, applied on the world side: proposed = turn * start.
        val turn = proposed.pose.rotation * startRotation.inverse()
        val kept = ConstraintMath.keepAxes(turn, x, y, z)
        return ManipulationTransform(Pose3(proposed.pose.position, ManipulationMath.normalize(kept * startRotation)), proposed.scale)
    }
}

private class FaceUser(val yawOnly: Boolean, val back: Boolean) : TransformConstraint {
    override fun apply(proposed: ManipulationTransform, context: ConstraintContext): ManipulationTransform {
        val rotation = PlacementGeometry.faceToward(proposed.pose.position, context.eye.position, yawOnly, back) ?: return proposed
        return ManipulationTransform(Pose3(proposed.pose.position, rotation), proposed.scale)
    }
}

private class FixedDistance : StartedConstraint() {
    private var distanceM = 0f

    override fun begin(start: ManipulationTransform, context: ConstraintContext) {
        distanceM = start.pose.position.distanceTo(context.eye.position)
    }

    override fun constrain(proposed: ManipulationTransform, context: ConstraintContext): ManipulationTransform {
        val eye = context.eye
        val position = PlacementGeometry.atDistance(eye.position, proposed.pose.position, distanceM, eye.forward)
        return ManipulationTransform(Pose3(position, proposed.pose.rotation), proposed.scale)
    }
}

private class FixedRotationToUser : StartedConstraint() {
    private var relative = Quat.IDENTITY

    override fun begin(start: ManipulationTransform, context: ConstraintContext) {
        relative = context.eye.rotation.inverse() * start.pose.rotation
    }

    override fun constrain(proposed: ManipulationTransform, context: ConstraintContext): ManipulationTransform =
        ManipulationTransform(Pose3(proposed.pose.position, ManipulationMath.normalize(context.eye.rotation * relative)), proposed.scale)
}

private class FixedRotationToWorld : StartedConstraint() {
    private var rotation = Quat.IDENTITY

    override fun begin(start: ManipulationTransform, context: ConstraintContext) { rotation = start.pose.rotation }

    override fun constrain(proposed: ManipulationTransform, context: ConstraintContext): ManipulationTransform =
        ManipulationTransform(Pose3(proposed.pose.position, rotation), proposed.scale)
}

private class OnlyIn(val phases: Set<ManipulationPhase>, val constraint: TransformConstraint) : TransformConstraint {
    override fun start(start: ManipulationTransform, context: ConstraintContext) = constraint.start(start, context)

    override fun apply(proposed: ManipulationTransform, context: ConstraintContext): ManipulationTransform =
        if (context.phase in phases) constraint.apply(proposed, context) else proposed
}

/** Rotation helpers for [TransformConstraints.rotationAxes]. */
internal object ConstraintMath {
    /** The part of [turn] about the allowed world axes (see [TransformConstraints.rotationAxes]). */
    fun keepAxes(turn: Quat, x: Boolean, y: Boolean, z: Boolean): Quat {
        val allowed = (if (x) 1 else 0) + (if (y) 1 else 0) + (if (z) 1 else 0)
        return when (allowed) {
            3 -> turn
            0 -> Quat.IDENTITY
            1 -> when {
                // For y this is ManipulationMath.yawOnly: the heading of forward, or of right when forward is vertical.
                y -> turnAbout(turn, Vec3.UP, Vec3.FORWARD, Vec3.RIGHT)
                x -> turnAbout(turn, Vec3.RIGHT, Vec3.FORWARD, Vec3.UP)
                else -> turnAbout(turn, Vec3.FORWARD, Vec3.UP, Vec3.RIGHT)
            }
            else -> ManipulationMath.normalize(turn * twist(turn, if (!x) Vec3.RIGHT else if (!y) Vec3.UP else Vec3.FORWARD).inverse())
        }
    }

    /**
     * A turn about unit [axis] by the angle [reference] (at right angles to it) swings round [axis] under [q]; when
     * [reference] ends up (nearly) along the axis, [fallback] is measured instead.
     */
    fun turnAbout(q: Quat, axis: Vec3, reference: Vec3, fallback: Vec3): Quat {
        var ref = reference
        var r = q.rotate(ref)
        if (abs(r dot axis) > 0.99f) { ref = fallback; r = q.rotate(ref) }
        val p = r - axis * (r dot axis)
        val angle = atan2((ref cross p) dot axis, ref dot p)
        return Quat.axisAngle(axis, angle)
    }

    /** The twist of [q] about unit [axis] (swing-twist decomposition, q = swing * twist), or identity for a half-turn swing. */
    fun twist(q: Quat, axis: Vec3): Quat {
        val d = q.x * axis.x + q.y * axis.y + q.z * axis.z
        val tx = axis.x * d; val ty = axis.y * d; val tz = axis.z * d
        if (tx * tx + ty * ty + tz * tz + q.w * q.w < 1e-12f) return Quat.IDENTITY
        return ManipulationMath.normalize(Quat(tx, ty, tz, q.w))
    }
}
