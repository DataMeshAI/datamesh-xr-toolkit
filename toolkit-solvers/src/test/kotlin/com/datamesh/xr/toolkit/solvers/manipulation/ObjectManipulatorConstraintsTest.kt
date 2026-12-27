// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandRay
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandShape
import com.datamesh.xr.toolkit.input.HandShapeModel
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** [ObjectManipulator.transformConstraints] over grab sequences of [HandShapeModel] hands, on a virtual clock. */
class ObjectManipulatorConstraintsTest {
    private val centre = Vec3(0f, 1.3f, -0.45f)
    private val half = Vec3(0.05f, 0.05f, 0.05f)
    private var now = 0L

    /** Records what the manipulator calls. */
    private class Spy : TransformConstraint {
        val starts = mutableListOf<Pair<ManipulationPhase, ManipulationTransform>>()
        val phases = mutableListOf<ManipulationPhase>()
        override fun start(start: ManipulationTransform, context: ConstraintContext) { starts += context.phase to start }
        override fun apply(proposed: ManipulationTransform, context: ConstraintContext): ManipulationTransform {
            phases += context.phase
            return proposed
        }
    }

    /** A model hand, thumb up and fingers ahead, with its pinch point at [at]. */
    private fun hand(side: HandSide, at: Vec3, pinching: Boolean): HandFrame {
        val shape = if (pinching) HandShape.PINCHING else HandShape.AIMING
        val rotation = Quat.axisAngle(Vec3(0f, 0f, 1f), deg(if (side == HandSide.RIGHT) -90f else 90f))
        val local = HandShapeModel.local(side, HandShape.PINCHING)
        val pinchLocal = (local.getValue(HandJoint.THUMB_TIP).position + local.getValue(HandJoint.INDEX_TIP).position) * 0.5f
        val palm = Pose3(at - rotation.rotate(pinchLocal), rotation)
        return HandFrame(side, true, HandShapeModel.joints(side, palm, shape))
    }

    private fun ObjectManipulator.feed(left: HandFrame? = null, right: HandFrame? = null, head: Pose3 = HeadPose.DEFAULT): ManipulationState {
        now += 50
        return update(HandsFrame(left, right, head, now))
    }

    private val rightGrip = centre + Vec3(0.06f, 0f, 0f)
    private val leftGrip = centre - Vec3(0.06f, 0f, 0f)

    @Test fun moveAxesHoldsTheHeightThroughANearGrab() {
        val m = ObjectManipulator(ManipulationTransform(Pose3(centre)), half)
        m.transformConstraints = listOf(TransformConstraints.moveAxes(x = true, y = false, z = true))
        m.feed(right = hand(HandSide.RIGHT, rightGrip, false))
        assertEquals(ManipulationPhase.NEAR, m.feed(right = hand(HandSide.RIGHT, rightGrip, true)).phase)
        val s = m.feed(right = hand(HandSide.RIGHT, rightGrip + Vec3(0.1f, 0.08f, -0.05f), true))
        assertEquals(ManipulationPhase.NEAR, s.phase)
        assertVec(centre + Vec3(0.1f, 0f, -0.05f), s.transform.pose.position, 5e-3f)
    }

    @Test fun noConstraintsIsTodaysBehaviour() {
        val plain = ObjectManipulator(ManipulationTransform(Pose3(centre)), half)
        val empty = ObjectManipulator(ManipulationTransform(Pose3(centre)), half).also { it.transformConstraints = emptyList() }
        val path = listOf(rightGrip, rightGrip, rightGrip + Vec3(0.05f, 0.04f, 0f), rightGrip + Vec3(0.1f, 0.08f, -0.05f))
        path.forEachIndexed { i, p ->
            val a = plain.feed(right = hand(HandSide.RIGHT, p, i > 0))
            now -= 50
            val b = empty.feed(right = hand(HandSide.RIGHT, p, i > 0))
            assertEquals(a, b)
        }
    }

    @Test fun startRunsOnEachGrabChangeAndApplyInEveryHeldPhase() {
        val spy = Spy()
        val m = ObjectManipulator(ManipulationTransform(Pose3(centre)), half)
        m.transformConstraints = listOf(spy)
        m.feed(right = hand(HandSide.RIGHT, rightGrip, false), left = hand(HandSide.LEFT, leftGrip, false))
        assertTrue(spy.starts.isEmpty())
        assertTrue(spy.phases.isEmpty()) // idle: never applied
        // Right grabs near.
        m.feed(right = hand(HandSide.RIGHT, rightGrip, true), left = hand(HandSide.LEFT, leftGrip, false))
        assertEquals(listOf(ManipulationPhase.NEAR), spy.starts.map { it.first })
        // Left joins: a re-start, two-handed.
        val two = m.feed(right = hand(HandSide.RIGHT, rightGrip, true), left = hand(HandSide.LEFT, leftGrip, true))
        assertEquals(ManipulationPhase.TWO_HANDED, two.phase)
        assertEquals(ManipulationPhase.TWO_HANDED, spy.starts.last().first)
        // Left lets go: a re-start with the right hand alone.
        m.feed(right = hand(HandSide.RIGHT, rightGrip + Vec3(0.02f, 0f, 0f), true), left = hand(HandSide.LEFT, leftGrip, false))
        assertEquals(listOf(ManipulationPhase.NEAR, ManipulationPhase.TWO_HANDED, ManipulationPhase.NEAR), spy.starts.map { it.first })
        // Set from code mid-grab: a re-start from the new transform, which is kept as it is.
        val moved = ManipulationTransform(Pose3(centre + Vec3(0f, 0.2f, 0f)), 1f)
        m.transform = moved
        assertEquals(moved, spy.starts.last().second)
        assertEquals(moved, m.transform)
        // Replacing the list mid-grab starts the new one.
        val second = Spy()
        m.transformConstraints = listOf(second)
        assertEquals(1, second.starts.size)
        // Full release: no start, no apply.
        val startsBefore = second.starts.size
        val appliesBefore = second.phases.size
        m.feed(right = hand(HandSide.RIGHT, rightGrip, false))
        assertEquals(startsBefore, second.starts.size)
        assertEquals(appliesBefore, second.phases.size)
        assertEquals(listOf(ManipulationPhase.NEAR, ManipulationPhase.TWO_HANDED, ManipulationPhase.NEAR), spy.phases)
    }

    @Test fun fixedDistanceHoldsAsTheWearerStepsBack() {
        val m = ObjectManipulator(ManipulationTransform(Pose3(centre)), half)
        val fixed = TransformConstraints.fixedDistance()
        m.transformConstraints = listOf(fixed)
        m.feed(right = hand(HandSide.RIGHT, rightGrip, false))
        m.feed(right = hand(HandSide.RIGHT, rightGrip, true))
        val d0 = centre.distanceTo(HeadPose.DEFAULT.position)
        // The wearer steps back 30 cm while holding it: it comes along, at the same distance.
        val stepped = Pose3(HeadPose.DEFAULT.position + Vec3(0f, 0f, 0.3f), HeadPose.DEFAULT.rotation)
        val s = m.feed(right = hand(HandSide.RIGHT, rightGrip + Vec3(0f, 0f, 0.1f), true), head = stepped)
        assertEquals(d0, s.transform.pose.position.distanceTo(stepped.position), 1e-3f)
    }

    @Test fun constraintsApplyToFarGrabs() {
        val handAt = Vec3(0.2f, 1.3f, -0.3f)
        val target = HandRay.compute(hand(HandSide.RIGHT, handAt, false), HeadPose.DEFAULT)!!.at(1.5f)
        val m = ObjectManipulator(ManipulationTransform(Pose3(target)), Vec3(0.1f, 0.1f, 0.1f))
        val spy = Spy()
        m.transformConstraints = listOf(spy, TransformConstraints.moveAxes(x = true, y = false, z = true))
        m.feed(right = hand(HandSide.RIGHT, handAt, false))
        assertEquals(ManipulationPhase.FAR, m.feed(right = hand(HandSide.RIGHT, handAt, true)).phase)
        assertEquals(ManipulationPhase.FAR, spy.starts.single().first)
        // Sweep the ray up and to the left: the object slides along, but keeps its height.
        val s = m.feed(right = hand(HandSide.RIGHT, handAt + Vec3(-0.05f, 0.06f, 0f), true))
        assertEquals(ManipulationPhase.FAR, s.phase)
        assertEquals(ManipulationPhase.FAR, spy.phases.last())
        assertEquals(target.y, s.transform.pose.position.y, 1e-4f)
        assertTrue(s.transform.pose.position.distanceTo(target) > 0.02f)
    }

    @Test fun constraintsApplyToHandleDrags() {
        val m = ObjectManipulator(ManipulationTransform(Pose3(centre)), half)
        val spy = Spy()
        m.bounds = BoundsControl().also { it.visible = true }
        m.transformConstraints = listOf(spy, TransformConstraints.onlyIn(setOf(ManipulationPhase.HANDLE), TransformConstraints.fixedRotationToWorld()))
        val corner = m.bounds!!.handles(m.box).first { it.kind == BoundsHandleKind.SCALE && it.index == 7 }
        m.feed(right = hand(HandSide.RIGHT, corner.position, false))
        assertEquals(ManipulationPhase.HANDLE, m.feed(right = hand(HandSide.RIGHT, corner.position, true)).phase)
        assertEquals(ManipulationPhase.HANDLE, spy.starts.single().first)
        val s = m.feed(right = hand(HandSide.RIGHT, centre + (corner.position - centre) * 1.5f, true))
        assertEquals(ManipulationPhase.HANDLE, spy.phases.last())
        assertTrue(s.transform.scale > 1.2f)
    }
}
