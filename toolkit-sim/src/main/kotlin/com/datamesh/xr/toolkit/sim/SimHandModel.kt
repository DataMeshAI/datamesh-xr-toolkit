// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sim

import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3

/**
 * How far each finger is curled: 0 = straight, 1 = a fist (for the thumb, 1 = tucked across the palm).
 *
 * @property thumb the thumb's curl.
 * @property index the index finger's curl.
 * @property middle the middle finger's curl.
 * @property ring the ring finger's curl.
 * @property little the little finger's curl.
 * @property pinch 0..1, how far the thumb has moved from its curl pose to touch the index tip (1 = touching: a pinch).
 */
public data class FingerCurls(
    val thumb: Float = 0f,
    val index: Float = 0f,
    val middle: Float = 0f,
    val ring: Float = 0f,
    val little: Float = 0f,
    val pinch: Float = 0f,
) {
    /** The curls a fraction [t] of the way from these to [o]. */
    public fun lerp(o: FingerCurls, t: Float): FingerCurls = FingerCurls(
        thumb + (o.thumb - thumb) * t, index + (o.index - index) * t, middle + (o.middle - middle) * t,
        ring + (o.ring - ring) * t, little + (o.little - little) * t, pinch + (o.pinch - pinch) * t,
    )

    /** Common hand shapes. */
    public companion object {
        /** An open, flat hand. */
        public val OPEN: FingerCurls = FingerCurls()

        /** Index straight, the rest curled: pointing or poking. */
        public val POINTING: FingerCurls = FingerCurls(thumb = 1f, index = 0f, middle = 1f, ring = 1f, little = 1f)

        /** Aiming a far ray, ready to pinch: thumb open, index slightly bent, the rest curled. */
        public val AIMING: FingerCurls = FingerCurls(thumb = 0f, index = 0.35f, middle = 0.7f, ring = 0.8f, little = 0.85f)

        /** [AIMING] with the thumb tip on the index tip: a pinch. */
        public val PINCHING: FingerCurls = AIMING.copy(pinch = 1f)
    }
}

/**
 * A plausible 26-joint hand for the simulator: an adult hand's proportions, fingers bending at three joints. Joints come
 * out in the PALM joint's frame (palm at the origin, fingers along -Z, back of the hand +Y: the OpenXR axes of
 * [com.datamesh.xr.toolkit.input.HandFrame]); [joints] places them with a PALM pose. The right hand's thumb is on -X;
 * the left hand is its mirror image (positions mirrored, joint rotations rebuilt from the bones so they stay proper
 * rotations).
 */
public object SimHandModel {
    private class Finger(val metacarpal: Vec3, val knuckle: Vec3, val lengths: FloatArray)

    // Right hand, PALM frame, metres. Knuckle = the PROXIMAL joint (MCP); lengths: proximal, intermediate, distal bones.
    private val fingers = listOf(
        Finger(Vec3(-0.012f, 0f, 0.030f), Vec3(-0.023f, 0f, -0.032f), floatArrayOf(0.039f, 0.023f, 0.020f)),
        Finger(Vec3(0f, 0f, 0.032f), Vec3(0f, 0f, -0.035f), floatArrayOf(0.044f, 0.027f, 0.022f)),
        Finger(Vec3(0.012f, 0f, 0.030f), Vec3(0.019f, 0f, -0.032f), floatArrayOf(0.041f, 0.026f, 0.021f)),
        Finger(Vec3(0.022f, 0f, 0.027f), Vec3(0.035f, 0f, -0.026f), floatArrayOf(0.032f, 0.019f, 0.019f)),
    )
    /** Bend of the three finger joints (MCP, PIP, DIP) in a fist, radians. */
    private val fistBend = floatArrayOf(85f, 100f, 70f).map { Math.toRadians(it.toDouble()).toFloat() }

    // Thumb metacarpal, proximal, distal, tip: open (out to the side and ahead) and tucked (across the palm).
    private val thumbOpen = listOf(Vec3(-0.020f, -0.010f, 0.025f), Vec3(-0.040f, -0.015f, 0f), Vec3(-0.055f, -0.017f, -0.028f), Vec3(-0.063f, -0.018f, -0.050f))
    private val thumbTucked = listOf(Vec3(-0.020f, -0.010f, 0.025f), Vec3(-0.028f, -0.025f, -0.005f), Vec3(-0.012f, -0.030f, -0.025f), Vec3(0f, -0.030f, -0.040f))
    private val thumbUp = Vec3(-0.7f, 0.7f, 0f).normalized()

    /** The joints of [side]'s hand with [curls], placed by [palm] (the PALM joint's pose in the target frame). */
    public fun joints(side: HandSide, palm: Pose3, curls: FingerCurls): Map<HandJoint, Pose3> =
        local(side, curls).mapValues { (_, p) -> palm.compose(p) }

    /** The joints in the PALM frame. */
    public fun local(side: HandSide, curls: FingerCurls): Map<HandJoint, Pose3> {
        val m = if (side == HandSide.LEFT) -1f else 1f
        fun mirror(v: Vec3) = Vec3(v.x * m, v.y, v.z)
        val out = LinkedHashMap<HandJoint, Pose3>(32)
        fun put(j: HandJoint, at: Vec3, bone: Vec3, up: Vec3) { out[j] = Pose3(mirror(at), Quat.lookRotation(mirror(bone), mirror(up))) }

        out[HandJoint.PALM] = Pose3()
        out[HandJoint.WRIST] = Pose3(Vec3(0f, 0f, 0.035f))

        var indexTip: Vec3? = null
        val curl = listOf(curls.index, curls.middle, curls.ring, curls.little)
        val names = listOf(
            listOf(HandJoint.INDEX_METACARPAL, HandJoint.INDEX_PROXIMAL, HandJoint.INDEX_INTERMEDIATE, HandJoint.INDEX_DISTAL, HandJoint.INDEX_TIP),
            listOf(HandJoint.MIDDLE_METACARPAL, HandJoint.MIDDLE_PROXIMAL, HandJoint.MIDDLE_INTERMEDIATE, HandJoint.MIDDLE_DISTAL, HandJoint.MIDDLE_TIP),
            listOf(HandJoint.RING_METACARPAL, HandJoint.RING_PROXIMAL, HandJoint.RING_INTERMEDIATE, HandJoint.RING_DISTAL, HandJoint.RING_TIP),
            listOf(HandJoint.LITTLE_METACARPAL, HandJoint.LITTLE_PROXIMAL, HandJoint.LITTLE_INTERMEDIATE, HandJoint.LITTLE_DISTAL, HandJoint.LITTLE_TIP),
        )
        fingers.forEachIndexed { f, finger ->
            val dir = (finger.knuckle - finger.metacarpal).normalized()
            val bendAxis = (Vec3.UP cross dir).normalized() // turning about it moves the fingertip toward the palm (-Y)
            val c = curl[f].coerceIn(0f, 1f)
            put(names[f][0], finger.metacarpal, dir, Vec3.UP)
            var at = finger.knuckle
            var angle = 0f
            for (k in 0 until 3) {
                angle += fistBend[k] * c
                val turn = Quat.axisAngle(bendAxis, angle)
                val bone = turn.rotate(dir)
                put(names[f][k + 1], at, bone, turn.rotate(Vec3.UP))
                at += bone * finger.lengths[k]
                if (k == 2) { put(names[f][4], at, bone, turn.rotate(Vec3.UP)); if (f == 0) indexTip = at }
            }
        }
        val t = curls.thumb.coerceIn(0f, 1f)
        var thumb = thumbOpen.indices.map { i -> thumbOpen[i] + (thumbTucked[i] - thumbOpen[i]) * t }
        val pinch = curls.pinch.coerceIn(0f, 1f)
        if (pinch > 0f) {
            // Pinch: the thumb's chain bends from its base to the index tip, bowing out to the thumb side.
            val tip = indexTip!!; val base = thumb[0]
            val bow = Vec3(-0.015f, -0.01f, 0f)
            val shape = listOf(base, base + (tip - base) * 0.4f + bow, base + (tip - base) * 0.75f + bow * 0.6f, tip)
            thumb = thumb.indices.map { i -> thumb[i] + (shape[i] - thumb[i]) * pinch }
        }
        val thumbJoints = listOf(HandJoint.THUMB_METACARPAL, HandJoint.THUMB_PROXIMAL, HandJoint.THUMB_DISTAL, HandJoint.THUMB_TIP)
        thumbJoints.forEachIndexed { i, j ->
            val bone = if (i < 3) thumb[i + 1] - thumb[i] else thumb[3] - thumb[2]
            put(j, thumb[i], bone, thumbUp)
        }
        return out
    }
}
