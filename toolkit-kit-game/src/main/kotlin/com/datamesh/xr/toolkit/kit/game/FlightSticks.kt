// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.game

import com.datamesh.xr.toolkit.input.AdaptivePinchRelease
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.PinchDragStick
import com.datamesh.xr.toolkit.input.PinchDragStickConfig
import com.datamesh.xr.toolkit.input.StickState
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Tuning for [FlightSticks]: two pinch sticks in "mode 2" (left hand: throttle up and down, yaw left and right; right
 * hand: pitch forward and back, roll left and right). A plain class (not a data class), so later versions can add a
 * property without breaking apps. The defaults are [FlightSticks.Mode2Hands]: starting points to tune on your device.
 *
 * @property left the left stick: pinch thresholds, smoothing, opening freeze and loss grace (its own travel, dead zone
 *   and cones are not used: the shapes below replace them).
 * @property right the right stick, likewise.
 * @property yaw the shape of the left hand's x (right is +1).
 * @property throttle the shape of the left hand's y (up is +1).
 * @property roll the shape of the right hand's x (right is +1), when [rightRadial] is null.
 * @property pitch the shape of the right hand's z, when [rightRadial] is null; forward (away from the user) is +1.
 * @property rightRadial when set, the right hand is shaped by its drag's length in the horizontal plane
 *   ([StickShaping.radial]) with this shape, keeping the drag's direction, and [roll] and [pitch] are not used. Null:
 *   each of its axes is shaped on its own ([StickShaping.shape]).
 */
public class FlightSticksConfig(
    public val left: PinchDragStickConfig = PinchDragStickConfig(adaptive = AdaptivePinchRelease(), smoothingHz = 3f),
    public val right: PinchDragStickConfig = PinchDragStickConfig(adaptive = AdaptivePinchRelease(), smoothingHz = 6f),
    public val yaw: AxisShape = AxisShape(travelM = 0.07f, deadZoneM = 0.015f, crossCone = 0.45f, expo = 0.5f),
    public val throttle: AxisShape = AxisShape(travelM = 0.06f, deadZoneM = 0.008f, crossCone = 0.3f),
    public val roll: AxisShape = AxisShape(travelM = 0.06f, deadZoneM = 0.008f),
    public val pitch: AxisShape = AxisShape(travelM = 0.06f, deadZoneM = 0.008f),
    public val rightRadial: AxisShape? = AxisShape(travelM = 0.06f, deadZoneM = 0.008f),
)

/**
 * What [FlightSticks] reports: each axis -1..1, 0 while its hand holds no stick or is not tracked this frame.
 *
 * @property throttle the left hand up (+) or down (-).
 * @property yaw the left hand right (+) or left (-).
 * @property pitch the right hand forward, away from the user (+), or back (-).
 * @property roll the right hand right (+) or left (-).
 * @property leftActive whether the left hand holds a stick (also during a short tracking loss, when its axes are 0).
 * @property rightActive whether the right hand holds a stick, likewise.
 */
public class FlightAxes(
    public val throttle: Float,
    public val yaw: Float,
    public val pitch: Float,
    public val roll: Float,
    public val leftActive: Boolean,
    public val rightActive: Boolean,
) {
    /** Whether either hand holds a stick. */
    public val active: Boolean get() = leftActive || rightActive

    /** A readable form, for logs and test messages. */
    override fun toString(): String =
        "FlightAxes(throttle=$throttle, yaw=$yaw, pitch=$pitch, roll=$roll, leftActive=$leftActive, rightActive=$rightActive)"

    /** Constants. */
    public companion object {
        /** No stick held. */
        @JvmField
        public val NONE: FlightAxes = FlightAxes(0f, 0f, 0f, 0f, leftActive = false, rightActive = false)
    }
}

/**
 * Two-hand flight sticks: a [PinchDragStick] per hand, each axis shaped on its own ([AxisShape]: travel, dead zone,
 * cross cone and expo) or the right hand radially. Pinch to place a stick, drag to deflect it, open the fingers to let
 * go. While a hand is not tracked its axes are 0 at once; within the stick's loss grace the stick stays placed and
 * carries on when the hand returns, after it a new pinch is needed.
 *
 * Pure logic: time is [HandsFrame.timeMs], and the frames are the caller's (for example the head's level heading when
 * the pinch started, or the direction of a map for the right hand). The maths is the `flight-sticks` conformance
 * subject (conformance/README.md), which the Godot plugin's `FlightSticks` and `XrFlightSticks` follow. Each stick
 * behaves as [PinchDragStick] does, bit for bit, with its state kept in scalars: [updateInto] allocates nothing.
 *
 * @property config the tuning; replacing it restarts both sticks.
 */
public class FlightSticks(config: FlightSticksConfig = Mode2Hands) {
    private var leftStick = FlightStick(config.left)
    private var rightStick = FlightStick(config.right)

    /** The tuning; setting it restarts both sticks. */
    public var config: FlightSticksConfig = config
        set(value) {
            field = value
            leftStick = FlightStick(value.left)
            rightStick = FlightStick(value.right)
        }

    /** The left stick's state after the latest [update] or [updateInto] (built when read). */
    public val left: StickState get() = leftStick.state()

    /** The right stick's state after the latest [update] or [updateInto] (built when read). */
    public val right: StickState get() = rightStick.state()

    /** Whether the left hand holds a stick after the latest [update] or [updateInto]. */
    public val leftActive: Boolean get() = leftStick.active

    /** Whether the right hand holds a stick after the latest [update] or [updateInto]. */
    public val rightActive: Boolean get() = rightStick.active

    /**
     * Feeds both hands of [hands] and returns the axes. [leftFrame] and [rightFrame] are the reference orientations
     * (only their rotations are used; x right, y up, z toward the user). Allocates the result; [updateInto] does not.
     */
    public fun update(hands: HandsFrame, leftFrame: Pose3 = LEVEL, rightFrame: Pose3 = leftFrame): FlightAxes {
        if (!updateInto(hands, leftFrame, rightFrame, scratch)) return FlightAxes.NONE
        return FlightAxes(scratch[0], scratch[1], scratch[2], scratch[3], leftStick.active, rightStick.active)
    }

    /**
     * [update], written into [out] (throttle, yaw, pitch and roll at indices 0 to 3): allocates nothing, for a game's
     * frame loop. Returns whether either hand holds a stick; [leftActive] and [rightActive] tell which.
     */
    public fun updateInto(hands: HandsFrame, leftFrame: Pose3, rightFrame: Pose3, out: FloatArray): Boolean {
        require(out.size >= 4) { "out needs 4 elements" }
        val l = leftStick; val r = rightStick
        l.step(hands.left, hands.timeMs, leftFrame.rotation)
        r.step(hands.right, hands.timeMs, rightFrame.rotation)
        out[0] = 0f; out[1] = 0f; out[2] = 0f; out[3] = 0f
        if (!l.active && !r.active) return false
        val c = config
        // The same operations as axes(), on the sticks' scalars.
        if (l.active && l.tracked) {
            val q = leftFrame.rotation
            val lx = StickShaping.localX(l.dragX, l.dragY, l.dragZ, q); val ly = StickShaping.localY(l.dragX, l.dragY, l.dragZ, q)
            out[1] = StickShaping.axis(lx, abs(ly), c.yaw)
            out[0] = StickShaping.axis(ly, abs(lx), c.throttle)
        }
        if (r.active && r.tracked) {
            val q = rightFrame.rotation
            val lx = StickShaping.localX(r.dragX, r.dragY, r.dragZ, q); val lz = StickShaping.localZ(r.dragX, r.dragY, r.dragZ, q)
            val radial = c.rightRadial
            if (radial != null) {
                val length = sqrt(lx * lx + lz * lz)
                val k = if (length > 0f) StickShaping.axis(length, 0f, radial) / length else 0f
                out[3] = lx * k; out[2] = -(lz * k)
            } else {
                val ly = StickShaping.localY(r.dragX, r.dragY, r.dragZ, q)
                out[3] = StickShaping.axis(lx, abs(ly), c.roll)
                out[2] = -StickShaping.axis(lz, maxOf(abs(lx), abs(ly)), c.pitch)
            }
        }
        return true
    }

    /** [updateInto] with the level frame for both hands. */
    public fun updateInto(hands: HandsFrame, out: FloatArray): Boolean = updateInto(hands, LEVEL, LEVEL, out)

    private val scratch = FloatArray(4)

    /** Ends both sticks now (for example on a pause or a reset); a hand still pinching must open before a new stick. */
    public fun release() {
        leftStick.release(); rightStick.release()
    }

    /** Presets and the shaping step on its own. */
    public companion object {
        private val LEVEL = Pose3()

        /**
         * Two-hand mode 2 flight: yaw 7 cm travel, 15 mm dead zone, cross cone 0.45 and expo 0.5; throttle 6 cm, 8 mm,
         * cone 0.3; the right hand radial, 6 cm and 8 mm; left smoothing 3 Hz, right 6 Hz; the adaptive pinch release.
         * The pinch thresholds are the toolkit's defaults. Values a game uses on optical see-through glasses, as
         * starting points: tune them on your device.
         */
        @JvmField
        public val Mode2Hands: FlightSticksConfig = FlightSticksConfig()

        /**
         * The axes of two sticks' states: [left] and [right] as their sticks returned them this frame, whether each
         * hand is tracked this frame, and the frames their offsets are measured in. A hand that holds no stick or is
         * not tracked gives 0. For apps that run the sticks themselves (the Godot node does).
         */
        public fun axes(
            left: StickState, leftTracked: Boolean, leftFrame: Quat,
            right: StickState, rightTracked: Boolean, rightFrame: Quat,
            config: FlightSticksConfig,
        ): FlightAxes {
            if (!left.active && !right.active) return FlightAxes.NONE
            // StickShaping.shapeInto and radialInto, written out so that only the result is allocated.
            var throttle = 0f; var yaw = 0f; var pitch = 0f; var roll = 0f
            if (left.active && leftTracked) {
                val o = left.offset
                val lx = StickShaping.localX(o, leftFrame); val ly = StickShaping.localY(o, leftFrame)
                yaw = StickShaping.axis(lx, abs(ly), config.yaw)
                throttle = StickShaping.axis(ly, abs(lx), config.throttle)
            }
            if (right.active && rightTracked) {
                val o = right.offset
                val lx = StickShaping.localX(o, rightFrame); val lz = StickShaping.localZ(o, rightFrame)
                val radial = config.rightRadial
                if (radial != null) {
                    val length = sqrt(lx * lx + lz * lz)
                    val k = if (length > 0f) StickShaping.axis(length, 0f, radial) / length else 0f
                    roll = lx * k; pitch = -(lz * k)
                } else {
                    val ly = StickShaping.localY(o, rightFrame)
                    roll = StickShaping.axis(lx, abs(ly), config.roll)
                    pitch = -StickShaping.axis(lz, maxOf(abs(lx), abs(ly)), config.pitch)
                }
            }
            return FlightAxes(throttle, yaw, pitch, roll, left.active, right.active)
        }
    }
}
