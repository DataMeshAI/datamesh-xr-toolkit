// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin

/**
 * Thresholds for [FollowSolver]. The defaults suit a near menu within arm's reach; they are starting points to tune on
 * a device.
 *
 * @property distanceM how far from the eye the content rests when it catches up, metres.
 * @property minDistanceM closer than this (the wearer walked up to it) and it catches up, metres.
 * @property maxDistanceM farther than this (the wearer walked away) and it catches up, metres.
 * @property belowGazeDeg the rest spot sits this far below the gaze (or below the horizon when [yawOnly]), degrees.
 * @property maxYawDeg the content may drift this far left or right of the rest direction before it catches up, degrees.
 * @property maxPitchDeg the content may drift this far up or down from the rest direction before it catches up, degrees.
 * @property halfLifeMs while catching up, the remaining distance halves every this many milliseconds.
 * @property settleM catching up ends once the content is this close to its rest spot, metres.
 * @property yawOnly true: the rest spot ignores the head's pitch (the content stays at a fixed height relative to the
 *   eye and turns only about +Y); false: it follows where the head looks, up and down too.
 */
public data class FollowConfig(
    val distanceM: Float = 0.45f,
    val minDistanceM: Float = 0.3f,
    val maxDistanceM: Float = 0.65f,
    val belowGazeDeg: Float = 15f,
    val maxYawDeg: Float = 30f,
    val maxPitchDeg: Float = 25f,
    val halfLifeMs: Float = 120f,
    val settleM: Float = 0.005f,
    val yawOnly: Boolean = true,
)

/**
 * A lazy head follow, the behaviour of MRTK3's Follow solver as near menus use it: the content stays where it is while
 * it is inside a view cone around the rest direction and inside a distance band from the eye; once it leaves either, it
 * glides to its rest spot ([FollowConfig.distanceM] ahead, [FollowConfig.belowGazeDeg] down) and stays there until it
 * leaves again. It always faces the eye (turned about +Y only).
 *
 * Pure maths on a caller's clock: call [update] once per frame with the head pose (ActivitySpace) and the time.
 *
 * Compose for XR has a follow of its own (`Subspace(follow = FollowTarget...)`, which replaces the deprecated
 * `FollowingSubspace`); in compose 1.0 it is still marked experimental (`ExperimentalFollowingSubspaceApi`). This
 * class stays the toolkit's follow; delegating to Jetpack's is planned once that API is stable. See docs/solvers.md.
 *
 * @property config the thresholds.
 */
public class FollowSolver(public var config: FollowConfig = FollowConfig()) {
    /** The content's pose after the last [update] or [snap], or null before the first. */
    public var pose: Pose3? = null
        private set

    /** Whether the content is gliding to its rest spot. */
    public var catchingUp: Boolean = false
        private set

    // Not a Long?: a boxed time would allocate on every update. Before the first update or snap, pose is null.
    private var lastMs = 0L

    /** The rest spot for [head]: where the content goes when it catches up. */
    public fun target(head: Pose3): Pose3 {
        val eye = head.position
        val f = head.forward
        val heading = atan2(-f.x, -f.z)
        val gazePitch = if (config.yawOnly) 0f else atan2(f.y, hypot(f.x, f.z))
        val pitch = gazePitch - CardPlacement.rad(config.belowGazeDeg)
        val dir = Vec3(-sin(heading) * cos(pitch), sin(pitch), -cos(heading) * cos(pitch))
        return facing(eye + dir * config.distanceM, eye)
    }

    /**
     * Whether content at [position] is out of bounds for [head]: outside the distance band, or outside the view cone
     * around the rest direction.
     */
    public fun outOfBounds(head: Pose3, position: Vec3): Boolean {
        val eye = head.position
        val d = position.distanceTo(eye)
        if (d < config.minDistanceM || d > config.maxDistanceM) return true
        val r = position - eye
        val t = target(head).position - eye
        val yaw = CardPlacement.wrap(CardPlacement.heading(r.x, r.z) - CardPlacement.heading(t.x, t.z))
        val pitch = CardPlacement.pitch(r.x, r.y, r.z) - CardPlacement.pitch(t.x, t.y, t.z)
        return abs(yaw) > config.maxYawDeg || abs(pitch) > config.maxPitchDeg
    }

    /** Puts the content at its rest spot for [head] now, with no glide. */
    public fun snap(head: Pose3, nowMs: Long): Pose3 {
        catchingUp = false
        lastMs = nowMs
        return target(head).also { pose = it }
    }

    /**
     * Holds the content at [at] (for example where a pinned menu was left) without changing the follow state; the next
     * [update] decides from there.
     */
    public fun hold(at: Pose3, nowMs: Long) {
        pose = at
        catchingUp = false
        lastMs = nowMs
    }

    /** Advances to [nowMs] with the head at [head]; returns the content's pose. The first call snaps. */
    public fun update(head: Pose3, nowMs: Long): Pose3 {
        val current = pose ?: return snap(head, nowMs)
        val dt = (nowMs - lastMs).coerceAtLeast(0L)
        lastMs = nowMs
        if (!catchingUp && outOfBounds(head, current.position)) catchingUp = true
        if (!catchingUp) return facing(current.position, head.position).also { pose = it }
        val goal = target(head).position
        val k = if (config.halfLifeMs <= 0f) 1f else 1f - exp(-ln(2f) * dt / config.halfLifeMs)
        val p = current.position + (goal - current.position) * k
        if (p.distanceTo(goal) <= config.settleM) catchingUp = false
        return facing(p, head.position).also { pose = it }
    }

    internal companion object {
        /** A pose at [position] whose face (+Z) turns toward [eye] about +Y. */
        fun facing(position: Vec3, eye: Vec3): Pose3 {
            val away = Vec3(position.x - eye.x, 0f, position.z - eye.z)
            val rot = if (away.length < 1e-4f) Quat.IDENTITY else Quat.lookRotation(away)
            return Pose3(position, rot)
        }
    }
}
