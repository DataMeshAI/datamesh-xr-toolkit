// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.atan2
import kotlin.math.tan

/** What dragging a [BoundsHandle] does. */
public enum class BoundsHandleKind {
    /** A corner: drag away from or toward the centre to scale uniformly about the centre. */
    SCALE,

    /** The middle of an edge: drag around the edge's axis to turn the object about its centre. */
    ROTATE,
}

/**
 * One handle of a [BoundsControl], in ActivitySpace.
 *
 * @property index a stable number for the handle: 0..7 for the corners (see [OrientedBox.corners]), 8..19 for the
 *   edges (four along the local x axis, then y, then z).
 * @property kind what dragging it does.
 * @property position where it is drawn and grabbed.
 * @property axis for [BoundsHandleKind.ROTATE], the axis it turns about (the edge's direction, unit length); for
 *   [BoundsHandleKind.SCALE], the direction from the centre to the corner.
 */
public data class BoundsHandle(val index: Int, val kind: BoundsHandleKind, val position: Vec3, val axis: Vec3)

/**
 * Tuning for [BoundsControl]. Starting points to tune on a device.
 *
 * @property nearRadiusM a pinch within this distance of a handle grabs it, metres; capped for a small object (see
 *   [BoundsControl.nearRadius]).
 * @property farRadiusM a hand ray passing within this distance of a handle grabs it, metres; capped as
 *   [nearRadiusM] is (see [BoundsControl.farRadius]).
 * @property scaleHandles whether the corner (scale) handles are offered.
 * @property rotateHandles whether the edge (rotate) handles are offered.
 */
public data class BoundsControlConfig(
    val nearRadiusM: Float = 0.03f,
    val farRadiusM: Float = 0.05f,
    val scaleHandles: Boolean = true,
    val rotateHandles: Boolean = true,
)

/**
 * A bounding box with handles around an object: corner handles scale it, edge handles turn it. [handles] lists them
 * for drawing, [hitTest] finds the one a pinch or ray grabs, and [begin] / [drag] / [end] run a drag. The object's
 * [ManipulationConstraints] apply: no scale handles without `allowScale`, no rotate handles without `allowRotate`,
 * and with `keepUpright` only the vertical edges turn it.
 *
 * Pure state; [ObjectManipulator] drives it from hands when its `bounds` is set and [visible].
 *
 * @property config the handle sizes and which handles are offered.
 */
public class BoundsControl(public var config: BoundsControlConfig = BoundsControlConfig()) {
    /** Whether the handles are shown and can be grabbed (an app bar's Adjust turns this on). */
    public var visible: Boolean = false

    /**
     * The reach of a hand ray round each handle as an angle seen from the ray's origin, degrees, or 0 (the default)
     * for [BoundsControlConfig.farRadiusM] alone. A handle a metre or more away is a small target for a jittery hand
     * ray: with this set, a ray passing within this angle of a handle grabs it (and hovers it) even beyond
     * [farRadius], up to [MaxAngularReachFraction] of the box's middle side, so the middle of each face stays the
     * object's own. 2.5 is a starting point on a device (MRTK keeps handles about that size in view); tune it there.
     * See [farRadius] with a distance.
     */
    public var farRadiusDeg: Float = 0f

    /** The handle being dragged, or null. */
    public var active: BoundsHandle? = null
        private set

    private var startPoint: Vec3 = Vec3.ZERO
    private var start: ManipulationTransform = ManipulationTransform()

    /** The handles around [box] allowed by [constraints] and [config]. */
    public fun handles(box: OrientedBox, constraints: ManipulationConstraints = ManipulationConstraints()): List<BoundsHandle> =
        handles(box, config, constraints)

    /**
     * The handle within reach of a pinch at [point] (within [nearRadius] of it), nearest first, or null.
     */
    public fun hitTest(box: OrientedBox, point: Vec3, constraints: ManipulationConstraints = ManipulationConstraints()): BoundsHandle? {
        val r = nearRadius(box)
        return handles(box, constraints).filter { it.position.distanceTo(point) <= r }.minByOrNull { it.position.distanceTo(point) }
    }

    /**
     * The handle [ray] passes nearest, within [farRadius] of it, and how far along the ray it is; or null. Handles
     * about as near the ray (within a fifth of the radius, such as a flat box's front and back corners seen face on)
     * go to the one nearer along the ray. So the handle drawn under the ray is the one grabbed, even where another
     * handle's reach overlaps it.
     */
    public fun hitTest(box: OrientedBox, ray: Ray3, constraints: ManipulationConstraints = ManipulationConstraints()): Pair<BoundsHandle, Float>? {
        val all = handles(box, constraints)
        // Each handle's reach at its distance along the ray (farRadiusDeg); the same for all without it.
        // First the nearest miss distance (as a fraction of the reach), then the nearest along the ray among the
        // handles about as near.
        var nearest = Float.MAX_VALUE
        for (i in all.indices) {
            val h = all[i]
            val t = (h.position - ray.origin) dot ray.direction
            val r = farRadius(box, t)
            val d = ray.at(t).distanceTo(h.position) / r
            if (t >= 0f && d <= 1f && d < nearest) nearest = d
        }
        if (nearest == Float.MAX_VALUE) return null
        var best: BoundsHandle? = null
        var bestT = 0f
        for (i in all.indices) {
            val h = all[i]
            val t = (h.position - ray.origin) dot ray.direction
            val r = farRadius(box, t)
            val d = ray.at(t).distanceTo(h.position) / r
            if (t < 0f || d > 1f || d > nearest + TieFraction) continue
            if (best == null || t < bestT) { best = h; bestT = t }
        }
        return best?.let { it to bestT }
    }

    /**
     * How near a pinch must come to a handle of [box] to grab it, metres: [BoundsControlConfig.nearRadiusM], but no
     * more than [MaxRadiusFraction] of the box's middle side, so a small object can still be grabbed between its
     * handles. Draw a handle's reach with this.
     */
    public fun nearRadius(box: OrientedBox): Float = reach(box, config.nearRadiusM)

    /**
     * How near a hand ray must pass a handle of [box] to grab it, metres: [BoundsControlConfig.farRadiusM], capped as
     * [nearRadius] is.
     */
    public fun farRadius(box: OrientedBox): Float = reach(box, config.farRadiusM)

    /**
     * How near a hand ray must pass a handle of [box] that is [distanceM] along it to grab it, metres: [farRadius],
     * or with [farRadiusDeg] set the larger of that and the angle's width at that distance, at most
     * [MaxAngularReachFraction] of the box's middle side. Draw a far handle's reach with this.
     */
    public fun farRadius(box: OrientedBox, distanceM: Float): Float {
        val r = farRadius(box)
        val deg = farRadiusDeg
        if (deg <= 0f || distanceM <= 0f) return r
        val angular = distanceM * tan(Math.toRadians(deg.toDouble()).toFloat())
        return maxOf(r, minOf(angular, middleSide(box) * MaxAngularReachFraction))
    }

    /** Starts dragging [handle], grabbed at [point], with the object at [transform]. */
    public fun begin(handle: BoundsHandle, point: Vec3, transform: ManipulationTransform) {
        active = handle; startPoint = point; start = transform
    }

    /**
     * The object's transform with the grab point now at [point], or the start transform when nothing is being
     * dragged.
     */
    public fun drag(point: Vec3, constraints: ManipulationConstraints = ManipulationConstraints()): ManipulationTransform {
        val h = active ?: return start
        return when (h.kind) {
            BoundsHandleKind.SCALE -> {
                val scale = scaleDrag(start.pose.position, startPoint, point, start.scale, constraints)
                start.copy(scale = scale)
            }
            BoundsHandleKind.ROTATE -> {
                val turn = rotateDrag(start.pose.position, h.axis, startPoint, point)
                start.copy(pose = Pose3(start.pose.position, ManipulationMath.normalize(turn * start.pose.rotation)))
            }
        }
    }

    /** Ends the drag. */
    public fun end() { active = null }

    /** Handle geometry and drag maths. */
    public companion object {
        /**
         * A handle's reach is at most this fraction of the object's middle side (the second longest of its three
         * sides; the shorter of the two for a flat card), so that at any scale the object's middle is out of every
         * handle's reach and can be grabbed itself.
         */
        public const val MaxRadiusFraction: Float = 0.4f

        /**
         * A handle's angular reach ([farRadiusDeg]) is at most this fraction of the object's middle side: more than
         * [MaxRadiusFraction], since a far ray is less precise than a pinch, but still short of the middle of a face,
         * which stays the object's own.
         */
        public const val MaxAngularReachFraction: Float = 0.45f

        /** Handles within this fraction of the radius of the nearest one to the ray count as a tie (see hitTest). */
        private const val TieFraction = 0.2f

        private fun reach(box: OrientedBox, radiusM: Float): Float = minOf(radiusM, middleSide(box) * MaxRadiusFraction)

        /** The middle of the box's three sides (the second longest), metres. */
        private fun middleSide(box: OrientedBox): Float {
            val e = box.halfExtents
            val a = e.x; val b = e.y; val c = e.z
            return maxOf(minOf(a, b), minOf(maxOf(a, b), c)) * 2f
        }

        /** The handles around [box]: the corners, then the edge midpoints, filtered by [config] and [constraints]. */
        public fun handles(box: OrientedBox, config: BoundsControlConfig, constraints: ManipulationConstraints): List<BoundsHandle> {
            val out = ArrayList<BoundsHandle>(20)
            val c = box.centre
            if (config.scaleHandles && constraints.allowScale) {
                box.corners.forEachIndexed { i, p -> out += BoundsHandle(i, BoundsHandleKind.SCALE, p, (p - c).normalized()) }
            }
            if (config.rotateHandles && constraints.allowRotate) {
                val e = box.halfExtents
                for (axis in 0..2) {
                    // keepUpright: only the edges along local y (vertical while the object is upright) turn it.
                    if (constraints.keepUpright && axis != 1) continue
                    for (k in 0..3) {
                        val s1 = if (k and 1 != 0) 1f else -1f
                        val s2 = if (k and 2 != 0) 1f else -1f
                        val local = when (axis) {
                            0 -> Vec3(0f, s1 * e.y, s2 * e.z)
                            1 -> Vec3(s1 * e.x, 0f, s2 * e.z)
                            else -> Vec3(s1 * e.x, s2 * e.y, 0f)
                        }
                        val dir = when (axis) { 0 -> Vec3.RIGHT; 1 -> Vec3.UP; else -> Vec3(0f, 0f, 1f) }
                        val worldAxis = if (constraints.keepUpright) Vec3.UP else box.pose.rotation.rotate(dir)
                        out += BoundsHandle(8 + axis * 4 + k, BoundsHandleKind.ROTATE, box.pose.transformPoint(local), worldAxis)
                    }
                }
            }
            return out
        }

        /**
         * The scale after dragging a corner from [from] to [to]: [startScale] times the ratio of their distances from
         * [centre], clamped by [constraints].
         */
        public fun scaleDrag(centre: Vec3, from: Vec3, to: Vec3, startScale: Float, constraints: ManipulationConstraints = ManipulationConstraints()): Float {
            val d0 = from.distanceTo(centre)
            if (d0 < 1e-4f) return startScale
            return ManipulationMath.clampScale(startScale * to.distanceTo(centre) / d0, constraints)
        }

        /**
         * The turn about [axis] (through [centre]) that takes the direction toward [from] to the direction toward [to],
         * both seen along the axis.
         */
        public fun rotateDrag(centre: Vec3, axis: Vec3, from: Vec3, to: Vec3): Quat {
            val n = axis.normalized()
            val a = (from - centre).let { it - n * (it dot n) }
            val b = (to - centre).let { it - n * (it dot n) }
            if (a.length < 1e-4f || b.length < 1e-4f) return Quat.IDENTITY
            val angle = atan2((a cross b) dot n, a dot b)
            return Quat.axisAngle(n, angle)
        }
    }
}
