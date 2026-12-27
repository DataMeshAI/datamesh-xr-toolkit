// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Directional indicator: out of view with hysteresis, edge position, arrow rotation, head roll, behind. */
class DirectionalIndicatorTest {
    private val eye = Vec3(0f, 1.6f, 0f)
    private val head = Pose3(eye, Quat.IDENTITY)

    /** A point 2 m away, [yawDeg] left of ahead (negative = right) and [pitchDeg] up. */
    private fun dir(yawDeg: Float, pitchDeg: Float = 0f): Vec3 {
        val y = CardPlacement.rad(yawDeg); val p = CardPlacement.rad(pitchDeg)
        return eye + Vec3(-sin(y) * cos(p), sin(p), -cos(y) * cos(p)) * 2f
    }

    @Test fun targetAheadIsInView() {
        val s = DirectionalIndicator().update(head, dir(0f))
        assertFalse(s.outOfView)
        assertEquals(0f, s.offset.yaw, 1e-3f)
    }

    @Test fun targetToTheRightPutsTheArrowOnTheRightEdgePointingRight() {
        val s = DirectionalIndicator().update(head, dir(-60f))
        assertTrue(s.outOfView)
        assertEquals(0.9f, s.x, 1e-4f)
        assertEquals(0f, s.y, 1e-4f)
        assertEquals(0f, s.rotationDeg, 1e-3f)
    }

    @Test fun targetToTheLeftPointsLeft() {
        val s = DirectionalIndicator().update(head, dir(60f))
        assertEquals(-0.9f, s.x, 1e-4f)
        assertEquals(180f, kotlin.math.abs(s.rotationDeg), 1e-3f)
    }

    @Test fun targetAbovePutsTheArrowOnTheTopEdgePointingUp() {
        val s = DirectionalIndicator().update(head, dir(0f, 45f))
        assertTrue(s.outOfView)
        assertEquals(0f, s.x, 1e-4f)
        assertEquals(0.9f, s.y, 1e-4f)
        assertEquals(90f, s.rotationDeg, 1e-3f)
    }

    @Test fun diagonalTargetsMeetTheCornerSide() {
        // Down-right, more down than the vertical limit allows relative to the horizontal one.
        val s = DirectionalIndicator().update(head, dir(-35f, -40f))
        assertTrue(s.outOfView)
        assertEquals(-0.9f, s.y, 1e-4f)
        assertTrue(s.x > 0f && s.x < 0.9f)
        assertTrue(s.rotationDeg < 0f && s.rotationDeg > -90f)
    }

    @Test fun hysteresisHoldsTheArrowNearTheEdge() {
        val ind = DirectionalIndicator(DirectionalIndicatorConfig(halfFovHorizontalDeg = 30f, hysteresisDeg = 3f))
        assertFalse(ind.update(head, dir(-29f)).outOfView)
        assertTrue(ind.update(head, dir(-31f)).outOfView)
        assertTrue(ind.update(head, dir(-28f)).outOfView) // inside the limit, not past the hysteresis
        assertFalse(ind.update(head, dir(-26f)).outOfView)
        assertFalse(ind.update(head, dir(-29f)).outOfView)
    }

    @Test fun headRollIsInTheHeadFrame() {
        // The head rolled 90 degrees about +Z: its right points up, so a target to the world's right is below its gaze.
        val rolled = Pose3(eye, Quat.axisAngle(Vec3(0f, 0f, 1f), CardPlacement.rad(90f)))
        val s = DirectionalIndicator().update(rolled, dir(-60f))
        assertTrue(s.outOfView)
        assertEquals(0f, s.x, 1e-3f)
        assertEquals(-0.9f, s.y, 1e-3f)
    }

    @Test fun targetBehindKeepsItsSideThroughJitter() {
        val ind = DirectionalIndicator()
        // It went round the right side...
        assertTrue(ind.update(head, dir(-120f)).x > 0f)
        assertTrue(ind.update(head, dir(-170f)).x > 0f)
        // ...then jitters across 180 degrees: the arrow stays on the right.
        for (yaw in listOf(179f, -179f, 178f, -178.5f, 179.5f)) {
            val s = ind.update(head, dir(yaw))
            assertTrue("yaw $yaw", s.x > 0f)
            assertTrue(s.outOfView)
        }
        // Coming round the left side switches it.
        assertTrue(ind.update(head, dir(140f)).x < 0f)
    }

    @Test fun targetStraightBehindWithNoHistoryStillGetsASide() {
        val s = DirectionalIndicator().update(head, dir(180f))
        assertTrue(s.outOfView)
        assertEquals(0.9f, kotlin.math.max(kotlin.math.abs(s.x), kotlin.math.abs(s.y)), 1e-4f)
    }

    @Test fun edgeInsetZeroIsOnTheEdge() {
        val s = DirectionalIndicator.edge(CardPlacement.Offset(-90f, 0f), true, DirectionalIndicatorConfig(edgeInset = 0f))
        assertEquals(1f, s.x, 1e-5f)
    }

    @Test fun resetForgetsHysteresis() {
        val ind = DirectionalIndicator()
        ind.update(head, dir(-31f))
        ind.reset()
        assertFalse(ind.update(head, dir(-28.5f)).outOfView)
    }
}
