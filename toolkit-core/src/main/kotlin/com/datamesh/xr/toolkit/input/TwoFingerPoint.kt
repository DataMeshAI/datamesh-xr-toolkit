// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import kotlin.math.asin
import kotlin.math.sqrt

/**
 * Tuning for [TwoFingerPointRecognizer]. Starting values, not measured on a device: tune them on yours.
 *
 * A finger's straightness is the distance from its knuckle (PROXIMAL) to its tip over the length of its three bones:
 * 1 for a straight finger, about 0.5 curled into a fist.
 *
 * @property extendedMin how straight the index and middle fingers must be to start, 0 to 1.
 * @property extendedKeep how straight they must stay while active, 0 to 1 (lower: the hysteresis).
 * @property curledMax how curled (at most this straight) the ring and little fingers must be to start, 0 to 1.
 * @property curledKeep how curled they must stay while active, 0 to 1 (higher: the hysteresis).
 * @property maxUpDeg the highest the two fingers may point above level, degrees: above it (a raised V) never counts.
 * @property maxDownDeg the lowest they may point below level, degrees (toward the equipment or the work area).
 * @property maxFromHeadingDeg how far from the way the head faces (level) they may point, degrees: not back at the wearer.
 * @property pinchM the thumb-to-index or thumb-to-middle tip distance under which the hand is pinching and never counts,
 *   metres.
 * @property startMs how long the pose must hold before it starts, milliseconds.
 * @property releaseMs how long the pose may be lost before it ends, milliseconds (a flicker of tracking does not end it).
 */
public data class TwoFingerPointConfig(
    val extendedMin: Float = 0.9f,
    val extendedKeep: Float = 0.82f,
    val curledMax: Float = 0.75f,
    val curledKeep: Float = 0.82f,
    val maxUpDeg: Float = 20f,
    val maxDownDeg: Float = 60f,
    val maxFromHeadingDeg: Float = 75f,
    val pinchM: Float = 0.03f,
    val startMs: Long = 200L,
    val releaseMs: Long = 150L,
) {
    init {
        require(extendedKeep <= extendedMin && curledKeep >= curledMax) { "the keep thresholds must be looser than the start ones" }
        require(startMs >= 0 && releaseMs >= 0) { "times must not be negative" }
    }
}

/**
 * Two fingers pointing: index and middle extended, ring and little curled, the thumb not checked (tucked or relaxed),
 * either hand, pointing from level down toward the equipment or the work area. Opt-in; meant as a hands-free "hold to
 * talk" (wire [update]'s rising and falling edges to `PushToTalk.press` and `release`). Meant to point at equipment or
 * the work area, never at people; it never counts when the fingers point more than [TwoFingerPointConfig.maxUpDeg]
 * above level, so it cannot read as a raised V sign, nor when they point back at the wearer.
 *
 * It starts after the pose has held for [TwoFingerPointConfig.startMs] on one hand and ends when it has been lost for
 * [TwoFingerPointConfig.releaseMs], with looser thresholds while active. It never starts while the hand pinches
 * (thumb tip near the index or middle tip), while [update] is told it is blocked (the palm-up menu shown, a press or
 * hold on the UI), or without the head pose; a block while active ends it at once. Pure logic, time from
 * [HandsFrame.timeMs]; [update] allocates nothing. One instance for both hands; use it on one thread.
 *
 * @param config the thresholds.
 */
public class TwoFingerPointRecognizer @JvmOverloads constructor(public val config: TwoFingerPointConfig = TwoFingerPointConfig()) {
    private val sinceMs = longArrayOf(NONE, NONE)
    private var lostSinceMs = NONE

    /** Whether the gesture is on after the latest [update]. */
    public var active: Boolean = false
        private set

    /** The hand making the gesture while [active], else null. */
    public var side: HandSide? = null
        private set

    /**
     * Feeds [frame]; [blocked] when the gesture must not count now (the palm-up menu shown, a press or hold on the UI).
     * Returns [active] after it.
     */
    @JvmOverloads
    public fun update(frame: HandsFrame, blocked: Boolean = false): Boolean {
        val t = frame.timeMs
        if (blocked || frame.head == null) { clear(); return false }
        val on = side
        if (on != null) {
            if (posed(frame, on, keep = true)) {
                lostSinceMs = NONE
            } else {
                if (lostSinceMs == NONE) lostSinceMs = t
                if (t - lostSinceMs >= config.releaseMs) clear()
            }
            return active
        }
        for (i in 0 until 2) {
            val s = if (i == 0) HandSide.LEFT else HandSide.RIGHT
            if (posed(frame, s, keep = false)) {
                if (sinceMs[i] == NONE) sinceMs[i] = t
                if (t - sinceMs[i] >= config.startMs) {
                    active = true; side = s; lostSinceMs = NONE; sinceMs[0] = NONE; sinceMs[1] = NONE
                    return true
                }
            } else {
                sinceMs[i] = NONE
            }
        }
        return false
    }

    /** Ends the gesture, if on, and forgets any hand on its way to starting. */
    public fun reset() { clear() }

    private fun clear() {
        active = false; side = null; lostSinceMs = NONE; sinceMs[0] = NONE; sinceMs[1] = NONE
    }

    private fun posed(frame: HandsFrame, s: HandSide, keep: Boolean): Boolean {
        val hand = frame.hand(s) ?: return false
        if (!hand.tracked) return false
        val ext = if (keep) config.extendedKeep else config.extendedMin
        val curl = if (keep) config.curledKeep else config.curledMax
        if (straightness(hand, HandJoint.INDEX_PROXIMAL, HandJoint.INDEX_INTERMEDIATE, HandJoint.INDEX_DISTAL, HandJoint.INDEX_TIP) < ext) return false
        if (straightness(hand, HandJoint.MIDDLE_PROXIMAL, HandJoint.MIDDLE_INTERMEDIATE, HandJoint.MIDDLE_DISTAL, HandJoint.MIDDLE_TIP) < ext) return false
        if (straightness(hand, HandJoint.RING_PROXIMAL, HandJoint.RING_INTERMEDIATE, HandJoint.RING_DISTAL, HandJoint.RING_TIP) > curl) return false
        if (straightness(hand, HandJoint.LITTLE_PROXIMAL, HandJoint.LITTLE_INTERMEDIATE, HandJoint.LITTLE_DISTAL, HandJoint.LITTLE_TIP) > curl) return false
        val thumb = hand[HandJoint.THUMB_TIP] ?: return false
        val indexTip = hand[HandJoint.INDEX_TIP] ?: return false
        val middleTip = hand[HandJoint.MIDDLE_TIP] ?: return false
        if (thumb.position.distanceTo(indexTip.position) < config.pinchM || thumb.position.distanceTo(middleTip.position) < config.pinchM) return false
        // Where the two fingers point: the mean of knuckle-to-tip of both, as scalars (no allocation).
        val ip = hand[HandJoint.INDEX_PROXIMAL] ?: return false
        val mp = hand[HandJoint.MIDDLE_PROXIMAL] ?: return false
        var dx = (indexTip.position.x - ip.position.x) + (middleTip.position.x - mp.position.x)
        var dy = (indexTip.position.y - ip.position.y) + (middleTip.position.y - mp.position.y)
        var dz = (indexTip.position.z - ip.position.z) + (middleTip.position.z - mp.position.z)
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 1e-5f) return false
        dx /= len; dy /= len; dz /= len
        val pitch = Math.toDegrees(asin(dy.coerceIn(-1f, 1f).toDouble())).toFloat()
        if (pitch > config.maxUpDeg || pitch < -config.maxDownDeg) return false
        // Not back at the wearer: the level direction within maxFromHeadingDeg of the head's level forward.
        val head = frame.head ?: return false
        val q = head.rotation
        // The head's forward, -Z turned by its rotation, written out: (0, 0, -1) rotated by q.
        val fx = -(2f * (q.x * q.z + q.w * q.y))
        val fz = -(1f - 2f * (q.x * q.x + q.y * q.y))
        val fl = sqrt(fx * fx + fz * fz)
        val hl = sqrt(dx * dx + dz * dz)
        if (fl < 1e-5f || hl < 1e-5f) return true   // pointing straight down, or the head looking straight up or down
        val cos = (dx * fx + dz * fz) / (fl * hl)
        return cos >= kotlin.math.cos(Math.toRadians(config.maxFromHeadingDeg.toDouble())).toFloat()
    }

    private companion object {
        const val NONE = Long.MIN_VALUE

        /** Knuckle-to-tip distance over the three bones' length: 1 straight, about 0.5 in a fist; 0 when a joint is missing. */
        fun straightness(hand: HandFrame, a: HandJoint, b: HandJoint, c: HandJoint, d: HandJoint): Float {
            val pa = hand[a]?.position ?: return 0f
            val pb = hand[b]?.position ?: return 0f
            val pc = hand[c]?.position ?: return 0f
            val pd = hand[d]?.position ?: return 0f
            val bones = pa.distanceTo(pb) + pb.distanceTo(pc) + pc.distanceTo(pd)
            return if (bones < 1e-5f) 0f else pa.distanceTo(pd) / bones
        }
    }
}
