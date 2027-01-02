// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Tuning for [FourFingerPalmUpRecognizer]. Lenient on purpose; the straightness values come from an XREAL Aura's hand
 * tracking (ARCore at about 34 frames a second), where a finger held out straight reads 0.97 to 1.00 and a curled one
 * 0.45 to 0.72. Starting values: tune them on your device.
 *
 * A finger's straightness is the distance from its knuckle (PROXIMAL) to its tip over the length of its three bones.
 *
 * @property extendedMin how straight each of the four fingers must be to start, 0 to 1.
 * @property extendedKeep how straight they must stay while active, 0 to 1 (lower: the hysteresis).
 * @property togetherM the widest gap between neighbouring fingertips to start, metres (fingers roughly together).
 * @property togetherKeepM the same while active, metres.
 * @property palmUpMaxDeg how far the palm's normal may tilt from straight up to start, degrees.
 * @property palmUpKeepDeg the same while active, degrees.
 * @property maxUpDeg the highest the fingers may point above level, degrees.
 * @property maxDownDeg the lowest they may point below level, degrees.
 * @property maxFromHeadingDeg how far from the way the head faces (level) the fingers may point, degrees: forward, away
 *   from the body.
 * @property minAheadM how far ahead of the eye (along the head's level heading) the palm must be, metres: out in front,
 *   not held near the body.
 * @property pinchM the thumb-to-index tip distance under which the hand is pinching and the gesture never starts,
 *   metres.
 * @property startMs how long the pose must hold before it starts, milliseconds.
 * @property releaseMs how long the pose may be lost before it ends, milliseconds.
 */
public data class FourFingerPalmUpConfig(
    val extendedMin: Float = 0.85f,
    val extendedKeep: Float = 0.75f,
    val togetherM: Float = 0.05f,
    val togetherKeepM: Float = 0.065f,
    val palmUpMaxDeg: Float = 45f,
    val palmUpKeepDeg: Float = 60f,
    val maxUpDeg: Float = 35f,
    val maxDownDeg: Float = 40f,
    val maxFromHeadingDeg: Float = 60f,
    val minAheadM: Float = 0.2f,
    val pinchM: Float = 0.03f,
    val startMs: Long = 200L,
    val releaseMs: Long = 300L,
) {
    init {
        require(extendedKeep <= extendedMin && togetherKeepM >= togetherM && palmUpKeepDeg >= palmUpMaxDeg) {
            "the keep thresholds must be looser than the start ones"
        }
        require(startMs >= 0 && releaseMs >= 0) { "times must not be negative" }
    }
}

/**
 * Four fingers forward, palm up: index to little roughly extended and together, the palm facing up, the fingers pointing
 * forward away from the body with the hand out in front, either hand; the thumb is not checked. Opt-in; meant as a
 * hands-free "hold to talk" (wire [update]'s rising and falling edges to `PushToTalk.press` and `release`).
 *
 * **Against the palm-up menu.** The hand menu's trigger ([PalmUpRecognizer]) is a palm turned toward the face, near the
 * body; the system's home gesture on Android XR is that, then a pinch. This pose differs by direction: the palm faces
 * up rather than at the face, the fingers point forward, level to [FourFingerPalmUpConfig.maxDownDeg] below or
 * [FourFingerPalmUpConfig.maxUpDeg] above, and the palm is at least [FourFingerPalmUpConfig.minAheadM] ahead of the eye.
 * It never starts while the hand pinches. A palm-up menu can still show for the same hand in some positions
 * (docs/commands.md, "Four fingers forward, palm up"): an app with a hand menu decides which wins.
 *
 * It starts after the pose has held for [FourFingerPalmUpConfig.startMs] on one hand and ends when it has been lost for
 * [FourFingerPalmUpConfig.releaseMs], with looser thresholds while active. [update]'s `blocked` (a press or hold on the
 * UI, the app's menu shown) keeps it from starting and ends it at once. Pure logic, time from [HandsFrame.timeMs];
 * [update] allocates nothing. One instance for both hands; use it on one thread.
 *
 * @param config the thresholds.
 */
public class FourFingerPalmUpRecognizer @JvmOverloads constructor(public val config: FourFingerPalmUpConfig = FourFingerPalmUpConfig()) {
    private val sinceMs = longArrayOf(NONE, NONE)
    private var lostSinceMs = NONE

    /** Whether the gesture is on after the latest [update]. */
    public var active: Boolean = false
        private set

    /** The hand making the gesture while [active], else null. */
    public var side: HandSide? = null
        private set

    /** Feeds [frame]; [blocked] when the gesture must not count now. Returns [active] after it. */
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
        val head = frame.head ?: return false
        val ext = if (keep) config.extendedKeep else config.extendedMin
        if (straightness(hand, HandJoint.INDEX_PROXIMAL, HandJoint.INDEX_INTERMEDIATE, HandJoint.INDEX_DISTAL, HandJoint.INDEX_TIP) < ext) return false
        if (straightness(hand, HandJoint.MIDDLE_PROXIMAL, HandJoint.MIDDLE_INTERMEDIATE, HandJoint.MIDDLE_DISTAL, HandJoint.MIDDLE_TIP) < ext) return false
        if (straightness(hand, HandJoint.RING_PROXIMAL, HandJoint.RING_INTERMEDIATE, HandJoint.RING_DISTAL, HandJoint.RING_TIP) < ext) return false
        if (straightness(hand, HandJoint.LITTLE_PROXIMAL, HandJoint.LITTLE_INTERMEDIATE, HandJoint.LITTLE_DISTAL, HandJoint.LITTLE_TIP) < ext) return false
        val it = hand[HandJoint.INDEX_TIP]?.position ?: return false
        val mt = hand[HandJoint.MIDDLE_TIP]?.position ?: return false
        val rt = hand[HandJoint.RING_TIP]?.position ?: return false
        val lt = hand[HandJoint.LITTLE_TIP]?.position ?: return false
        val together = if (keep) config.togetherKeepM else config.togetherM
        if (it.distanceTo(mt) > together || mt.distanceTo(rt) > together || rt.distanceTo(lt) > together) return false
        val thumb = hand[HandJoint.THUMB_TIP]?.position
        if (!keep && thumb != null && thumb.distanceTo(it) < config.pinchM) return false
        // The palm faces up: the palm's normal (-Y of the PALM joint) within the limit of straight up. -Y turned by q:
        // its y is -(1 - 2(x² + z²)).
        val palm = hand[HandJoint.PALM] ?: return false
        val q = palm.rotation
        val normalY = -(1f - 2f * (q.x * q.x + q.z * q.z))
        val palmLimit = if (keep) config.palmUpKeepDeg else config.palmUpMaxDeg
        if (normalY < cos(Math.toRadians(palmLimit.toDouble())).toFloat()) return false
        // Where the fingers point: the mean knuckle-to-tip of the four, as scalars (no allocation).
        val ip = hand[HandJoint.INDEX_PROXIMAL]?.position ?: return false
        val mp = hand[HandJoint.MIDDLE_PROXIMAL]?.position ?: return false
        val rp = hand[HandJoint.RING_PROXIMAL]?.position ?: return false
        val lp = hand[HandJoint.LITTLE_PROXIMAL]?.position ?: return false
        var dx = (it.x - ip.x) + (mt.x - mp.x) + (rt.x - rp.x) + (lt.x - lp.x)
        var dy = (it.y - ip.y) + (mt.y - mp.y) + (rt.y - rp.y) + (lt.y - lp.y)
        var dz = (it.z - ip.z) + (mt.z - mp.z) + (rt.z - rp.z) + (lt.z - lp.z)
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 1e-5f) return false
        dx /= len; dy /= len; dz /= len
        val pitch = Math.toDegrees(asin(dy.coerceIn(-1f, 1f).toDouble())).toFloat()
        if (pitch > config.maxUpDeg || pitch < -config.maxDownDeg) return false
        // Forward: the fingers' level direction within the limit of the head's level forward, and the palm out ahead.
        val h = head.rotation
        val fx = -(2f * (h.x * h.z + h.w * h.y))
        val fz = -(1f - 2f * (h.x * h.x + h.y * h.y))
        val fl = sqrt(fx * fx + fz * fz)
        val hl = sqrt(dx * dx + dz * dz)
        if (fl < 1e-5f || hl < 1e-5f) return false
        if ((dx * fx + dz * fz) / (fl * hl) < cos(Math.toRadians(config.maxFromHeadingDeg.toDouble())).toFloat()) return false
        val ahead = ((palm.position.x - head.position.x) * fx + (palm.position.z - head.position.z) * fz) / fl
        return ahead >= config.minAheadM
    }

    private companion object {
        const val NONE = Long.MIN_VALUE

        /** Knuckle-to-tip distance over the three bones' length: 1 straight; 0 when a joint is missing. */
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
