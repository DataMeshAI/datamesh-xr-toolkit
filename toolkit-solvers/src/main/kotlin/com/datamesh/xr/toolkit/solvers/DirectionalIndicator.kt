// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max

/**
 * Thresholds for [DirectionalIndicator]. Starting points to tune on a device.
 *
 * @property halfFovHorizontalDeg the target counts as out of view beyond this far left or right of the gaze, degrees.
 *   Defaults to [CardPlacement.OffViewYawDeg].
 * @property halfFovVerticalDeg the target counts as out of view beyond this far above or below the gaze, degrees.
 *   Defaults to [CardPlacement.OffViewPitchDeg].
 * @property hysteresisDeg once out of view, the target must come this far back inside the limits to count as in view
 *   again, so the arrow does not flicker at the edge, degrees.
 * @property edgeInset the arrow sits this fraction of the way in from the view edge (0 = on the edge).
 */
public data class DirectionalIndicatorConfig(
    val halfFovHorizontalDeg: Float = CardPlacement.OffViewYawDeg,
    val halfFovVerticalDeg: Float = CardPlacement.OffViewPitchDeg,
    val hysteresisDeg: Float = 3f,
    val edgeInset: Float = 0.1f,
)

/**
 * Where an edge-of-view arrow goes. Coordinates are normalised over the view: x from -1 (left edge) to 1 (right edge),
 * y from -1 (bottom) to 1 (top), centre 0.
 *
 * @property outOfView whether the target is out of view (with hysteresis): show the arrow only while true.
 * @property x the arrow's horizontal position, -1 .. 1, right positive.
 * @property y the arrow's vertical position, -1 .. 1, up positive (flip it for screen coordinates).
 * @property rotationDeg the direction the arrow points, degrees counter-clockwise from pointing right (90 = up).
 * @property offset the target's angular offset from the gaze, in the head's frame.
 */
public data class IndicatorState(
    val outOfView: Boolean,
    val x: Float,
    val y: Float,
    val rotationDeg: Float,
    val offset: CardPlacement.Offset,
)

/**
 * An edge-of-view arrow toward a target the wearer cannot see, like MRTK3's DirectionalIndicator: whether the target is
 * outside the view cone, where on the view edge the arrow goes, and which way it points.
 *
 * Angles come from [CardPlacement.offset] measured in the head's own frame, so the arrow follows head roll (it is drawn
 * head-locked). A target behind the wearer keeps the arrow on the side it was last on until the target comes round
 * again, so it does not flip from edge to edge near 180 degrees. Timing (show only after a while, speak, earcon) is
 * [OffViewWatch]'s job: feed it [IndicatorState.outOfView].
 *
 * Pure maths: call [update] once per frame with the head pose and the target position (ActivitySpace).
 *
 * @property config the thresholds.
 */
public class DirectionalIndicator(public var config: DirectionalIndicatorConfig = DirectionalIndicatorConfig()) {
    private var out = false
    private var side = 0f

    /** The arrow for a target at [target] seen from [head]. */
    public fun update(head: Pose3, target: Vec3): IndicatorState {
        val offset = offset(head, target)
        val c = config
        out = if (out) {
            offset.outOfView(c.halfFovHorizontalDeg - c.hysteresisDeg, c.halfFovVerticalDeg - c.hysteresisDeg)
        } else {
            offset.outOfView(c.halfFovHorizontalDeg, c.halfFovVerticalDeg)
        }
        // Behind the wearer the yaw jumps between +180 and -180 with tiny head motion: hold the last side there.
        val behind = abs(offset.yaw) > BehindDeg
        val yaw = if (behind && side != 0f) side * abs(offset.yaw) else offset.yaw
        if (!behind && abs(offset.yaw) > 1e-3f) side = if (offset.yaw > 0f) 1f else -1f
        return edge(CardPlacement.Offset(yaw, offset.pitch), out, c)
    }

    /** Forgets the hysteresis and the side memory. */
    public fun reset() {
        out = false
        side = 0f
    }

    /** Pure helpers. */
    public companion object {
        /** Beyond this yaw (degrees) the target counts as behind, where the arrow keeps its last side. */
        public const val BehindDeg: Float = 150f

        /** The offset of [target] from the gaze of [head], in the head's frame (yaw positive to the left, pitch up). */
        public fun offset(head: Pose3, target: Vec3): CardPlacement.Offset {
            val l = head.inverseTransformPoint(target)
            return CardPlacement.offset(CardPlacement.Head(Origin, 0f, 0f), CardPlacement.Point(l.x, l.y, l.z))
        }

        /**
         * The arrow for an [offset], placed on the view rectangle (inset by [DirectionalIndicatorConfig.edgeInset]) in
         * the direction of the target, with [outOfView] passed through.
         */
        public fun edge(offset: CardPlacement.Offset, outOfView: Boolean, config: DirectionalIndicatorConfig = DirectionalIndicatorConfig()): IndicatorState {
            // Screen direction: yaw is positive to the left, so right is -yaw. Normalised so the view is a unit square.
            var sx = -offset.yaw / config.halfFovHorizontalDeg.coerceAtLeast(1e-3f)
            var sy = offset.pitch / config.halfFovVerticalDeg.coerceAtLeast(1e-3f)
            if (abs(sx) < 1e-6f && abs(sy) < 1e-6f) sy = -1f
            val m = max(abs(sx), abs(sy))
            val reach = (1f - config.edgeInset).coerceIn(0f, 1f) / m
            sx *= reach
            sy *= reach
            return IndicatorState(outOfView, sx, sy, CardPlacement.deg(atan2(sy, sx)), offset)
        }

        private val Origin = CardPlacement.Point(0f, 0f, 0f)
    }
}
