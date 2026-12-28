// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where the fingertip markers go ([fingertips]) for simulated hands on a virtual clock. */
class FingertipsTest {
    private var now = 0L
    private val hands = SimulatedHandSource(headPose = { HeadPose.DEFAULT }, clock = { now })

    private fun step(ms: Long) {
        val end = now + ms
        while (now < end) { now += 33; hands.tick() }
    }

    @Test fun noHandsNoMarkers() {
        step(100)
        val tips = fingertips(hands.frames.value)
        assertEquals(FingertipSlots, tips.size)
        assertTrue(tips.all { it == null })
    }

    @Test fun aPointingHandMarksItsThumbAndIndexTips() {
        val target = HeadPose.DEFAULT.position + Vec3(0.1f, -0.2f, -0.4f)
        hands.pointerAt(HandSide.RIGHT, target)
        step(600)
        val (leftThumb, leftIndex, rightThumb, rightIndex) = fingertips(hands.frames.value)
        assertNull("the left hand is not tracked", leftThumb)
        assertNull(leftIndex)
        assertNotNull(rightThumb)
        assertTrue("the index marker is at the fingertip", rightIndex!!.distanceTo(target) < 0.01f)
        assertTrue("thumb and index are apart while pointing", rightThumb!!.distanceTo(rightIndex) > 0.02f)
    }
}
