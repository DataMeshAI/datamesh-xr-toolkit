// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Test

class PinchRecognizerTest {
    private fun hand(gap: Float, tracked: Boolean = true) = HandFrame(HandSide.RIGHT, tracked, mapOf(
        HandJoint.THUMB_TIP to Pose3(Vec3(0f, 1.4f, -0.3f)), HandJoint.INDEX_TIP to Pose3(Vec3(gap, 1.4f, -0.3f)),
    ))

    @Test fun hysteresis() {
        val r = PinchRecognizer()
        val gaps = listOf(0.05f, 0.025f, 0.019f, 0.025f, 0.034f, 0.036f, 0.025f, 0.015f)
        val expected = listOf(false, false, true, true, true, false, false, true)
        assertEquals(expected, gaps.map { r.update(hand(it)) })
    }

    @Test fun lostHandEndsThePinch() {
        val r = PinchRecognizer()
        r.update(hand(0.01f))
        assertEquals(false, r.update(hand(0.01f, tracked = false)))
        assertEquals(false, r.update(null))
        assertEquals(null, PinchRecognizer.distance(null))
    }

    @Test fun adaptiveReleaseFollowsTheClosestGap() {
        val plain = PinchRecognizer(PinchConfig(), null)
        val adaptive = PinchRecognizer(PinchConfig(), AdaptivePinchRelease())
        // Closed to 5 mm: the release is 5 + 15 = 20 mm, raised to pinchM + 3 = 23 mm.
        val gaps = listOf(0.03f, 0.015f, 0.005f, 0.02f, 0.024f, 0.03f, 0.036f)
        assertEquals(listOf(false, true, true, true, true, true, false), gaps.map { plain.update(hand(it)) })
        assertEquals(listOf(false, true, true, true, false, false, false), gaps.map { adaptive.update(hand(it)) })
    }

    @Test fun adaptiveReleaseNeverExceedsReleaseM() {
        val r = PinchRecognizer(PinchConfig(), AdaptivePinchRelease(openM = 0.05f))
        assertEquals(listOf(true, true, false), listOf(0.019f, 0.035f, 0.0351f).map { r.update(hand(it)) })
        // A minimum above releaseM gives releaseM instead of failing.
        val odd = PinchRecognizer(PinchConfig(), AdaptivePinchRelease(minAboveStartM = 0.05f))
        assertEquals(listOf(true, true, false), listOf(0.01f, 0.035f, 0.036f).map { odd.update(hand(it)) })
    }
}
