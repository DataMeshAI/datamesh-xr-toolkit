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

    /** Pinches at [origin], then holds the pinch at each of [offsets] for a second; returns the last state of each. */
    private fun path(stick: PinchDragStick, vararg offsets: Vec3, frame: Pose3 = Pose3()): List<StickState> {
        stick.update(hand(origin, 0.01f), 0, frame)
        var t = 0L
        return offsets.map { o -> var s = StickState(false, null, Vec3.ZERO, Vec3.ZERO); repeat(63) { t += 16; s = stick.update(hand(origin + o, 0.01f), t, frame) }; s }
    }

    @Test fun overshootMustBeUndoneByDefault() {
        val stick = PinchDragStick()
        val (out, back) = path(stick, Vec3(0.12f, 0f, 0f), Vec3(0.08f, 0f, 0f))
        assertEquals(1f, out.axes.x, 0f); assertEquals(1f, back.axes.x, 0f); assertEquals(Vec3.ZERO, stick.center)
    }

    @Test fun followHandEasesTheStickAsSoonAsTheHandTurnsBack() {
        val stick = PinchDragStick().apply { followHand = true }
        // Out 12 cm: the centre follows to 6 cm. Back 2.6 cm: (34 - 8) / (60 - 8) = 0.5 is left. At 3 cm the centre is at
        // the hand; past the pinch start it stays there, so 3.4 cm to the left is -0.5.
        val s = path(stick, Vec3(0.12f, 0f, 0f), Vec3(0.094f, 0f, 0f), Vec3(0.03f, 0f, 0f), Vec3(-0.034f, 0f, 0f))
        assertEquals(1f, s[0].axes.x, 1e-3f); assertEquals(0.5f, s[1].axes.x, 1e-3f)
        assertEquals(0f, s[2].axes.x, 0f); assertEquals(-0.5f, s[3].axes.x, 1e-3f)
        assertEquals(origin, s[1].anchor); assertEquals(0.094f, s[1].offset.x, 1e-4f)
        assertEquals(0f, stick.center.x, 1e-6f)
    }

    @Test fun followHandChangesNothingWithinTheTravel() {
        val offsets = arrayOf(Vec3(0.05f, 0.02f, -0.03f), Vec3(0.01f, -0.04f, 0.05f), Vec3(-0.055f, 0f, 0f))
        val config = PinchDragStickConfig(crossConeY = 0.3f, crossConeX = 0.45f)
        val following = PinchDragStick(config).apply { followHand = true }
        assertEquals(path(PinchDragStick(config), *offsets), path(following, *offsets))
        assertEquals(Vec3.ZERO, following.center)
    }

    @Test fun followedCentreIsInActivitySpaceAndEndsWithTheStick() {
        // Turned 90 degrees left: a drag toward the world's -Z is the frame's right.
        val frame = Pose3(rotation = Quat.axisAngle(Vec3.UP, (PI / 2).toFloat()))
        val stick = PinchDragStick().apply { followHand = true }
        assertEquals(1f, path(stick, Vec3(0f, 0f, -0.1f), frame = frame).last().axes.x, 1e-3f)
        assertEquals(-0.04f, stick.center.z, 1e-3f); assertEquals(0f, stick.center.x, 1e-3f)
        stick.release()
        assertEquals(Vec3.ZERO, stick.center)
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
