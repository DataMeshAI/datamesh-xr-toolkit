// Copyright 2026 The DataMesh XR Toolkit Authors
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
}
