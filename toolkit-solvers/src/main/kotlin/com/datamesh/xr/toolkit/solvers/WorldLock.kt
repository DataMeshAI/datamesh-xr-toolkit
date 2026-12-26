// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.anchors.AnchorState
import com.datamesh.xr.toolkit.anchors.AnchorTracking
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Thresholds for [WorldLock]. Starting points to tune on a device.
 *
 * @property halfLifeMs small anchor corrections are eased in: the remaining gap halves every this many milliseconds.
 *   0 snaps to every new pose.
 * @property snapM a correction larger than this (a relocalisation) jumps at once instead of gliding across the room,
 *   metres.
 */
public data class WorldLockConfig(val halfLifeMs: Float = 80f, val snapM: Float = 0.25f)

/**
 * Holds content at a world pose given by an anchor. Feed it the anchor's state every frame ([update]): while the
 * anchor is tracked the content follows its pose (small corrections eased, large ones snapped); when tracking is lost
 * the content stays at the last good pose and [tracking] says so, until the anchor comes back.
 *
 * Pure state on a caller's clock.
 *
 * @param config the thresholds (see [WorldLock.config]).
 * @param offset the content's pose relative to the anchor (see [WorldLock.offset]).
 */
public class WorldLock(
    config: WorldLockConfig = WorldLockConfig(),
    offset: Pose3 = Pose3(),
) {
    /** The thresholds. */
    public var config: WorldLockConfig = config

    /** The content's pose relative to the anchor (identity: the content sits on the anchor). */
    public var offset: Pose3 = offset

    /** The content's pose (ActivitySpace), or null before the anchor was ever tracked. */
    public var pose: Pose3? = null
        private set

    /** The anchor's tracking at the last [update]. */
    public var tracking: AnchorTracking = AnchorTracking.PAUSED
        private set

    /** When tracking was last lost (the [update] time), or null while tracked. */
    public var lostSinceMs: Long? = null
        private set

    private var lastMs: Long? = null

    /** Whether the content is held at a stale pose: tracking is paused or stopped. */
    public val lost: Boolean get() = tracking != AnchorTracking.TRACKING

    /** Advances to [nowMs] with the anchor's latest [state]; returns the content's pose (null until first tracked). */
    public fun update(state: AnchorState, nowMs: Long): Pose3? {
        val dt = (nowMs - (lastMs ?: nowMs)).coerceAtLeast(0L)
        lastMs = nowMs
        tracking = state.tracking
        if (state.tracking != AnchorTracking.TRACKING) {
            if (lostSinceMs == null) lostSinceMs = nowMs
            return pose
        }
        lostSinceMs = null
        val goal = state.pose.compose(offset)
        val current = pose
        val jump = current == null || current.position.distanceTo(goal.position) > config.snapM
        pose = if (jump || config.halfLifeMs <= 0f) goal else {
            val k = 1f - exp(-ln(2f) * dt / config.halfLifeMs)
            Pose3(current!!.position + (goal.position - current.position) * k, nlerp(current.rotation, goal.rotation, k))
        }
        return pose
    }

    /** Forgets the pose (for example after releasing the anchor). */
    public fun reset() {
        pose = null; lastMs = null; lostSinceMs = null; tracking = AnchorTracking.PAUSED
    }

    private fun nlerp(a: Quat, b: Quat, t: Float): Quat {
        // Take the short way round, then normalise the blend.
        val s = if (a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w < 0f) -1f else 1f
        val x = a.x + (b.x * s - a.x) * t; val y = a.y + (b.y * s - a.y) * t
        val z = a.z + (b.z * s - a.z) * t; val w = a.w + (b.w * s - a.w) * t
        val n = sqrt(x * x + y * y + z * z + w * w)
        return Quat(x / n, y / n, z / n, w / n)
    }
}
