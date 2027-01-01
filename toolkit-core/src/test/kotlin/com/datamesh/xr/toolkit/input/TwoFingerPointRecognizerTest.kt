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

/** Synthetic hands ([HandShapeModel]) making, or nearly making, the two-finger point. */
class TwoFingerPointRecognizerTest {
    private val head = Pose3(Vec3(0f, 1.6f, 0f), Quat.IDENTITY)

    /** Index and middle straight, ring and little curled, the thumb [thumb] (0 relaxed, 1 tucked). */
    private fun twoFingers(thumb: Float = 0.6f) = HandShape(thumb = thumb, index = 0f, middle = 0f, ring = 1f, little = 1f)

    /** A hand on [side] in [shape], 0.4 m ahead and 0.3 m below the eye, its fingers pitched [pitchDeg] and turned [yawDeg]. */
    private fun hand(side: HandSide, shape: HandShape, pitchDeg: Float = -20f, yawDeg: Float = 0f): HandFrame {
        val r = Quat.axisAngle(Vec3.UP, Math.toRadians(yawDeg.toDouble()).toFloat()) * Quat.axisAngle(Vec3.RIGHT, Math.toRadians(pitchDeg.toDouble()).toFloat())
        val palm = Pose3(Vec3(if (side == HandSide.RIGHT) 0.15f else -0.15f, 1.3f, -0.4f), r)
        return HandFrame(side, true, HandShapeModel.joints(side, palm, shape))
    }

    private fun frame(t: Long, right: HandFrame? = null, left: HandFrame? = null, head: Pose3? = this.head) = HandsFrame(left, right, head, t)

    /** Feeds [make] every 20 ms from [from] to [to] (inclusive); the last result. */
    private fun TwoFingerPointRecognizer.run(from: Long, to: Long, blocked: Boolean = false, make: (Long) -> HandsFrame): Boolean {
        var on = false
        var t = from
        while (t <= to) { on = update(make(t), blocked); t += 20 }
        return on
    }

    @Test fun thePoseStartsAfterTheDelayOnEitherHand() {
        for (side in HandSide.entries) {
            val r = TwoFingerPointRecognizer()
            val h = hand(side, twoFingers())
            val f = { t: Long -> if (side == HandSide.RIGHT) frame(t, right = h) else frame(t, left = h) }
            assertFalse("not before 200 ms", r.run(0, 180, make = f))
            assertTrue(r.run(200, 200, make = f))
            assertEquals(side, r.side)
        }
    }

    @Test fun theThumbIsNotChecked() {
        for (thumb in listOf(0f, 0.5f, 1f)) {
            val r = TwoFingerPointRecognizer()
            assertTrue("thumb $thumb", r.run(0, 300) { frame(it, right = hand(HandSide.RIGHT, twoFingers(thumb))) })
        }
    }

    @Test fun nearMissesDoNotCount() {
        val shapes = mapOf(
            "one finger" to HandShape.POINTING,
            "an open hand" to HandShape.OPEN,
            "three fingers" to HandShape(thumb = 0.6f, index = 0f, middle = 0f, ring = 0f, little = 1f),
            "a fist" to HandShape(thumb = 1f, index = 1f, middle = 1f, ring = 1f, little = 1f),
            "bent fingers" to HandShape(thumb = 0.6f, index = 0.6f, middle = 0.6f, ring = 1f, little = 1f),
        )
        for ((name, shape) in shapes) {
            val r = TwoFingerPointRecognizer()
            assertFalse(name, r.run(0, 1_000) { frame(it, right = hand(HandSide.RIGHT, shape)) })
        }
    }

    @Test fun pinchingDoesNotCount() {
        // The thumb on the index tip, the other fingers as in the pose.
        val r = TwoFingerPointRecognizer()
        assertFalse(r.run(0, 1_000) { frame(it, right = hand(HandSide.RIGHT, twoFingers().copy(pinch = 1f))) })
    }

    @Test fun onlyFromLevelDownAndNeverBackAtTheWearer() {
        for ((pitch, counts) in listOf(0f to true, -20f to true, -45f to true, 10f to true, 30f to false, 60f to false, -80f to false)) {
            val r = TwoFingerPointRecognizer()
            assertEquals("pitch $pitch", counts, r.run(0, 400) { frame(it, right = hand(HandSide.RIGHT, twoFingers(), pitchDeg = pitch)) })
        }
        val back = TwoFingerPointRecognizer()
        assertFalse("pointing back", back.run(0, 400) { frame(it, right = hand(HandSide.RIGHT, twoFingers(), yawDeg = 180f)) })
        val noHead = TwoFingerPointRecognizer()
        assertFalse("no head pose", noHead.run(0, 400) { frame(it, right = hand(HandSide.RIGHT, twoFingers()), head = null) })
    }

    @Test fun aBlockStopsItAndKeepsItFromStarting() {
        val r = TwoFingerPointRecognizer()
        val f = { t: Long -> frame(t, right = hand(HandSide.RIGHT, twoFingers())) }
        assertFalse("palm-up menu or a press", r.run(0, 1_000, blocked = true, make = f))
        assertTrue(r.run(1_020, 1_300, make = f))
        assertFalse("a block while on ends it at once", r.update(f(1_320), blocked = true))
        assertNull(r.side)
    }

    @Test fun theReleaseWaitsOutAFlicker() {
        val r = TwoFingerPointRecognizer()
        val on = { t: Long -> frame(t, right = hand(HandSide.RIGHT, twoFingers())) }
        val open = { t: Long -> frame(t, right = hand(HandSide.RIGHT, HandShape.OPEN)) }
        val lost = { t: Long -> frame(t, right = HandFrame(HandSide.RIGHT, false, emptyMap())) }
        assertTrue(r.run(0, 300, make = on))
        // 100 ms of lost tracking, then the pose again: still on.
        assertTrue(r.run(320, 420, make = lost))
        assertTrue(r.run(440, 600, make = on))
        // Slightly looser while on: fingers a little bent still keep it.
        assertTrue(r.run(620, 800) { frame(it, right = hand(HandSide.RIGHT, HandShape(thumb = 0.6f, index = 0.25f, middle = 0.25f, ring = 0.9f, little = 0.9f))) })
        // An open hand for 150 ms ends it.
        assertTrue(r.run(820, 940, make = open))
        assertFalse(r.run(960, 980, make = open))
    }
}
