// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Tuning of [HandConstraintSolver.solve], in metres. Tune on your device.
 *
 * @property palmHalfWidthM from the palm joint to the edge of the hand.
 * @property gapM the air between that edge and the menu's near side.
 * @property raiseM how far the menu sits above the palm.
 */
public data class HandConstraintConfig(
    val palmHalfWidthM: Float = 0.04f,
    val gapM: Float = 0.03f,
    val raiseM: Float = 0.02f,
) {
    /** Constants. */
    public companion object {
        /** The default tuning. */
        public val DEFAULT: HandConstraintConfig = HandConstraintConfig()
    }
}

/**
 * Where a hand menu goes beside a raised palm, following the hand as it moves.
 *
 * Adapted from MRTK3's `HandConstraint` / `HandConstraintPalmUp`: the menu sits in the hand's ulnar safe zone, offset
 * in the camera's frame, and faces the camera without rolling with the wrist.
 *
 * Side: the ulnar side (MRTK3's default safe zone). With the palm turned toward the user that is toward the body's
 * centre: the LEFT hand's menu appears to the user's right of the palm, the RIGHT hand's to the left, so the other
 * hand's index finger reaches it without crossing the palm. "Right" is taken from the line of sight (eye to palm) and
 * world up, not from the palm's axes, so twisting the wrist does not swing the menu around.
 */
public object HandConstraintSolver {

    /**
     * The menu panel's centre pose in ActivitySpace for a palm at [palm] on [side], seen from [eye], for a menu
     * [menuWidthM] x [menuHeightM]. The pose's +Z faces the eye (the face an Android XR panel shows) and its +Y stays as
     * close to world up as it can (no roll with the wrist).
     */
    public fun solve(
        palm: Pose3,
        side: HandSide,
        eye: Vec3,
        menuWidthM: Float,
        @Suppress("UNUSED_PARAMETER") menuHeightM: Float,
        config: HandConstraintConfig = HandConstraintConfig.DEFAULT,
    ): Pose3 {
        val towardPalm = palm.position - eye
        val viewRight = viewRight(towardPalm)
        val lateral = if (side == HandSide.LEFT) viewRight else -viewRight
        val centre = palm.position +
            lateral * (config.palmHalfWidthM + config.gapM + menuWidthM / 2) +
            Vec3.UP * config.raiseM
        return Pose3(centre, Quat.lookRotation(centre - eye, Vec3.UP))
    }

    /**
     * Exponential smoothing toward [next] (position) and nlerp (rotation): after [halfLifeMs] the pose has moved half
     * of the way. [prev] null (the menu just appeared) returns [next] as is.
     */
    public fun smooth(prev: Pose3?, next: Pose3, dtMs: Long, halfLifeMs: Long = 60): Pose3 {
        if (prev == null || halfLifeMs <= 0L) return next
        if (dtMs <= 0L) return prev
        val t = 1f - 0.5f.pow(dtMs.toFloat() / halfLifeMs)
        val p = prev.position + (next.position - prev.position) * t
        return Pose3(p, nlerp(prev.rotation, next.rotation, t))
    }

    /** The user's right for a line of sight [towardTarget]; looking straight up or down, world +X. */
    internal fun viewRight(towardTarget: Vec3): Vec3 {
        val r = (towardTarget cross Vec3.UP).normalized()
        return if (r == Vec3.ZERO) Vec3.RIGHT else r
    }

    /** Normalised linear blend of two unit quaternions along the shorter arc. */
    internal fun nlerp(a: Quat, b: Quat, t: Float): Quat {
        val dot = a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w
        val s = if (dot < 0f) -1f else 1f
        val x = a.x + (b.x * s - a.x) * t
        val y = a.y + (b.y * s - a.y) * t
        val z = a.z + (b.z * s - a.z) * t
        val w = a.w + (b.w * s - a.w) * t
        val n = sqrt(x * x + y * y + z * z + w * w)
        return if (abs(n) < 1e-6f) b else Quat(x / n, y / n, z / n, w / n)
    }
}
