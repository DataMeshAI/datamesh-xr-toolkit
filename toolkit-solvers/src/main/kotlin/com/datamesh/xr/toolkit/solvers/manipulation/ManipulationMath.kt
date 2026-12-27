// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * What a manipulation may change. Shared by [ManipulationMath], [ObjectManipulator] and [BoundsControl].
 *
 * @property allowMove whether grabs may move the object.
 * @property allowRotate whether grabs and rotate handles may turn the object.
 * @property allowScale whether two-handed grabs and scale handles may resize the object.
 * @property keepUpright turn only about the vertical (world +Y) axis, so an object that starts upright stays upright.
 * @property minScale the smallest uniform scale.
 * @property maxScale the largest uniform scale.
 */
public data class ManipulationConstraints(
    val allowMove: Boolean = true,
    val allowRotate: Boolean = true,
    val allowScale: Boolean = true,
    val keepUpright: Boolean = false,
    val minScale: Float = 0.25f,
    val maxScale: Float = 4f,
)

/**
 * The geometry of grabbing an object, pure and stateless. Each function takes what was true when the grab started
 * (the object's transform and the hands' grip) and the hands now, and returns the object's transform now. Re-start
 * (take a new "start") whenever the set of grabbing hands changes, as [ObjectManipulator] does.
 */
public object ManipulationMath {
    /** The pinch point of [hand]: midway between the thumb and index tips, or null when it is not tracked. */
    public fun pinchPoint(hand: HandFrame?): Vec3? {
        if (hand == null || !hand.tracked) return null
        val thumb = hand[HandJoint.THUMB_TIP] ?: return null
        val index = hand[HandJoint.INDEX_TIP] ?: return null
        return (thumb.position + index.position) * 0.5f
    }

    /**
     * The grip of [hand]: its [pinchPoint] turned like the palm (the PALM joint's rotation), or null when it is not
     * tracked.
     */
    public fun grip(hand: HandFrame?): Pose3? {
        val at = pinchPoint(hand) ?: return null
        val palm = hand!![HandJoint.PALM] ?: hand[HandJoint.WRIST] ?: return null
        return Pose3(at, palm.rotation)
    }

    /**
     * One hand holding the object near: it moves with the grip and turns with the wrist, about the grip point.
     *
     * @param startGrip the grip when the grab started.
     * @param grip the grip now.
     * @param start the object's transform when the grab started.
     * @param constraints what may change.
     */
    public fun oneHandNear(startGrip: Pose3, grip: Pose3, start: ManipulationTransform, constraints: ManipulationConstraints = ManipulationConstraints()): ManipulationTransform {
        val turn = if (constraints.allowRotate) constrain(grip.rotation * startGrip.rotation.inverse(), constraints) else Quat.IDENTITY
        val position = if (constraints.allowMove) grip.position + turn.rotate(start.pose.position - startGrip.position) else start.pose.position
        return ManipulationTransform(Pose3(position, normalize(turn * start.pose.rotation)), start.scale)
    }

    /**
     * One hand holding the object from afar with its ray: the grabbed point stays on the ray, and pulling the hand in or
     * pushing it out moves the object nearer or farther ([farDistance]). The object keeps its rotation.
     *
     * @param startRay the hand ray when the grab started.
     * @param startDistance how far along [startRay] the object was hit, metres.
     * @param ray the hand ray now.
     * @param distance how far along [ray] the grabbed point is now (see [farDistance]), metres.
     * @param start the object's transform when the grab started.
     * @param constraints what may change.
     */
    public fun oneHandFar(startRay: Ray3, startDistance: Float, ray: Ray3, distance: Float, start: ManipulationTransform, constraints: ManipulationConstraints = ManipulationConstraints()): ManipulationTransform {
        if (!constraints.allowMove) return start
        val grabOffset = start.pose.position - startRay.at(startDistance)
        return ManipulationTransform(Pose3(ray.at(distance) + grabOffset, start.pose.rotation), start.scale)
    }

    /**
     * How far along the ray a far-grabbed point is: it starts at [startDistance] and changes by [gain] times how much
     * nearer to or farther from the [eye] the hand ([handNow], [handAtStart]) has moved, never nearer than [minDistance].
     */
    public fun farDistance(startDistance: Float, eye: Vec3, handAtStart: Vec3, handNow: Vec3, gain: Float, minDistance: Float): Float =
        (startDistance + (handNow.distanceTo(eye) - handAtStart.distanceTo(eye)) * gain).coerceAtLeast(minDistance)

    /**
     * Two hands holding the object: it follows the point between the hands, turns as the line between them turns and
     * scales as they move apart or together (clamped to [ManipulationConstraints.minScale] and
     * [ManipulationConstraints.maxScale]). Without [ManipulationConstraints.allowMove] it turns and scales about its
     * own centre.
     *
     * @param startA the first hand's grab point when the grab started.
     * @param startB the second hand's grab point when the grab started.
     * @param a the first hand's grab point now.
     * @param b the second hand's grab point now.
     * @param start the object's transform when the grab started.
     * @param constraints what may change.
     */
    public fun twoHands(startA: Vec3, startB: Vec3, a: Vec3, b: Vec3, start: ManipulationTransform, constraints: ManipulationConstraints = ManipulationConstraints()): ManipulationTransform {
        val startMid = (startA + startB) * 0.5f
        val mid = (a + b) * 0.5f
        val startSpan = startB - startA
        val span = b - a
        val scale = if (constraints.allowScale && startSpan.length > 1e-3f) {
            clampScale(start.scale * span.length / startSpan.length, constraints)
        } else start.scale
        val ratio = scale / start.scale
        val turn = if (constraints.allowRotate) constrain(fromTo(startSpan, span), constraints) else Quat.IDENTITY
        // Without moving, the object turns and scales about its own centre.
        val position = if (constraints.allowMove) mid + turn.rotate((start.pose.position - startMid) * ratio) else start.pose.position
        return ManipulationTransform(Pose3(position, normalize(turn * start.pose.rotation)), scale)
    }

    /** [scale] clamped to the constraints' limits. */
    public fun clampScale(scale: Float, constraints: ManipulationConstraints): Float =
        scale.coerceIn(constraints.minScale, constraints.maxScale.coerceAtLeast(constraints.minScale))

    /** [turn] limited by the constraints: only its turn about world +Y when [ManipulationConstraints.keepUpright]. */
    public fun constrain(turn: Quat, constraints: ManipulationConstraints): Quat =
        if (constraints.keepUpright) yawOnly(turn) else turn

    /** The part of [q] that turns about world +Y (the heading change of its forward axis). */
    public fun yawOnly(q: Quat): Quat {
        var f = q.rotate(Vec3.FORWARD)
        // Looking straight up or down: take the heading of the right axis instead.
        if (abs(f.y) > 0.99f) f = q.rotate(Vec3.RIGHT).let { r -> Vec3(r.z, 0f, -r.x) }
        val yaw = atan2(-f.x, -f.z)
        return Quat.axisAngle(Vec3.UP, yaw)
    }

    /** The shortest turn taking direction [from] to direction [to]. */
    public fun fromTo(from: Vec3, to: Vec3): Quat {
        val a = from.normalized()
        val b = to.normalized()
        if (a == Vec3.ZERO || b == Vec3.ZERO) return Quat.IDENTITY
        val d = a dot b
        if (d < -0.9999f) {
            // Opposite: half a turn about any axis at right angles to a.
            val axis = (Vec3.RIGHT cross a).let { if (it.length < 1e-3f) Vec3.UP cross a else it }
            return Quat.axisAngle(axis, Math.PI.toFloat())
        }
        val c = a cross b
        return normalize(Quat(c.x, c.y, c.z, 1f + d))
    }

    /**
     * Runs [constraints] in list order on [proposed] (each on the previous one's result) and returns the last result;
     * [proposed] itself when the list is empty. [ObjectManipulator] calls this after its own [ManipulationConstraints];
     * call [TransformConstraint.start] on each constraint first when driving them yourself.
     */
    public fun applyConstraints(proposed: ManipulationTransform, constraints: List<TransformConstraint>, context: ConstraintContext): ManipulationTransform {
        var t = proposed
        for (i in constraints.indices) t = constraints[i].apply(t, context)
        return t
    }

    internal fun normalize(q: Quat): Quat {
        val n = sqrt(q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w)
        return if (n < 1e-6f) Quat.IDENTITY else Quat(q.x / n, q.y / n, q.z / n, q.w / n)
    }
}
