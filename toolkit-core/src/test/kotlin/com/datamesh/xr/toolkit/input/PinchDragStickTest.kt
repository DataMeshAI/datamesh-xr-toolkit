// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.PI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinchDragStickTest {
    /** A hand whose thumb and index tips are [gap] apart along z around the pinch point [at]. */
    private fun hand(at: Vec3, gap: Float, tracked: Boolean = true) = HandFrame(HandSide.RIGHT, tracked, mapOf(
        HandJoint.THUMB_TIP to Pose3(at + Vec3(0f, 0f, gap / 2)), HandJoint.INDEX_TIP to Pose3(at - Vec3(0f, 0f, gap / 2)),
    ))

    private val origin = Vec3(0f, 1.2f, -0.4f)

    /** Pinches at [origin], then holds the pinch at [origin] + [offset] for [ms]; returns the last state. */
    private fun drag(stick: PinchDragStick, offset: Vec3, ms: Long = 1000, frame: Pose3 = Pose3()): StickState {
        stick.update(hand(origin, 0.01f), 0, frame)
        var s = stick.update(hand(origin, 0.01f), 16, frame)
        var t = 16L
        while (t < ms) { t += 16; s = stick.update(hand(origin + offset, 0.01f), t, frame) }
        return s
    }

    @Test fun pinchSetsTheAnchorAndDragGivesAxes() {
        val stick = PinchDragStick()
        val start = stick.update(hand(origin, 0.01f), 0)
        assertTrue(start.active); assertEquals(origin, start.anchor); assertEquals(Vec3.ZERO, start.axes)
        val s = drag(PinchDragStick(), Vec3(0.034f, 0f, 0f))
        // Settled: (34 - 8) / (60 - 8) = 0.5.
        assertEquals(0.5f, s.axes.x, 1e-3f); assertEquals(0f, s.axes.y, 0f); assertEquals(0.034f, s.offset.x, 1e-4f)
        assertEquals(1f, drag(PinchDragStick(), Vec3(0f, -0.1f, 0f)).axes.y * -1f, 0f)
        assertEquals(0f, drag(PinchDragStick(), Vec3(0.007f, 0f, 0f)).axes.x, 0f)
    }

    @Test fun axesAreInTheGivenFrame() {
        // Turned 90 degrees left: the world's -Z is the frame's +X (its right).
        val frame = Pose3(rotation = Quat.axisAngle(Vec3.UP, (PI / 2).toFloat()))
        val s = drag(PinchDragStick(), Vec3(0f, 0f, -0.06f), frame = frame)
        assertEquals(-1f, s.axes.x * -1f, 1e-3f)
        assertEquals(0f, s.axes.z, 1e-3f)
    }

    @Test fun crossConesSuppressTheMinorAxis() {
        val offset = Vec3(0.05f, 0.012f, 0f)
        assertTrue(drag(PinchDragStick(), offset).axes.y > 0f)
        assertEquals(0f, drag(PinchDragStick(PinchDragStickConfig(crossConeY = 0.3f)), offset).axes.y, 0f)
    }

    @Test fun releaseRecentresAndLongLossReleases() {
        val stick = PinchDragStick()
        drag(stick, Vec3(0.03f, 0f, 0f))
        val open = stick.update(hand(origin, 0.05f), 2000)
        assertFalse(open.active); assertNull(open.anchor); assertEquals(Vec3.ZERO, open.offset)

        val lost = PinchDragStick()
        drag(lost, Vec3(0.03f, 0f, 0f), ms = 992)
        assertTrue(lost.update(hand(origin, 0.01f, tracked = false), 1200).active)
        assertTrue(lost.update(null, 1292).active)
        assertFalse(lost.update(null, 1293).active)
        // Still pinching when it comes back: no new stick until the pinch ends.
        assertFalse(lost.update(hand(origin, 0.01f), 1400).active)
        assertFalse(lost.update(hand(origin, 0.05f), 1500).active)
        assertTrue(lost.update(hand(origin, 0.01f), 1600).active)
    }

    @Test fun releaseWhilePinchingWaitsForANewPinch() {
        val stick = PinchDragStick()
        stick.update(hand(origin, 0.01f), 0)
        stick.release()
        assertFalse(stick.update(hand(origin, 0.01f), 16).active)
        stick.update(hand(origin, 0.05f), 32)
        assertTrue(stick.update(hand(origin, 0.01f), 48).active)
    }

    @Test fun fastOpeningFreezesTheOffsetForAWhile() {
        val stick = PinchDragStick()
        stick.update(hand(origin, 0.005f), 0)
        var t = 0L
        // The fingers open by 3 mm per 16 ms (0.19 m/s) while the pinch point drifts right.
        var gap = 0.005f
        var frozenFrames = 0
        while (gap < 0.03f) {
            t += 16; gap += 0.003f
            val before = stick.update(hand(origin + Vec3(t / 1000f * 0.05f, 0f, 0f), gap), t)
            if (before.offset.x == 0f && stick.openingSpeed > 0.08f) frozenFrames++
        }
        assertTrue("froze $frozenFrames frames", frozenFrames in 4..8)
    }

    @Test fun blendAndShape() {
        assertEquals(0f, PinchDragStick.blend(6f, 0), 0f)
        assertEquals(1f - kotlin.math.exp(-2.0 * PI * 6 * 0.016).toFloat(), PinchDragStick.blend(6f, 16), 1e-6f)
        assertEquals(-0.5f, PinchDragStick.shape(-0.034f, 0.008f, 0.06f), 1e-6f)
        assertEquals(1f, PinchDragStick.shape(0.5f, 0.008f, 0.06f), 0f)
        // travel <= dead: the span is at least 1 cm.
        assertEquals(0.5f, PinchDragStick.shape(0.015f, 0.01f, 0.01f), 1e-6f)
    }
}
