// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.game

import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * The shape of one stick axis: how far the hand moves for a full axis, how far it may drift without moving it, how
 * much the other axis suppresses it, and how gently it starts. A plain class (not a data class), so later versions can
 * add a property without breaking apps. The defaults are those of [com.datamesh.xr.toolkit.input.PinchDragStickConfig]
 * (6 cm travel, 8 mm dead zone, no cone, linear): starting points to tune on your device.
 *
 * @property travelM the drag along the axis that gives a full axis (1), metres.
 * @property deadZoneM drags shorter than this along the axis give 0, metres.
 * @property crossCone widens the dead zone by this times the drag across the axis (0 turns it off), so a hand that
 *   moves mostly along another axis does not move this one. See [StickShaping.shape] for which drag counts as across.
 * @property expo how gently the axis starts, 0 (linear, the default) to 1 (cubic): the shaped value `s` becomes
 *   `s * (1 - expo + expo * s * s)`, so full deflection stays 1 and small drags give less.
 */
public class AxisShape(
    public val travelM: Float = 0.06f,
    public val deadZoneM: Float = 0.008f,
    public val crossCone: Float = 0f,
    public val expo: Float = 0f,
) {
    /** A readable form, for logs and test messages. */
    override fun toString(): String = "AxisShape(travelM=$travelM, deadZoneM=$deadZoneM, crossCone=$crossCone, expo=$expo)"
}

/**
 * Shapes a stick's drag (for example [com.datamesh.xr.toolkit.input.StickState.offset]) into axes -1..1, with a shape
 * per axis ([shape]) or one shape for the drag's length in a plane ([radial]). Pure functions in `Float`; the forms
 * that write into a caller's array allocate nothing, so they can run every frame. The maths is the `flight-sticks`
 * conformance subject (conformance/README.md); the Godot plugin's `StickShaping` gives the same results.
 */
public object StickShaping {
    /**
     * [offset] (tracking space, metres) measured in [frame] (x right, y up, z toward the user) and shaped per axis by
     * [x], [y] and [z]. The cross cones compare the other axis as [com.datamesh.xr.toolkit.input.PinchDragStick] does:
     * x's dead zone grows with |y|, y's with |x|, and z's with the larger of |x| and |y|. With default shapes and no
     * expo this equals the stick's own axes.
     */
    public fun shape(offset: Vec3, frame: Quat, x: AxisShape, y: AxisShape, z: AxisShape): Vec3 {
        val out = FloatArray(3)
        shapeInto(offset, frame, x, y, z, out)
        return Vec3(out[0], out[1], out[2])
    }

    /** [shape], written into [out] (x, y, z at indices 0 to 2): allocates nothing. */
    public fun shapeInto(offset: Vec3, frame: Quat, x: AxisShape, y: AxisShape, z: AxisShape, out: FloatArray) {
        require(out.size >= 3) { "out needs 3 elements" }
        val lx = localX(offset, frame); val ly = localY(offset, frame); val lz = localZ(offset, frame)
        out[0] = axis(lx, abs(ly), x)
        out[1] = axis(ly, abs(lx), y)
        out[2] = axis(lz, maxOf(abs(lx), abs(ly)), z)
    }

    /**
     * [offset] measured in [frame], with y dropped, shaped by its length in the frame's horizontal (x-z) plane: the
     * dead zone, travel and expo of [shape] apply to the length, and the direction is kept. Returns (x, 0, z), whose
     * length is at most 1. For a stick that steers in any direction, such as a hand flying over a map. [shape]'s
     * cross cone is not used.
     */
    public fun radial(offset: Vec3, frame: Quat, shape: AxisShape): Vec3 {
        val out = FloatArray(3)
        radialInto(offset, frame, shape, out)
        return Vec3(out[0], out[1], out[2])
    }

    /** [radial], written into [out] (x, y, z at indices 0 to 2; y is 0): allocates nothing. */
    public fun radialInto(offset: Vec3, frame: Quat, shape: AxisShape, out: FloatArray) {
        require(out.size >= 3) { "out needs 3 elements" }
        val lx = localX(offset, frame); val lz = localZ(offset, frame)
        val length = sqrt(lx * lx + lz * lz)
        val amount = axis(length, 0f, shape)
        val k = if (length > 0f) amount / length else 0f
        out[0] = lx * k; out[1] = 0f; out[2] = lz * k
    }

    /**
     * One axis: [along] (the drag along it, metres) with [across] (the drag across it that its cone compares, metres)
     * shaped by [shape]: `s = sign(along) * clamp((|along| - dead) / max(travelM - dead, 0.01), 0, 1)` with
     * `dead = max(deadZoneM, crossCone * across)`, then the expo.
     */
    public fun axis(along: Float, across: Float, shape: AxisShape): Float {
        val dead = maxOf(shape.deadZoneM, shape.crossCone * across)
        val s = sign(along) * ((abs(along) - dead) / maxOf(shape.travelM - dead, 0.01f)).coerceIn(0f, 1f)
        val e = shape.expo
        return if (e == 0f) s else s * (1f - e + e * s * s)
    }

    // inverse(frame).rotate(offset), one component at a time (v' = v + w t + q x t with t = 2 (q x v), q conjugated).
    private fun tx(y: Float, z: Float, q: Quat) = (-q.y * z + q.z * y) * 2f
    private fun ty(x: Float, z: Float, q: Quat) = (-q.z * x + q.x * z) * 2f
    private fun tz(x: Float, y: Float, q: Quat) = (-q.x * y + q.y * x) * 2f
    internal fun localX(x: Float, y: Float, z: Float, q: Quat) = x + tx(y, z, q) * q.w + (-q.y * tz(x, y, q) + q.z * ty(x, z, q))
    internal fun localY(x: Float, y: Float, z: Float, q: Quat) = y + ty(x, z, q) * q.w + (-q.z * tx(y, z, q) + q.x * tz(x, y, q))
    internal fun localZ(x: Float, y: Float, z: Float, q: Quat) = z + tz(x, y, q) * q.w + (-q.x * ty(x, z, q) + q.y * tx(y, z, q))
    internal fun localX(o: Vec3, q: Quat) = localX(o.x, o.y, o.z, q)
    internal fun localY(o: Vec3, q: Quat) = localY(o.x, o.y, o.z, q)
    internal fun localZ(o: Vec3, q: Quat) = localZ(o.x, o.y, o.z, q)
}
