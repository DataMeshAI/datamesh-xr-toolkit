// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.acos

/**
 * Tuning for [PalmUpRecognizer]. The defaults (palm toward the user, fingers open, about 0.3 s to show, about 0.5 s of
 * grace before hiding) are starting points; tune them on your device.
 *
 * @property facingAngleDeg the palm faces the user when its normal is within this angle of the direction to the eye.
 * @property hideAngleDeg once shown, the palm counts as facing up to this wider angle (hysteresis: no flicker at the edge).
 * @property openDistanceM fingers are open when the index, middle and ring tips are on average this far from the palm.
 * @property dwellMs the pose must hold this long before the recognizer reports it.
 * @property graceMs once shown, the pose may fail this long before the recognizer hides it.
 */
public data class PalmUpConfig(
    val facingAngleDeg: Float = 45f,
    val hideAngleDeg: Float = 60f,
    val openDistanceM: Float = 0.07f,
    val dwellMs: Long = 300L,
    val graceMs: Long = 500L,
)

/**
 * The palm-up result.
 *
 * @property shown whether a palm is up.
 * @property side the hand whose palm is up.
 * @property palm that hand's PALM pose (the last good one while in grace).
 */
public data class PalmUpState(val shown: Boolean = false, val side: HandSide? = null, val palm: Pose3? = null) {
    /** Constants. */
    public companion object {
        /** No palm up. */
        public val HIDDEN: PalmUpState = PalmUpState()
    }
}

/**
 * "Palm up", the hand-menu gesture: a hand held open with the palm toward the user's eye for [PalmUpConfig.dwellMs].
 * It stays shown until the pose fails for [PalmUpConfig.graceMs]. While one hand shows, the other cannot take over.
 * Feed it every frame (the clock is [HandsFrame.timeMs]); with no head pose nothing qualifies.
 *
 * Adapted from MRTK3's `HandConstraintPalmUp` (palm-normal-to-camera angle and a flat, open hand requirement), with a
 * dwell and a grace period added.
 *
 * @param config the thresholds.
 */
public class PalmUpRecognizer(private val config: PalmUpConfig = PalmUpConfig()) {
    private var shownSide: HandSide? = null
    private var lastPalm: Pose3? = null
    private var lastGoodMs = 0L
    private var candidate: HandSide? = null
    private var candidateSinceMs = 0L

    /**
     * The hands that may show the palm-up result. Both by default. Limiting it to one hand (for example the
     * non-dominant one) lowers the chance of clashing with a system palm gesture made with the other hand. A side
     * removed while shown hides at the next [update]. See docs/commands.md, "System gestures".
     */
    public var sides: Set<HandSide> = HandSide.entries.toSet()

    /**
     * When above 0: a hand whose thumb and index tips are closer than this (metres) does not count as palm up, and a
     * shown palm hides at once when its hand pinches. Android XR uses palm toward the user plus a pinch as a system
     * gesture (launcher, home); this keeps the hand menu out of its way. 0 (the default) turns the check off. A value
     * near [PinchConfig.releaseM] (0.035) is a starting point.
     */
    public var pinchSuppressM: Float = 0f

    /** The current result, without feeding a new frame. */
    public val state: PalmUpState get() = shownSide?.let { PalmUpState(true, it, lastPalm) } ?: PalmUpState.HIDDEN

    /** Feeds [frame] and returns the result after it. */
    public fun update(frame: HandsFrame): PalmUpState {
        val t = frame.timeMs
        val head = frame.head
        shownSide?.let { side ->
            if (side !in sides || pinching(frame.hand(side))) { shownSide = null; lastPalm = null; candidate = null; return state }
            val palm = palmIfUp(frame.hand(side), head, config.hideAngleDeg)
            if (palm != null) {
                lastPalm = palm; lastGoodMs = t
                return state
            }
            frame.hand(side)?.takeIf { it.tracked }?.get(HandJoint.PALM)?.let { lastPalm = it }
            if (t - lastGoodMs < config.graceMs) return state
            shownSide = null; lastPalm = null; candidate = null
        }
        // Not shown: dwell on one qualifying hand, preferring the one already dwelling.
        val previous = candidate
        var next: HandSide? = previous?.takeIf { qualifies(it, frame, head) }
        if (next == null) {
            val all = HandSide.entries
            for (i in all.indices) if (all[i] != previous && qualifies(all[i], frame, head)) { next = all[i]; break }
        }
        if (next != candidate) { candidate = next; candidateSinceMs = t }
        if (next != null && t - candidateSinceMs >= config.dwellMs) {
            shownSide = next; lastGoodMs = t; lastPalm = frame.hand(next)?.get(HandJoint.PALM)
        }
        return state
    }

    /** Forgets everything (hidden, no dwell in progress). */
    public fun reset() { shownSide = null; lastPalm = null; candidate = null }

    private fun qualifies(side: HandSide, frame: HandsFrame, head: Pose3?): Boolean =
        side in sides && palmIfUp(frame.hand(side), head, config.facingAngleDeg) != null

    private fun palmIfUp(hand: HandFrame?, head: Pose3?, maxAngleDeg: Float): Pose3? {
        if (hand == null || !hand.tracked || head == null) return null
        val palm = hand[HandJoint.PALM] ?: return null
        if (!fingersOpen(hand, palm.position) || pinching(hand)) return null
        return palm.takeIf { palmFacingAngleDeg(palm, HeadPose.eye(head)) < maxAngleDeg }
    }

    private fun pinching(hand: HandFrame?): Boolean {
        if (pinchSuppressM <= 0f || hand == null || !hand.tracked) return false
        val thumb = hand[HandJoint.THUMB_TIP] ?: return false
        val index = hand[HandJoint.INDEX_TIP] ?: return false
        return thumb.position.distanceTo(index.position) < pinchSuppressM
    }

    private fun fingersOpen(hand: HandFrame, palm: Vec3): Boolean {
        val index = hand[HandJoint.INDEX_TIP] ?: return false
        val middle = hand[HandJoint.MIDDLE_TIP] ?: return false
        val ring = hand[HandJoint.RING_TIP] ?: return false
        // The mean tip distance, summed in the same order as before.
        val sum = 0.0 + index.position.distanceTo(palm).toDouble() + middle.position.distanceTo(palm).toDouble() +
            ring.position.distanceTo(palm).toDouble()
        return sum / 3 > config.openDistanceM
    }

    /** Palm geometry helpers. */
    public companion object {
        /** The palm normal: -Y of the PALM joint (OpenXR joint axes, see [HandFrame]). */
        public fun palmNormal(palm: Pose3): Vec3 = -palm.up

        /** Degrees between the palm normal and the direction from the palm to [eye]: 0 = palm squarely toward the eye. */
        public fun palmFacingAngleDeg(palm: Pose3, eye: Vec3): Float {
            val toEye = (eye - palm.position).normalized()
            val cos = (palmNormal(palm) dot toEye).coerceIn(-1f, 1f)
            return Math.toDegrees(acos(cos).toDouble()).toFloat()
        }
    }
}
