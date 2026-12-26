// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.solvers.CardPlacement.Point
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

/** The yaw-only placement, the height band, the re-level rules, drags and the out-of-view hint. */
class CardPlacementTest {

    /** A head rotation: heading [yaw] (left positive), then pitch [pitch] (up positive), as a quaternion (x, y, z, w). */
    private fun quat(yaw: Float, pitch: Float): FloatArray {
        val y = CardPlacement.rad(yaw) / 2
        val p = CardPlacement.rad(pitch) / 2
        // q = qYaw(about +Y) * qPitch(about +X)
        val cy = cos(y); val sy = sin(y); val cp = cos(p); val sp = sin(p)
        return floatArrayOf(cy * sp, sy * cp, -sy * sp, cy * cp)
    }

    private fun head(eye: Point, yaw: Float, pitch: Float): CardPlacement.Head {
        val q = quat(yaw, pitch)
        return CardPlacement.head(eye, q[0], q[1], q[2], q[3])
    }

    @Test fun headingIsTheFloorProjectionOfTheGazeAndIgnoresPitch() {
        val eye = Point(0f, 1.7f, 0f)
        for (pitch in listOf(-80f, -45f, 0f, 30f, 70f)) for (yaw in listOf(-150f, -30f, 0f, 45f, 179f)) {
            val h = head(eye, yaw, pitch)
            assertEquals("yaw $yaw pitch $pitch", yaw, h.heading, 0.01f)
            assertEquals("yaw $yaw pitch $pitch", pitch, h.pitch, 0.01f)
        }
        assertEquals(0f, CardPlacement.heading(0f, -1f), 0.001f)
        assertEquals(90f, CardPlacement.heading(-1f, 0f), 0.001f) // facing −X is a left turn
    }

    @Test fun theRestingCardIsFiveDegreesUnderTheStandingEyeAt175m() {
        val y = CardPlacement.restingY(1.70f)
        assertEquals(1.70f - 1.75f * tan(CardPlacement.rad(5f)), y, 1e-5f)
        assertEquals(-5f, CardPlacement.elevation(y, 1.70f, 1.75f), 0.001f)
    }

    @Test fun recentringWhileLookingAtTheFloorKeepsTheCardAtEyeHeightNotOnTheFloor() {
        // Bowed head: the eye drops a little (neck); where it looks plays no part. The card rests from the standing record.
        val standing = CardPlacement.standingEye(1.72f, null)
        val bowed = 1.62f
        assertEquals(1.72f, CardPlacement.standingEye(bowed, standing), 0f)
        assertEquals(1.72f, CardPlacement.restingEye(bowed, standing), 0f)
        assertEquals(-5f, CardPlacement.elevation(CardPlacement.restingY(1.72f), 1.72f, 1.75f), 0.001f)
    }

    @Test fun aCrouchBringsTheCardDownAndStandingUpRaisesTheRecord() {
        val standing = 1.72f
        assertEquals(1.20f, CardPlacement.restingEye(1.20f, standing), 0f) // 0.52 m lower: a crouch
        assertEquals(1.72f, CardPlacement.standingEye(1.20f, standing), 0f) // the record stays
        assertEquals(1.80f, CardPlacement.standingEye(1.80f, standing), 0f)
        assertEquals(1.80f, CardPlacement.restingEye(1.80f, standing), 0f)
    }

    @Test fun theBandIsMinus20ToPlus10Degrees() {
        val eye = 1.7f
        val d = 1.75f
        assertEquals(-20f, CardPlacement.elevation(CardPlacement.clampToBand(-5f, eye, d), eye, d), 0.001f)
        assertEquals(10f, CardPlacement.elevation(CardPlacement.clampToBand(9f, eye, d), eye, d), 0.001f)
        val inside = CardPlacement.restingY(eye)
        assertEquals(inside, CardPlacement.clampToBand(inside, eye, d), 0f)
        // At 1.75 m: -0.64 m to +0.31 m around the eye.
        assertEquals(eye - 0.637f, CardPlacement.clampToBand(-5f, eye, d), 0.001f)
        assertEquals(eye + 0.309f, CardPlacement.clampToBand(9f, eye, d), 0.001f)
    }

    @Test fun aCrouchedWearerStillSeesTheCardInTheBand() {
        // Rested for a standing eye at 1.72 m, then the wearer crouches to 1.1 m without recentring.
        val rest = CardPlacement.restingY(1.72f)
        val kept = CardPlacement.clampToBand(rest, 1.1f, 1.75f)
        assertEquals(10f, CardPlacement.elevation(kept, 1.1f, 1.75f), 0.001f)
    }

    @Test fun dragsStayInTheBandAndRangeAndTurnToFaceTheEye() {
        val eye = Point(0f, 1.7f, 0f)
        // Up into the ceiling, too far, to the left.
        val far = CardPlacement.clampDrag(Point(-3f, 4f, -3f), eye)
        val r = far.centre - eye
        val d = hypot(r.x, r.z)
        assertEquals(2.0f, d, 0.001f)
        assertEquals(10f, CardPlacement.elevation(far.centre.y, eye.y, d), 0.01f)
        assertEquals(45f, far.yaw, 0.01f)
        // Down onto the floor, too close, straight ahead.
        val near = CardPlacement.clampDrag(Point(0f, 0f, -0.4f), eye)
        assertEquals(0f, near.centre.x, 1e-4f)
        assertEquals(-1.5f, near.centre.z, 1e-4f)
        assertEquals(-20f, CardPlacement.elevation(near.centre.y, eye.y, 1.5f), 0.01f)
        assertEquals(0f, near.yaw, 0.001f)
        // A drag inside the limits is kept as is.
        val ok = CardPlacement.clampDrag(Point(0.5f, 1.6f, -1.6f), eye)
        assertEquals(0.5f, ok.centre.x, 1e-4f)
        assertEquals(1.6f, ok.centre.y, 1e-4f)
        assertEquals(-1.6f, ok.centre.z, 1e-4f)
    }

    @Test fun outOfViewIsThirtyDegreesAsideOrTwentyUpOrDown() {
        val eye = Point(0f, 1.7f, 0f)
        val card = Point(0f, CardPlacement.restingY(1.7f), -1.75f)
        val ahead = CardPlacement.offset(head(eye, 0f, 0f), card)
        assertEquals(0f, ahead.yaw, 0.01f)
        assertEquals(-5f, ahead.pitch, 0.01f)
        assertFalse(ahead.outOfView)
        // Looking down at the equipment (−30°): the card is 25° above the gaze.
        val down = CardPlacement.offset(head(eye, 0f, -30f), card)
        assertEquals(25f, down.pitch, 0.01f)
        assertTrue(down.outOfView)
        // Turned 40° right: the card is 40° to the left.
        val turned = CardPlacement.offset(head(eye, -40f, 0f), card)
        assertEquals(40f, turned.yaw, 0.01f)
        assertTrue(turned.outOfView)
        assertFalse(CardPlacement.offset(head(eye, -25f, 0f), card).outOfView)
        assertEquals(-170f, CardPlacement.wrap(190f), 0.001f)
    }

    @Test fun theFollowFrameMatchesWhatTheXrEmulatorMeasured() {
        // Measured on the Android XR emulator: recommended scale 1.7467, 2 px/dp, 1600 px/m; the card entity was measured at
        // 1.7499 m and −5.02° with these offsets.
        val scale = 1.7466704f
        val frame = CardPlacement.Frame(metresPerDp = scale * 2f / 1600f, builtInM = 0.5f * scale)
        assertEquals(-401.5f, frame.zDp(1.75f), 0.1f)
        assertEquals(1.75f, frame.distance(frame.zDp(1.75f)), 1e-4f)
        val cardY = CardPlacement.restingY(0.15252256f)
        val y = frame.yDp(cardY, 480f, 40f)
        assertEquals(119.73f, y, 0.05f)
        assertEquals(cardY, frame.cardY(y, 480f, 40f), 1e-5f)
        // Closer than the view target's own offset: the panel cannot go behind it.
        assertEquals(0f, frame.zDp(0.5f), 0f)
    }

    @Test fun theHintComesAfterOneAndAHalfSecondsSpeaksOnceAndBeepsAtFive() {
        val watch = OffViewWatch(cooldownMs = 60_000)
        assertFalse(watch.update(0, true).arrow)
        assertFalse(watch.update(1_400, true).arrow)
        val shown = watch.update(1_500, true)
        assertTrue(shown.arrow)
        assertTrue(shown.speak)
        assertFalse(shown.earcon)
        assertFalse(watch.update(3_000, true).speak)
        val beep = watch.update(5_000, true)
        assertTrue(beep.arrow)
        assertTrue(beep.earcon)
        assertFalse(watch.update(8_000, true).earcon)
        // Back in view: gone at once.
        assertFalse(watch.update(8_100, false).arrow)
        // A new episode within the cooldown: the arrow, but no speech and no beep.
        watch.update(10_000, true)
        val again = watch.update(11_500, true)
        assertTrue(again.arrow)
        assertFalse(again.speak)
        assertFalse(watch.update(15_000, true).earcon)
        // After the cooldown it speaks again.
        watch.update(70_000, false)
        watch.update(70_100, true)
        assertTrue(watch.update(71_600, true).speak)
    }

    @Test fun aGlanceAwayShorterThanTheDelayShowsNothing() {
        val watch = OffViewWatch()
        watch.update(0, true)
        assertFalse(watch.update(1_000, true).arrow)
        assertFalse(watch.update(1_200, false).arrow)
        watch.update(1_300, true)
        assertFalse(watch.update(2_700, true).arrow)
        assertTrue(watch.update(2_800, true).arrow)
    }

    @Test fun withoutSpeechTheArrowAndBeepStill() {
        val watch = OffViewWatch(spoken = false)
        watch.update(0, true)
        val s = watch.update(1_500, true)
        assertTrue(s.arrow)
        assertFalse(s.speak)
        assertTrue(watch.update(5_000, true).earcon)
    }
}
