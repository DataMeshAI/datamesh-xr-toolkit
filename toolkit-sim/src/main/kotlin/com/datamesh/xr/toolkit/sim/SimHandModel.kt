// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sim

import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandShape
import com.datamesh.xr.toolkit.input.HandShapeModel
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.math.Pose3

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

    /** These curls as the core [HandShape] (the same numbers). */
    internal fun toShape(): HandShape = HandShape(thumb, index, middle, ring, little, pinch)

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
 * rotations). The model itself is [HandShapeModel] in toolkit-core; this object keeps the simulator's API.
 */
public object SimHandModel {
    /** The joints of [side]'s hand with [curls], placed by [palm] (the PALM joint's pose in the target frame). */
    public fun joints(side: HandSide, palm: Pose3, curls: FingerCurls): Map<HandJoint, Pose3> =
        HandShapeModel.joints(side, palm, curls.toShape())

    /** The joints in the PALM frame. */
    public fun local(side: HandSide, curls: FingerCurls): Map<HandJoint, Pose3> = HandShapeModel.local(side, curls.toShape())
}
