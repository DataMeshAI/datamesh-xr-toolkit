// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandRay
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The manipulator's grab rules over hand frames, on a virtual clock. */
class ObjectManipulatorTest {
    private val centre = Vec3(0.1f, 1.3f, -0.45f)
    private val half = Vec3(0.05f, 0.05f, 0.05f)
    private var now = 0L

    private fun manipulator() = ObjectManipulator(ManipulationTransform(Pose3(centre)), half)

    private fun ObjectManipulator.feed(left: HandFrame? = null, right: HandFrame? = null): ManipulationState {
        now += 100
        return update(HandsFrame(left, right, HeadPose.DEFAULT, now))
    }

    private fun right(at: Vec3, pinching: Boolean) = testHand(HandSide.RIGHT, at, pinching)
    private fun left(at: Vec3, pinching: Boolean) = testHand(HandSide.LEFT, at, pinching)

    @Test fun nearPinchGrabsMovesAndLetsGo() {
        val m = manipulator()
        val side = centre + Vec3(0.06f, 0f, 0f)
        assertEquals(setOf(HandSide.RIGHT), m.feed(right = right(side, false)).hovered)
        val grabbed = m.feed(right = right(side, true))
        assertEquals(ManipulationPhase.NEAR, grabbed.phase)
        assertTrue(grabbed.started)
        val moved = m.feed(right = right(side + Vec3(0.1f, 0.05f, 0f), true))
        assertVec(centre + Vec3(0.1f, 0.05f, 0f), moved.transform.pose.position)
        val released = m.feed(right = right(side + Vec3(0.1f, 0.05f, 0f), false))
        assertEquals(ManipulationPhase.IDLE, released.phase)
        assertTrue(released.ended)
        m.feed(right = right(side + Vec3(0.3f, 0f, 0f), false))
        assertVec(centre + Vec3(0.1f, 0.05f, 0f), m.transform.pose.position)
    }

    @Test fun aPinchStartedElsewhereNeverGrabs() {
        val m = manipulator()
        val away = centre + Vec3(0.3f, 0f, 0.2f)
        m.feed(right = right(away, false))
        m.feed(right = right(away, true))
        val onIt = m.feed(right = right(centre + Vec3(0.06f, 0f, 0f), true))
        assertEquals(ManipulationPhase.IDLE, onIt.phase)
        m.feed(right = right(centre + Vec3(0.2f, 0f, 0f), true))
        assertVec(centre, m.transform.pose.position)
    }

    @Test fun farPinchSlidesAlongTheRayAndPullsIn() {
        val handAt = Vec3(0.2f, 1.3f, -0.3f)
        val ray = HandRay.compute(right(handAt, false), HeadPose.DEFAULT)!!
        val target = ray.at(1.5f)
        val m = ObjectManipulator(ManipulationTransform(Pose3(target)), Vec3(0.1f, 0.1f, 0.1f))
        val hover = m.feed(right = right(handAt, false))
        assertTrue(HandSide.RIGHT in hover.hovered)
        assertTrue(HandSide.RIGHT in hover.rayHits)
        assertEquals(ManipulationPhase.FAR, m.feed(right = right(handAt, true)).phase)
        // Pulling the hand 5 cm toward the eye brings the object nearer (2x gain by default).
        val eye = HeadPose.DEFAULT.position
        val pulled = handAt + (eye - handAt).normalized() * 0.05f
        val s = m.feed(right = right(pulled, true))
        assertEquals(ManipulationPhase.FAR, s.phase)
        assertTrue(s.transform.pose.position.distanceTo(eye) < target.distanceTo(eye) - 0.05f)
    }

    @Test fun farGrabCanBeSwitchedOff() {
        val handAt = Vec3(0.2f, 1.3f, -0.3f)
        val ray = HandRay.compute(right(handAt, false), HeadPose.DEFAULT)!!
        val m = ObjectManipulator(ManipulationTransform(Pose3(ray.at(1.5f))), Vec3(0.1f, 0.1f, 0.1f),
            ObjectManipulatorConfig(farGrab = false))
        m.feed(right = right(handAt, false))
        assertEquals(ManipulationPhase.IDLE, m.feed(right = right(handAt, true)).phase)
    }

    @Test fun twoHandsScaleAndOneHandCarriesOn() {
        val m = manipulator()
        val l0 = centre - Vec3(0.06f, 0f, 0f); val r0 = centre + Vec3(0.06f, 0f, 0f)
        m.feed(left(l0, false), right(r0, false))
        assertEquals(ManipulationPhase.NEAR, m.feed(left(l0, false), right(r0, true)).phase)
        assertEquals(ManipulationPhase.TWO_HANDED, m.feed(left(l0, true), right(r0, true)).phase)
        val l1 = centre - Vec3(0.12f, 0f, 0f); val r1 = centre + Vec3(0.12f, 0f, 0f)
        val spread = m.feed(left(l1, true), right(r1, true))
        assertEquals(2f, spread.transform.scale, 1e-3f)
        assertVec(centre, spread.transform.pose.position)
        // The left hand lets go: the right carries on from where the object is, without a jump.
        val one = m.feed(left(l1, false), right(r1, true))
        assertEquals(ManipulationPhase.NEAR, one.phase)
        assertVec(centre, one.transform.pose.position)
        assertEquals(2f, m.feed(left(l1, false), right(r1 + Vec3(0f, 0.1f, 0f), true)).transform.scale, 1e-3f)
        assertVec(centre + Vec3(0f, 0.1f, 0f), m.transform.pose.position)
    }

    @Test fun losingTheHandLetsGo() {
        val m = manipulator()
        val side = centre + Vec3(0.06f, 0f, 0f)
        m.feed(right = right(side, false))
        m.feed(right = right(side, true))
        val lost = m.feed(right = right(side, true).copy(tracked = false))
        assertEquals(ManipulationPhase.IDLE, lost.phase)
        assertTrue(lost.ended)
    }

    @Test fun visibleHandlesAreDraggedInsteadOfTheObject() {
        val m = manipulator()
        val bounds = BoundsControl()
        m.bounds = bounds
        val corner = m.box.corners[7]
        // Hidden handles: a pinch at the corner grabs the object.
        m.feed(right = right(corner, false))
        assertEquals(ManipulationPhase.NEAR, m.feed(right = right(corner, true)).phase)
        m.feed(right = right(corner, false))
        bounds.visible = true
        assertEquals(7, m.feed(right = right(corner, false)).hoveredHandle?.index)
        val s = m.feed(right = right(corner, true))
        assertEquals(ManipulationPhase.HANDLE, s.phase)
        assertEquals(7, s.handle?.index)
        // The other hand cannot grab the object during a handle drag.
        val other = centre - Vec3(0.06f, 0f, 0f)
        m.feed(left(other, false), right(corner, true))
        m.feed(left(other, true), right(corner, true))
        val scaled = m.feed(left(other, true), right(centre + (corner - centre) * 1.5f, true))
        assertEquals(ManipulationPhase.HANDLE, scaled.phase)
        assertEquals(1.5f, scaled.transform.scale, 1e-3f)
        assertVec(centre, scaled.transform.pose.position)
        val done = m.feed(left(other, false), right(corner, false))
        assertEquals(ManipulationPhase.IDLE, done.phase)
        assertNull(bounds.active)
    }

    @Test fun settingTheTransformMovesTheObject() {
        val m = manipulator()
        m.transform = ManipulationTransform(Pose3(Vec3(1f, 1f, -1f)), 1.5f)
        val s = m.feed()
        assertVec(Vec3(1f, 1f, -1f), s.bounds.centre)
        assertVec(half * 1.5f, s.bounds.halfExtents)
        assertFalse(s.started)
    }
}
