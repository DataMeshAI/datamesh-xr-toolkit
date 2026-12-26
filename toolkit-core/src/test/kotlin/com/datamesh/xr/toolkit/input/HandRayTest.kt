// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandRayTest {
    private val head = Pose3(Vec3(0f, 1.6f, 0f))

    /** A hand with its knuckle at [knuckle] and the palm facing down (back of the hand up), or [palm] rotation. */
    private fun hand(knuckle: Vec3, side: HandSide = HandSide.RIGHT, palm: Quat = Quat.IDENTITY, tracked: Boolean = true) =
        HandFrame(side, tracked, mapOf(HandJoint.INDEX_PROXIMAL to Pose3(knuckle), HandJoint.PALM to Pose3(knuckle + Vec3(0f, 0f, 0.03f), palm)))

    private fun near(a: Vec3, b: Vec3, eps: Float = 1e-4f) = assertTrue("$a vs $b", a.distanceTo(b) < eps)

    @Test fun startsAtTheKnuckleAndPointsAwayFromTheShoulderPivot() {
        val knuckle = Vec3(0.15f, 1.35f, -0.4f)
        val ray = HandRay.compute(hand(knuckle), head)!!
        near(knuckle, ray.origin)
        val pivot = HandRay.pivot(knuckle, head, HandSide.RIGHT)
        near((knuckle - pivot).normalized(), ray.direction)
        assertEquals(1f, ray.direction.length, 1e-4f)
        assertTrue("points ahead", ray.direction.z < -0.5f)
    }

    @Test fun pivotIsBelowTheEyeOnTheHandsOwnSideAndClamped() {
        val r = HandRay.pivot(Vec3(0.15f, 1.35f, -0.4f), head, HandSide.RIGHT)
        val l = HandRay.pivot(Vec3(-0.15f, 1.35f, -0.4f), head, HandSide.LEFT)
        assertTrue(r.x > 0f && l.x < 0f); assertEquals(r.x, -l.x, 1e-5f)
        // hand 0.25 m below the eye: y = -0.1 + 0.65 * -0.25 = -0.2625; x = 0.03 + 0.65 * 0.15 = 0.1275.
        near(Vec3(0.1275f, 1.6f - 0.2625f, -0.08f), r)
        // Far to the side and low: clamped to x 0.15, y -0.6.
        near(Vec3(0.15f, 1.0f, -0.08f), HandRay.pivot(Vec3(1f, 0.2f, -0.4f), head, HandSide.RIGHT))
        // Above the eye: y stays at -0.2 (max).
        assertEquals(1.4f, HandRay.pivot(Vec3(0.1f, 1.9f, -0.4f), head, HandSide.RIGHT).y, 1e-5f)
    }

    @Test fun pivotTurnsWithTheHead() {
        val turned = Pose3(head.position, Quat.axisAngle(Vec3.UP, (Math.PI / 2).toFloat())) // looking along -X
        val p = HandRay.pivot(turned.transformPoint(Vec3(0.15f, -0.25f, -0.4f)), turned, HandSide.RIGHT)
        near(turned.transformPoint(Vec3(0.1275f, -0.2625f, -0.08f)), p)
    }

    @Test fun noRayWithoutHandHeadOrWithPalmTowardTheUserOrUp() {
        val k = Vec3(0.15f, 1.35f, -0.4f)
        assertNull(HandRay.compute(null, head))
        assertNull(HandRay.compute(hand(k, tracked = false), head))
        assertNull(HandRay.compute(hand(k), null))
        // Palm normal (-Y of PALM) toward +Z, back toward the user: rotate -90 degrees about X turns -Y into +Z.
        assertNull(HandRay.compute(hand(k, palm = Quat.axisAngle(Vec3.RIGHT, (-Math.PI / 2).toFloat())), head))
        // Palm up: rotate 180 degrees about Z.
        assertNull(HandRay.compute(hand(k, palm = Quat.axisAngle(Vec3.FORWARD, Math.PI.toFloat())), head))
        assertNotNull(HandRay.compute(hand(k), head))
        // Checks off: the palm toward the user still points.
        val off = HandRayConfig(palmTowardHeadMax = -1f, palmUpMax = -1f)
        assertNotNull(HandRay.compute(hand(k, palm = Quat.axisAngle(Vec3.RIGHT, (-Math.PI / 2).toFloat())), head, off))
    }

    @Test fun smoothingFollowsWithItsHalfLifeAndRestartsAfterLoss() {
        val r = HandRay(HandRayConfig(smoothingHalfLifeMs = 100))
        val a = Vec3(0.15f, 1.35f, -0.4f); val b = Vec3(0.25f, 1.35f, -0.4f)
        near(a, r.update(hand(a), head, 0)!!.origin)
        val half = r.update(hand(b), head, 100)!!
        near(a + (b - a) * 0.5f, half.origin)
        assertEquals(1f, half.direction.length, 1e-4f)
        var t = 100L
        repeat(20) { t += 100; r.update(hand(b), head, t) }
        near(b, r.ray!!.origin, 1e-3f)
        assertNull(r.update(null, head, t + 10)); assertNull(r.ray)
        near(a, r.update(hand(a), head, t + 20)!!.origin) // no smoothing from the stale ray
    }

    @Test fun zeroHalfLifeIsUnsmoothed() {
        val r = HandRay(HandRayConfig(smoothingHalfLifeMs = 0))
        r.update(hand(Vec3(0.15f, 1.35f, -0.4f)), head, 0)
        val b = Vec3(0.3f, 1.3f, -0.5f)
        near(b, r.update(hand(b), head, 16)!!.origin)
    }
}
