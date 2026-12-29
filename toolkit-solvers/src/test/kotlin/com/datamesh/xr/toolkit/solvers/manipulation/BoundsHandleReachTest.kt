// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The far reach of [BoundsControl]'s handles as an angle ([BoundsControl.farRadiusDeg]): the sample's vice (17 x 12 x
 * 9 cm) at 1 m and 1.5 m, a ray 2 degrees off a corner, and the system's pointer pressing there.
 */
class BoundsHandleReachTest {
    private val half = Vec3(0.085f, 0.06f, 0.045f)
    private val origin = Vec3(0f, 1.4f, 0f)
    private val upright = ManipulationConstraints(keepUpright = true)

    private fun box(distanceM: Float) = OrientedBox(Pose3(origin + Vec3(0f, 0f, -distanceM)), half)

    /** The front top right corner of [box]. */
    private fun corner(box: OrientedBox) = box.pose.position + Vec3(half.x, half.y, half.z)

    /** A ray from [origin] at [target], turned [deg] degrees outward (up and to the right, away from the box). */
    private fun rayOff(target: Vec3, deg: Float): Ray3 {
        val d = (target - origin).normalized()
        val outward = (Vec3(1f, 1f, 0f) - d * (Vec3(1f, 1f, 0f) dot d)).normalized()
        val axis = (d cross outward).normalized()
        return Ray3(origin, Quat.axisAngle(axis, Math.toRadians(deg.toDouble()).toFloat()).rotate(d).normalized())
    }

    private fun control(deg: Float) = BoundsControl().also { it.visible = true; it.farRadiusDeg = deg }

    @Test fun aRayTwoDegreesOffACornerGrabsItAtOneAndOneAndAHalfMetres() {
        for (distance in listOf(1f, 1.5f)) {
            val b = box(distance)
            val ray = rayOff(corner(b), 2f)
            val hit = control(2.5f).hitTest(b, ray, upright)
            assertNotNull("at $distance m", hit)
            assertEquals("at $distance m the corner", BoundsHandleKind.SCALE, hit!!.first.kind)
            assertTrue("the front top right corner", hit.first.position.distanceTo(corner(b)) < 1e-4f)
        }
    }

    @Test fun withoutTheAngleTheSameRayMissesAtOneAndAHalfMetres() {
        val b = box(1.5f)
        assertNull(control(0f).hitTest(b, rayOff(corner(b), 2f), upright))
        // 0 (the default) is the reach in metres alone, as before.
        assertEquals(BoundsControl().farRadius(b), BoundsControl().farRadius(b, 1.5f), 0f)
    }

    @Test fun theMiddleOfAFaceStaysTheObjects() {
        for (distance in listOf(1f, 1.5f, 3f)) {
            val b = box(distance)
            val front = b.pose.position + Vec3(0f, 0f, half.z)
            assertNull("at $distance m", control(2.5f).hitTest(b, Ray3(origin, (front - origin).normalized()), upright))
            // Its reach never passes MaxAngularReachFraction of the middle side (12 cm).
            assertTrue(control(10f).farRadius(b, distance) <= 0.12f * BoundsControl.MaxAngularReachFraction + 1e-5f)
        }
    }

    @Test fun theNearerHandleWinsBetweenACornerAndAnEdge() {
        val b = box(1f)
        val c = control(2.5f)
        val edge = b.pose.position + Vec3(half.x, 0f, half.z) // the front right vertical edge's middle
        val nearCorner = corner(b) + (edge - corner(b)) * 0.3f
        val nearEdge = corner(b) + (edge - corner(b)) * 0.7f
        assertEquals(BoundsHandleKind.SCALE, c.hitTest(b, Ray3(origin, (nearCorner - origin).normalized()), upright)!!.first.kind)
        assertEquals(BoundsHandleKind.ROTATE, c.hitTest(b, Ray3(origin, (nearEdge - origin).normalized()), upright)!!.first.kind)
    }

    /** A manipulator on the vice [distanceM] away with its handles shown and the system's pointer attached. */
    private fun adjusting(distanceM: Float): Pair<ObjectManipulator, SystemRayInput> {
        val input = SystemRayInput().also { it.activate() }
        val m = ObjectManipulator(ManipulationTransform(box(distanceM).pose), half).also {
            it.systemRay = input
            it.bounds = control(2.5f)
            it.config = it.config.copy(constraints = upright)
        }
        return m to input
    }

    @Test fun aSystemPressTwoDegreesOffACornerDragsThatHandle() {
        for (distance in listOf(1f, 1.5f)) {
            val (m, input) = adjusting(distance)
            val ray = rayOff(corner(box(distance)), 2f)
            input.onEvent(HandSide.RIGHT, SystemRayAction.HOVER_ENTER, ray.origin, ray.direction, 10L)
            val hover = m.update(HandsFrame(head = HeadPose.DEFAULT, timeMs = 16L))
            assertEquals("the handle it would take is shown at $distance m", BoundsHandleKind.SCALE, hover.hoveredHandle?.kind)
            input.onEvent(HandSide.RIGHT, SystemRayAction.DOWN, ray.origin, ray.direction, 20L)
            val s = m.update(HandsFrame(head = HeadPose.DEFAULT, timeMs = 32L))
            assertEquals("at $distance m", ManipulationPhase.HANDLE, s.phase)
            assertEquals(hover.hoveredHandle?.index, s.handle?.index)
        }
    }

    @Test fun aSystemPressAwayFromTheHandlesGrabsTheBody() {
        val (m, input) = adjusting(1.5f)
        val front = box(1.5f).pose.position + Vec3(0f, 0f, half.z)
        val d = (front - origin).normalized()
        input.onEvent(HandSide.RIGHT, SystemRayAction.DOWN, origin, d, 10L)
        assertEquals(ManipulationPhase.FAR, m.update(HandsFrame(head = HeadPose.DEFAULT, timeMs = 16L)).phase)
        // Also a press in a padded hit area beside the box, beyond every handle's reach: still the body.
        val (n, padded) = adjusting(1.5f)
        val beside = box(1.5f).pose.position + Vec3(0f, -half.y - 0.03f, half.z)
        padded.onEvent(HandSide.RIGHT, SystemRayAction.DOWN, origin, (beside - origin).normalized(), 10L)
        assertEquals(ManipulationPhase.FAR, n.update(HandsFrame(head = HeadPose.DEFAULT, timeMs = 16L)).phase)
    }
}
