// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Where a manipulated object is: an ActivitySpace pose and a uniform scale. This is what [ObjectManipulator] and
 * [BoundsControl] produce and what [applyManipulation] writes to a SceneCore entity.
 *
 * @property pose the object's pose (its centre and rotation) in ActivitySpace.
 * @property scale the object's uniform scale; 1 is its authored size.
 */
public data class ManipulationTransform(val pose: Pose3 = Pose3(), val scale: Float = 1f)

/**
 * A box turned by a pose: an object's bounds in ActivitySpace.
 *
 * @property pose the box's centre and rotation.
 * @property halfExtents half the box's size along its local x, y and z axes, metres (already scaled).
 */
public data class OrientedBox(val pose: Pose3, val halfExtents: Vec3) {
    /** The box's centre. */
    public val centre: Vec3 get() = pose.position

    /**
     * The eight corners in ActivitySpace. Corner `i` has local sign +x when bit 0 of `i` is set, +y for bit 1 and +z for
     * bit 2 (so corner 0 is (-x, -y, -z) and corner 7 is (+x, +y, +z)).
     */
    public val corners: List<Vec3>
        get() = List(8) { i -> pose.transformPoint(cornerLocal(i)) }

    /** Corner [i] in the box's own frame (see [corners]). */
    public fun cornerLocal(i: Int): Vec3 = Vec3(
        if (i and 1 != 0) halfExtents.x else -halfExtents.x,
        if (i and 2 != 0) halfExtents.y else -halfExtents.y,
        if (i and 4 != 0) halfExtents.z else -halfExtents.z,
    )

    /** Whether [point] is inside the box (or on its surface). */
    public fun contains(point: Vec3): Boolean = distanceTo(point) == 0f

    /** The point of the box (on its surface, or [point] itself inside it) nearest to [point]. */
    internal fun closestPoint(point: Vec3): Vec3 {
        val l = pose.inverseTransformPoint(point)
        return pose.transformPoint(Vec3(l.x.coerceIn(-halfExtents.x, halfExtents.x), l.y.coerceIn(-halfExtents.y, halfExtents.y),
            l.z.coerceIn(-halfExtents.z, halfExtents.z)))
    }

    /** The distance from [point] to the box, metres: 0 inside. */
    public fun distanceTo(point: Vec3): Float {
        val l = pose.inverseTransformPoint(point)
        val dx = max(abs(l.x) - halfExtents.x, 0f)
        val dy = max(abs(l.y) - halfExtents.y, 0f)
        val dz = max(abs(l.z) - halfExtents.z, 0f)
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    /**
     * The distance along [ray] to where it enters the box, or null when it misses or the box is behind the origin. A ray
     * that starts inside the box hits it at 0.
     */
    public fun intersect(ray: Ray3): Float? {
        val local = ray.toLocal(pose)
        val o = floatArrayOf(local.origin.x, local.origin.y, local.origin.z)
        val d = floatArrayOf(local.direction.x, local.direction.y, local.direction.z)
        val h = floatArrayOf(halfExtents.x, halfExtents.y, halfExtents.z)
        var near = Float.NEGATIVE_INFINITY
        var far = Float.POSITIVE_INFINITY
        for (a in 0..2) {
            if (abs(d[a]) < 1e-8f) {
                if (abs(o[a]) > h[a]) return null
            } else {
                var t1 = (-h[a] - o[a]) / d[a]
                var t2 = (h[a] - o[a]) / d[a]
                if (t1 > t2) { val s = t1; t1 = t2; t2 = s }
                near = max(near, t1)
                far = minOf(far, t2)
                if (near > far) return null
            }
        }
        if (far < 0f) return null
        return max(near, 0f)
    }

    /** Constructors. */
    public companion object {
        /** The bounds of an object whose unscaled half size is [halfExtents], placed and scaled by [transform]. */
        public fun of(transform: ManipulationTransform, halfExtents: Vec3): OrientedBox =
            OrientedBox(transform.pose, halfExtents * transform.scale)
    }
}
