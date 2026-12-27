// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PalmUpRecognizerTest {
    private val head = Pose3(Vec3(0f, 1.6f, 0f), Quat.IDENTITY)
    private val eye = head.position

    /**
     * A hand at [pos] whose palm normal is the direction to the eye tilted by [tiltDeg] (about a horizontal axis), fingers
     * [open] (tips 12 cm out) or curled (4 cm).
     */
    private fun hand(side: HandSide, pos: Vec3, tiltDeg: Float = 0f, open: Boolean = true, tracked: Boolean = true): HandFrame {
        val toEye = (eye - pos).normalized()
        val normal = Quat.axisAngle((toEye cross Vec3.UP).normalized(), Math.toRadians(tiltDeg.toDouble()).toFloat()).rotate(toEye)
        val fingers = (Vec3.UP - normal * (Vec3.UP dot normal)).normalized()
        val palm = Pose3(pos, Quat.lookRotation(fingers, -normal))
        val reach = if (open) 0.12f else 0.04f
        val tip = Pose3(pos + fingers * reach, palm.rotation)
        return HandFrame(side, tracked, mapOf(
            HandJoint.PALM to palm, HandJoint.INDEX_TIP to tip, HandJoint.MIDDLE_TIP to tip, HandJoint.RING_TIP to tip,
        ))
    }

    private val leftPos = Vec3(-0.1f, 1.45f, -0.35f)
    private val rightPos = Vec3(0.1f, 1.45f, -0.35f)
    private fun frame(t: Long, left: HandFrame? = null, right: HandFrame? = null, head: Pose3? = this.head) = HandsFrame(left, right, head, t)

    @Test fun palmNormalIsMinusYOfPalm() {
        val h = hand(HandSide.LEFT, leftPos)
        assertEquals(0f, PalmUpRecognizer.palmFacingAngleDeg(h[HandJoint.PALM]!!, eye), 0.5f)
        val away = hand(HandSide.LEFT, leftPos, tiltDeg = 180f)
        assertEquals(180f, PalmUpRecognizer.palmFacingAngleDeg(away[HandJoint.PALM]!!, eye), 0.5f)
    }

    @Test fun showsAfterDwell() {
        val r = PalmUpRecognizer()
        assertFalse(r.update(frame(0, left = hand(HandSide.LEFT, leftPos))).shown)
        assertFalse(r.update(frame(299, left = hand(HandSide.LEFT, leftPos))).shown)
        val s = r.update(frame(300, left = hand(HandSide.LEFT, leftPos)))
        assertTrue(s.shown); assertEquals(HandSide.LEFT, s.side); assertEquals(leftPos, s.palm!!.position)
    }

    @Test fun interruptedDwellStartsAgain() {
        val r = PalmUpRecognizer()
        r.update(frame(0, left = hand(HandSide.LEFT, leftPos)))
        r.update(frame(200, left = hand(HandSide.LEFT, leftPos, tiltDeg = 90f)))
        assertFalse(r.update(frame(400, left = hand(HandSide.LEFT, leftPos))).shown)
        assertTrue(r.update(frame(700, left = hand(HandSide.LEFT, leftPos))).shown)
    }

    @Test fun notFacingOrClosedOrNoHeadNeverShows() {
        for (h in listOf(hand(HandSide.RIGHT, rightPos, tiltDeg = 50f), hand(HandSide.RIGHT, rightPos, tiltDeg = 180f),
            hand(HandSide.RIGHT, rightPos, open = false), hand(HandSide.RIGHT, rightPos, tracked = false))) {
            val r = PalmUpRecognizer()
            for (t in 0L..2000L step 100) assertFalse(r.update(frame(t, right = h)).shown)
        }
        val r = PalmUpRecognizer()
        for (t in 0L..2000L step 100) assertFalse(r.update(frame(t, right = hand(HandSide.RIGHT, rightPos), head = null)).shown)
    }

    @Test fun facingWithinFortyFiveDegrees() {
        val r = PalmUpRecognizer()
        r.update(frame(0, right = hand(HandSide.RIGHT, rightPos, tiltDeg = 40f)))
        assertTrue(r.update(frame(300, right = hand(HandSide.RIGHT, rightPos, tiltDeg = 40f))).shown)
    }

    @Test fun graceKeepsItShownThenHides() {
        val r = PalmUpRecognizer()
        r.update(frame(0, left = hand(HandSide.LEFT, leftPos)))
        assertTrue(r.update(frame(300, left = hand(HandSide.LEFT, leftPos))).shown)
        // Turned away, then lost: still shown within 0.5 s of the last good frame.
        assertTrue(r.update(frame(400, left = hand(HandSide.LEFT, leftPos, tiltDeg = 180f))).shown)
        assertTrue(r.update(frame(799, left = hand(HandSide.LEFT, leftPos, tracked = false))).shown)
        val s = r.update(frame(800, left = hand(HandSide.LEFT, leftPos, tracked = false)))
        assertFalse(s.shown); assertNull(s.side); assertNull(s.palm)
    }

    @Test fun graceIsResetByAGoodFrame() {
        val r = PalmUpRecognizer()
        r.update(frame(0, left = hand(HandSide.LEFT, leftPos)))
        r.update(frame(300, left = hand(HandSide.LEFT, leftPos)))
        r.update(frame(600, left = hand(HandSide.LEFT, leftPos, open = false)))
        r.update(frame(700, left = hand(HandSide.LEFT, leftPos)))
        assertTrue(r.update(frame(1100, left = hand(HandSide.LEFT, leftPos, open = false))).shown)
        assertFalse(r.update(frame(1200, left = hand(HandSide.LEFT, leftPos, open = false))).shown)
    }

    @Test fun hysteresisOnTheAngle() {
        val r = PalmUpRecognizer()
        r.update(frame(0, left = hand(HandSide.LEFT, leftPos)))
        r.update(frame(300, left = hand(HandSide.LEFT, leftPos)))
        // 55° would not show it, but keeps it shown (hide angle 60°) well past the grace period.
        for (t in 400L..2000L step 100) assertTrue(r.update(frame(t, left = hand(HandSide.LEFT, leftPos, tiltDeg = 55f))).shown)
        r.update(frame(2100, left = hand(HandSide.LEFT, leftPos, tiltDeg = 65f)))
        assertFalse(r.update(frame(2600, left = hand(HandSide.LEFT, leftPos, tiltDeg = 65f))).shown)
        // And 55° from hidden does not show it again.
        for (t in 2700L..4000L step 100) assertFalse(r.update(frame(t, left = hand(HandSide.LEFT, leftPos, tiltDeg = 55f))).shown)
    }

    @Test fun keepsTheCurrentSideWhenBothQualify() {
        val r = PalmUpRecognizer()
        r.update(frame(0, left = hand(HandSide.LEFT, leftPos)))
        r.update(frame(150, left = hand(HandSide.LEFT, leftPos), right = hand(HandSide.RIGHT, rightPos)))
        val s = r.update(frame(300, left = hand(HandSide.LEFT, leftPos), right = hand(HandSide.RIGHT, rightPos)))
        assertEquals(HandSide.LEFT, s.side)
        for (t in 400L..1500L step 100)
            assertEquals(HandSide.LEFT, r.update(frame(t, left = hand(HandSide.LEFT, leftPos), right = hand(HandSide.RIGHT, rightPos))).side)
        // The left hand drops: after the grace period and a fresh dwell the right hand takes over.
        r.update(frame(1600, right = hand(HandSide.RIGHT, rightPos)))
        assertEquals(HandSide.LEFT, r.update(frame(1999, right = hand(HandSide.RIGHT, rightPos))).side)
        assertFalse(r.update(frame(2000, right = hand(HandSide.RIGHT, rightPos))).shown)
        assertEquals(HandSide.RIGHT, r.update(frame(2300, right = hand(HandSide.RIGHT, rightPos))).side)
    }

    /** [h] with a thumb tip [gapM] from its index tip (a pinch when small). */
    private fun withThumb(h: HandFrame, gapM: Float): HandFrame {
        val index = h[HandJoint.INDEX_TIP]!!
        return HandFrame(h.side, h.tracked, h.joints + (HandJoint.THUMB_TIP to Pose3(index.position + Vec3(gapM, 0f, 0f), index.rotation)))
    }

    @Test fun limitedToOneHand() {
        val r = PalmUpRecognizer()
        r.sides = setOf(HandSide.RIGHT)
        for (t in 0L..1000L step 100) assertFalse(r.update(frame(t, left = hand(HandSide.LEFT, leftPos))).shown)
        r.update(frame(1100, right = hand(HandSide.RIGHT, rightPos)))
        assertEquals(HandSide.RIGHT, r.update(frame(1400, right = hand(HandSide.RIGHT, rightPos))).side)
        // Removing the shown side hides it at the next frame, without the grace time.
        r.sides = setOf(HandSide.LEFT)
        assertFalse(r.update(frame(1500, right = hand(HandSide.RIGHT, rightPos))).shown)
    }

    @Test fun pinchSuppressionIsOffByDefault() {
        val r = PalmUpRecognizer()
        r.update(frame(0, left = withThumb(hand(HandSide.LEFT, leftPos), 0.005f)))
        assertTrue(r.update(frame(300, left = withThumb(hand(HandSide.LEFT, leftPos), 0.005f))).shown)
    }

    @Test fun aPinchingPalmDoesNotShowAndHidesAtOnce() {
        val r = PalmUpRecognizer()
        r.pinchSuppressM = 0.035f
        for (t in 0L..1000L step 100) assertFalse(r.update(frame(t, left = withThumb(hand(HandSide.LEFT, leftPos), 0.01f))).shown)
        r.update(frame(1100, left = withThumb(hand(HandSide.LEFT, leftPos), 0.06f)))
        assertTrue(r.update(frame(1400, left = withThumb(hand(HandSide.LEFT, leftPos), 0.06f))).shown)
        // The palm-up hand pinches (the system gesture): hidden on that frame, no grace.
        assertFalse(r.update(frame(1450, left = withThumb(hand(HandSide.LEFT, leftPos), 0.01f))).shown)
    }

    @Test fun angleHelperMatchesTilt() {
        for (deg in listOf(10f, 30f, 44f, 70f)) {
            val h = hand(HandSide.LEFT, leftPos, tiltDeg = deg)
            assertEquals(deg, PalmUpRecognizer.palmFacingAngleDeg(h[HandJoint.PALM]!!, eye), 0.5f)
        }
    }
}
