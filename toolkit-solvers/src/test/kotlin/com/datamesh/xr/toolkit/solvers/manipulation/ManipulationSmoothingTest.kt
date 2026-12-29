// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandRay
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/** [ObjectManipulator.smoothing] and [ObjectManipulator.rayPaddingDeg] on hands with simulated tracking jitter. */
class ManipulationSmoothingTest {
    private val centre = Vec3(0.1f, 1.3f, -0.45f)
    private val half = Vec3(0.05f, 0.05f, 0.05f)
    private val grabAt = centre + Vec3(0.06f, 0f, 0f)

    /** A repeatable noise source: a linear congruential generator giving -1..1. */
    private class Noise(private var seed: Long = 12345L) {
        fun next(): Float { seed = (seed * 6364136223846793005L + 1442695040888963407L); return ((seed ushr 33).toInt() and 0xFFFF) / 32767.5f - 1f }
        fun vec(amplitude: Float) = Vec3(next() * amplitude, next() * amplitude, next() * amplitude)
    }

    private fun manipulator(smoothing: ManipulationSmoothing? = ManipulationSmoothing()) =
        ObjectManipulator(ManipulationTransform(Pose3(centre)), half).also { it.smoothing = smoothing }

    private fun frame(t: Long, right: HandFrame?, left: HandFrame? = null) = HandsFrame(left, right, HeadPose.DEFAULT, t)

    /** Root-mean-square distance of [points] from their mean. */
    private fun spread(points: List<Vec3>): Float {
        val mean = points.fold(Vec3.ZERO) { a, p -> a + p } * (1f / points.size)
        return sqrt(points.sumOf { (it - mean).let { d -> (d dot d).toDouble() } }.toFloat() / points.size)
    }

    /** Holds the object still with a hand whose tracking jitters by up to [jitterM] at 60 Hz; the object's positions. */
    private fun holdStill(m: ObjectManipulator, jitterM: Float): List<Vec3> {
        val noise = Noise()
        var t = 0L
        m.update(frame(t, testHand(HandSide.RIGHT, grabAt, false)))
        val out = ArrayList<Vec3>()
        for (k in 0 until 240) {
            t += 16
            val s = m.update(frame(t, testHand(HandSide.RIGHT, grabAt + noise.vec(jitterM), true)))
            assertEquals(ManipulationPhase.NEAR, s.phase)
            if (k >= 60) out += s.transform.pose.position
        }
        return out
    }

    @Test fun offByDefault() {
        assertNull(ObjectManipulator(ManipulationTransform(), half).smoothing)
        assertEquals(0f, ObjectManipulator(ManipulationTransform(), half).rayPaddingDeg)
    }

    @Test fun jitteryHandsGiveASteadierObject() {
        val raw = positionSpread(null)
        val smoothed = positionSpread(ManipulationSmoothing())
        assertTrue("raw spread $raw m", raw > 0.0015f)
        assertTrue("smoothed $smoothed m vs raw $raw m", smoothed < raw / 3)
    }

    @Test fun aFastMoveLagsLittleAndSettles() {
        val (lag, settle) = fastMove(ManipulationSmoothing())
        assertTrue("lag at 1 m/s $lag m", lag < 0.02f)
        assertTrue("settled $settle m", settle < 0.002f)
    }

    @Test fun sameMotionAtThirtyAndNinetyHertz() {
        fun run(stepMs: Long): Vec3 {
            val m = manipulator()
            var t = 0L
            m.update(frame(t, testHand(HandSide.RIGHT, grabAt, false)))
            t += stepMs; m.update(frame(t, testHand(HandSide.RIGHT, grabAt, true)))
            val start = t
            var last = Vec3.ZERO
            while (t - start < 400) {
                t += stepMs
                // An eased move of 20 cm over 0.4 s, sampled at the frame's time.
                val u = ((t - start) / 400f).coerceAtMost(1f)
                val hand = grabAt + Vec3(0.2f * u * u * (3 - 2 * u), 0f, 0f)
                last = m.update(frame(t, testHand(HandSide.RIGHT, hand, true))).transform.pose.position
            }
            return last
        }
        val slow = run(33); val fast = run(11)
        assertTrue("30 Hz $slow vs 90 Hz $fast", slow.distanceTo(fast) < 0.004f)
    }

    @Test fun twoHandScaleIsSmooth() {
        val (rawMean, raw) = scaleSpread(null)
        val (mean, smoothed) = scaleSpread(ManipulationSmoothing())
        assertEquals(rawMean, mean, 0.01f)
        assertEquals(1.5f, mean, 0.01f)
        assertTrue("scale spread $smoothed vs raw $raw", smoothed < raw / 2)
    }

    @Test fun rotationIsSmoothed() {
        val raw = rotationSpread(null); val smoothed = rotationSpread(ManipulationSmoothing())
        assertTrue("rotation spread $smoothed vs raw $raw", smoothed < raw / 2.5f)
    }

    /** The object's spread while a hand with 3 mm of jitter holds it still, metres. */
    internal fun positionSpread(c: ManipulationSmoothing?): Float = spread(holdStill(manipulator(c), 0.003f))

    /** A grab moved at 1 m/s for half a second, then held: the largest lag after the first 0.16 s, and the error 0.3 s after the stop. */
    internal fun fastMove(c: ManipulationSmoothing?): Pair<Float, Float> {
        val m = manipulator(c)
        var t = 0L
        m.update(frame(t, testHand(HandSide.RIGHT, grabAt, false)))
        t += 16; m.update(frame(t, testHand(HandSide.RIGHT, grabAt, true)))
        var lag = 0f
        for (k in 1..30) {
            t += 16
            val s = m.update(frame(t, testHand(HandSide.RIGHT, grabAt + Vec3(k * 0.016f, 0f, 0f), true)))
            if (k > 10) lag = maxOf(lag, s.transform.pose.position.distanceTo(centre + Vec3(k * 0.016f, 0f, 0f)))
        }
        val end = centre + Vec3(30 * 0.016f, 0f, 0f)
        var last = Vec3.ZERO
        repeat(19) { t += 16; last = m.update(frame(t, testHand(HandSide.RIGHT, grabAt + Vec3(30 * 0.016f, 0f, 0f), true))).transform.pose.position }
        return lag to last.distanceTo(end)
    }

    /** Two hands with 3 mm of jitter each hold the object scaled 1.5 times: the mean scale and its spread. */
    internal fun scaleSpread(c: ManipulationSmoothing?): Pair<Float, Float> {
        val m = manipulator(c)
        val noise = Noise(99)
        val l0 = centre + Vec3(-0.06f, 0f, 0f); val r0 = centre + Vec3(0.06f, 0f, 0f)
        var t = 0L
        m.update(frame(t, testHand(HandSide.RIGHT, r0, false), testHand(HandSide.LEFT, l0, false)))
        t += 16; m.update(frame(t, testHand(HandSide.RIGHT, r0, true), testHand(HandSide.LEFT, l0, true)))
        val out = ArrayList<Float>()
        for (k in 0 until 180) {
            t += 16
            val s = m.update(frame(t, testHand(HandSide.RIGHT, centre + Vec3(0.09f, 0f, 0f) + noise.vec(0.003f), true),
                testHand(HandSide.LEFT, centre + Vec3(-0.09f, 0f, 0f) + noise.vec(0.003f), true)))
            assertEquals(ManipulationPhase.TWO_HANDED, s.phase)
            if (k >= 60) out += s.transform.scale
        }
        val mean = out.average().toFloat()
        return mean to sqrt(out.sumOf { ((it - mean) * (it - mean)).toDouble() }.toFloat() / out.size)
    }

    /** A hand whose rotation wobbles by up to 1.5 degrees holds the object: the spread of the object's forward axis. */
    internal fun rotationSpread(c: ManipulationSmoothing?): Float {
        val m = manipulator(c)
        val noise = Noise(7)
        var t = 0L
        m.update(frame(t, testHand(HandSide.RIGHT, grabAt, false)))
        t += 16; m.update(frame(t, testHand(HandSide.RIGHT, grabAt, true)))
        val out = ArrayList<Vec3>()
        for (k in 0 until 180) {
            t += 16
            val wobble = Quat.axisAngle(Vec3(noise.next(), noise.next(), noise.next()), deg(1.5f) * noise.next())
            val s = m.update(frame(t, testHand(HandSide.RIGHT, grabAt, true, wobble)))
            if (k >= 60) out += s.transform.pose.rotation.rotate(Vec3.FORWARD)
        }
        return spread(out)
    }

    /** All the measures for [c], for tuning: position, lag and settle, scale and rotation, each against no smoothing. */
    internal fun metrics(c: ManipulationSmoothing): String {
        val (lag, settle) = fastMove(c)
        return "pos x%.1f lag %.1f mm settle %.2f mm scale x%.1f rot x%.1f".format(positionSpread(null) / positionSpread(c), lag * 1000, settle * 1000,
            scaleSpread(null).second / scaleSpread(c).second, rotationSpread(null) / rotationSpread(c))
    }

    @Test fun releaseLeavesTheObjectWhereItWasDrawn() {
        val m = manipulator()
        var t = 0L
        m.update(frame(t, testHand(HandSide.RIGHT, grabAt, false)))
        t += 16; m.update(frame(t, testHand(HandSide.RIGHT, grabAt, true)))
        var drawn = Vec3.ZERO
        for (k in 1..10) { t += 16; drawn = m.update(frame(t, testHand(HandSide.RIGHT, grabAt + Vec3(k * 0.02f, 0f, 0f), true))).transform.pose.position }
        t += 16
        val released = m.update(frame(t, testHand(HandSide.RIGHT, grabAt + Vec3(0.2f, 0f, 0f), false)))
        assertTrue(released.ended)
        assertVec(drawn, released.transform.pose.position, 1e-6f)
        t += 16
        assertVec(drawn, m.update(frame(t, null)).transform.pose.position, 1e-6f)
    }

    @Test fun aShortTrackingLossKeepsHolding() {
        val m = manipulator()
        var t = 0L
        m.update(frame(t, testHand(HandSide.RIGHT, grabAt, false)))
        t += 16; m.update(frame(t, testHand(HandSide.RIGHT, grabAt, true)))
        val lost = testHand(HandSide.RIGHT, grabAt, true).copy(tracked = false)
        repeat(6) { t += 16; assertEquals(ManipulationPhase.NEAR, m.update(frame(t, lost)).phase) } // 96 ms
        t += 16; assertEquals(ManipulationPhase.NEAR, m.update(frame(t, testHand(HandSide.RIGHT, grabAt, true))).phase)
        // Longer than the grace lets go, as without smoothing.
        repeat(12) { t += 16; m.update(frame(t, lost)) }
        assertEquals(ManipulationPhase.IDLE, m.update(frame(t + 16, lost)).phase)
        // Without smoothing the first lost frame lets go.
        val plain = manipulator(null)
        plain.update(frame(0, testHand(HandSide.RIGHT, grabAt, false)))
        plain.update(frame(16, testHand(HandSide.RIGHT, grabAt, true)))
        assertEquals(ManipulationPhase.IDLE, plain.update(frame(32, lost)).phase)
    }

    @Test fun settingTheTransformDuringAGrabIsTakenAsItIs() {
        val m = manipulator()
        var t = 0L
        m.update(frame(t, testHand(HandSide.RIGHT, grabAt, false)))
        t += 16; m.update(frame(t, testHand(HandSide.RIGHT, grabAt, true)))
        val there = centre + Vec3(0f, 0.3f, 0f)
        m.transform = ManipulationTransform(Pose3(there))
        t += 16
        assertVec(there, m.update(frame(t, testHand(HandSide.RIGHT, grabAt, true))).transform.pose.position, 1e-5f)
    }

    // ---- Ray padding ----

    /** A 4 cm object 2 m along the hand ray, its centre [offDeg] degrees beside the ray, seen from the ray's origin. */
    private fun besideTheRay(offDeg: Float): Pair<ObjectManipulator, HandFrame> {
        val hand = testHand(HandSide.RIGHT, Vec3(0.2f, 1.3f, -0.3f), false)
        val ray = HandRay.compute(hand, HeadPose.DEFAULT)!!
        val dir = Quat.axisAngle(Vec3.UP, deg(offDeg)).rotate(ray.direction)
        val target = ray.origin + dir * 2f
        return ObjectManipulator(ManipulationTransform(Pose3(target)), Vec3(0.02f, 0.02f, 0.02f)) to hand
    }

    @Test fun paddingMakesASmallFarObjectEasyToHit() {
        // 1.5 degrees beside the centre of a 4 cm object at 2 m: about 5 cm off, a miss.
        val (m, hand) = besideTheRay(1.5f)
        val s0 = m.update(frame(0, hand))
        assertTrue(s0.rayHits.isEmpty())
        assertNull(m.rayHit(s0.rays.getValue(HandSide.RIGHT)))
        m.rayPaddingDeg = 1.5f
        val s = m.update(frame(16, hand))
        assertTrue(HandSide.RIGHT in s.hovered)
        val hit = s.rayHits.getValue(HandSide.RIGHT)
        // The cursor is on the bounds, not in the air beside them.
        assertEquals(0f, s.bounds.distanceTo(hit), 1e-4f)
        assertNotNull(m.rayHit(s.rays.getValue(HandSide.RIGHT)))
        // And a pinch there grabs it from afar.
        assertEquals(ManipulationPhase.FAR, m.update(frame(32, testHand(HandSide.RIGHT, Vec3(0.2f, 1.3f, -0.3f), true))).phase)
    }

    @Test fun paddingIsAnAngle() {
        // Three degrees beside it stays a miss with 1.5 degrees of padding.
        val (m, hand) = besideTheRay(3f)
        m.rayPaddingDeg = 1.5f
        val s = m.update(frame(0, hand))
        assertTrue(s.rayHits.isEmpty())
        assertTrue(s.hovered.isEmpty())
    }
}
