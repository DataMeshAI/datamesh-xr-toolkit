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

/** Synthetic hands ([HandShapeModel]) making, or nearly making, four fingers forward, palm up. */
class FourFingerPalmUpRecognizerTest {
    private val head = Pose3(Vec3(0f, 1.6f, 0f), Quat.IDENTITY)
    private fun rad(deg: Float) = Math.toRadians(deg.toDouble()).toFloat()

    /**
     * A hand on [side] in [shape]: its palm [aheadM] ahead and [belowM] below the eye, the fingers pitched [pitchDeg]
     * and turned [yawDeg], the palm rolled [rollDeg] from facing straight up (180: facing down).
     */
    private fun hand(
        side: HandSide, shape: HandShape = HandShape.OPEN, pitchDeg: Float = -10f, yawDeg: Float = 0f, rollDeg: Float = 0f,
        aheadM: Float = 0.4f, belowM: Float = 0.3f,
    ): HandFrame {
        // The PALM frame has the fingers along -Z and the back of the hand +Y: turned 180 degrees about Z, the palm faces up.
        val r = Quat.axisAngle(Vec3.UP, rad(yawDeg)) * Quat.axisAngle(Vec3.RIGHT, rad(pitchDeg)) *
            Quat.axisAngle(Vec3(0f, 0f, 1f), rad(180f + rollDeg))
        val palm = Pose3(Vec3(if (side == HandSide.RIGHT) 0.15f else -0.15f, 1.6f - belowM, -aheadM), r)
        return HandFrame(side, true, HandShapeModel.joints(side, palm, shape))
    }

    private fun frame(t: Long, right: HandFrame? = null, left: HandFrame? = null, head: Pose3? = this.head) = HandsFrame(left, right, head, t)

    private fun FourFingerPalmUpRecognizer.run(from: Long, to: Long, blocked: Boolean = false, make: (Long) -> HandsFrame): Boolean {
        var on = false
        var t = from
        while (t <= to) { on = update(make(t), blocked); t += 20 }
        return on
    }

    @Test fun thePoseStartsAfterTheDelayOnEitherHand() {
        for (side in HandSide.entries) {
            val r = FourFingerPalmUpRecognizer()
            val h = hand(side)
            val f = { t: Long -> if (side == HandSide.RIGHT) frame(t, right = h) else frame(t, left = h) }
            assertFalse("not before 200 ms", r.run(0, 180, make = f))
            assertTrue(r.run(200, 200, make = f))
            assertEquals(side, r.side)
        }
    }

    @Test fun theThumbIsNotCheckedAndFingersMayBeABitBent() {
        // Fingers slightly bent (as the Aura reports a relaxed open hand: 0.86 and up), the thumb anywhere but on the index tip.
        for (shape in listOf(HandShape(thumb = 1f), HandShape(thumb = 0.5f), HandShape(index = 0.25f, middle = 0.25f, ring = 0.25f, little = 0.25f))) {
            val r = FourFingerPalmUpRecognizer()
            assertTrue("$shape", r.run(0, 300) { frame(it, right = hand(HandSide.RIGHT, shape)) })
        }
    }

    @Test fun nearMissesDoNotCount() {
        val shapes = mapOf(
            "two fingers" to HandShape(ring = 1f, little = 1f),
            "pointing" to HandShape.POINTING,
            "a fist" to HandShape(thumb = 1f, index = 1f, middle = 1f, ring = 1f, little = 1f),
            "pinching" to HandShape.PINCHING,
        )
        for ((name, shape) in shapes) {
            val r = FourFingerPalmUpRecognizer()
            assertFalse(name, r.run(0, 1_000) { frame(it, right = hand(HandSide.RIGHT, shape)) })
        }
    }

    @Test fun thePalmMustFaceUpAndTheFingersPointForward() {
        val cases = listOf(
            "palm down" to hand(HandSide.RIGHT, rollDeg = 180f),
            "palm sideways" to hand(HandSide.RIGHT, rollDeg = 90f),
            "fingers up (the menu's palm toward the face)" to hand(HandSide.RIGHT, pitchDeg = 70f),
            "fingers down at the floor" to hand(HandSide.RIGHT, pitchDeg = -70f),
            "fingers back at the wearer" to hand(HandSide.RIGHT, yawDeg = 180f),
            "fingers across the body" to hand(HandSide.RIGHT, yawDeg = 90f),
            "held near the body" to hand(HandSide.RIGHT, aheadM = 0.1f),
        )
        for ((name, h) in cases) {
            val r = FourFingerPalmUpRecognizer()
            assertFalse(name, r.run(0, 1_000) { frame(it, right = h) })
        }
        for ((name, h) in listOf("palm tilted 30 degrees" to hand(HandSide.RIGHT, rollDeg = 30f), "fingers 30 degrees up" to hand(HandSide.RIGHT, pitchDeg = 30f),
            "fingers 30 degrees down" to hand(HandSide.RIGHT, pitchDeg = -30f), "turned 45 degrees" to hand(HandSide.RIGHT, yawDeg = 45f))) {
            val r = FourFingerPalmUpRecognizer()
            assertTrue(name, r.run(0, 400) { frame(it, right = h) })
        }
        val noHead = FourFingerPalmUpRecognizer()
        assertFalse("no head pose", noHead.run(0, 400) { frame(it, right = hand(HandSide.RIGHT), head = null) })
    }

    @Test fun aBlockStopsItAndKeepsItFromStarting() {
        val r = FourFingerPalmUpRecognizer()
        val f = { t: Long -> frame(t, right = hand(HandSide.RIGHT)) }
        assertFalse("a press on the UI", r.run(0, 1_000, blocked = true, make = f))
        assertTrue(r.run(1_020, 1_300, make = f))
        assertFalse("a block while on ends it at once", r.update(f(1_320), blocked = true))
        assertNull(r.side)
    }

    @Test fun theReleaseIsGenerous() {
        val r = FourFingerPalmUpRecognizer()
        val on = { t: Long -> frame(t, right = hand(HandSide.RIGHT)) }
        val lost = { t: Long -> frame(t, right = HandFrame(HandSide.RIGHT, false, emptyMap())) }
        val fist = { t: Long -> frame(t, right = hand(HandSide.RIGHT, HandShape(thumb = 1f, index = 1f, middle = 1f, ring = 1f, little = 1f))) }
        assertTrue(r.run(0, 300, make = on))
        assertTrue("200 ms of lost tracking", r.run(320, 520, make = lost))
        assertTrue(r.run(540, 700, make = on))
        // Looser while on: fingers bent further and the palm tilted 50 degrees still keep it.
        assertTrue(r.run(720, 900) { frame(it, right = hand(HandSide.RIGHT, HandShape(index = 0.45f, middle = 0.45f, ring = 0.45f, little = 0.45f), rollDeg = 50f)) })
        // A fist for 300 ms ends it.
        assertTrue(r.run(920, 1_200, make = fist))
        assertFalse(r.run(1_220, 1_240, make = fist))
    }

    @Test fun againstThePalmUpMenu() {
        // The menu's pose: the palm turned toward the face, fingers up, near the body. The talk gesture never starts in
        // it. And the talk gesture's pose over a range of positions: how often the menu's recognizer would show too
        // (printed, for the docs: an app with both decides which wins).
        val menuPoses = mutableListOf<HandFrame>()
        for (ahead in listOf(0.15f, 0.25f, 0.35f)) for (below in listOf(0.2f, 0.3f, 0.4f)) {
            // Palm toward the eye: fingers up 60 to 80 degrees, the palm facing back (roll so its normal points at the wearer).
            for (pitch in listOf(60f, 80f)) menuPoses += hand(HandSide.RIGHT, pitchDeg = pitch, rollDeg = 0f, aheadM = ahead, belowM = below)
        }
        for (h in menuPoses) {
            val r = FourFingerPalmUpRecognizer()
            assertFalse("the talk gesture in a menu pose", r.run(0, 1_000) { frame(it, right = h) })
        }
        var both = 0
        var talk = 0
        for (ahead in listOf(0.25f, 0.35f, 0.45f)) for (below in listOf(0.2f, 0.3f, 0.4f)) for (pitch in listOf(-30f, -10f, 10f, 30f)) {
            val h = hand(HandSide.RIGHT, pitchDeg = pitch, aheadM = ahead, belowM = below)
            val r = FourFingerPalmUpRecognizer()
            if (!r.run(0, 400) { frame(it, right = h) }) continue
            talk++
            val menu = PalmUpRecognizer()
            var shown = false
            var t = 0L
            while (t <= 1_000) { shown = menu.update(frame(t, right = h)).shown; t += 20 }
            if (shown) both++
        }
        println("CONFLICT talk pose recognised in $talk positions; the palm-up menu would also show in $both of them")
        assertTrue(talk > 0)
    }
}
