// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Each built-in constraint as a pure function of the start transform, the proposed transform and the eye. */
class TransformConstraintsTest {
    private val eye = Pose3(Vec3(0f, 1.6f, 0f))
    private val near = ConstraintContext(eye, ManipulationPhase.NEAR)
    private val start = ManipulationTransform(Pose3(Vec3(0.1f, 1.3f, -0.5f), Quat.axisAngle(Vec3.UP, deg(-20f))), 1.5f)

    private fun TransformConstraint.run(proposed: ManipulationTransform, context: ConstraintContext = near): ManipulationTransform {
        start(start, near)
        return apply(proposed, context)
    }

    private fun moved(by: Vec3, turn: Quat = Quat.IDENTITY, scale: Float = 1.5f) =
        ManipulationTransform(Pose3(start.pose.position + by, turn * start.pose.rotation), scale)

    @Test fun moveAxesKeepsLockedWorldAxesAtTheirStartValues() {
        val turn = Quat.axisAngle(Vec3.RIGHT, deg(30f))
        val out = TransformConstraints.moveAxes(x = true, y = false, z = true).run(moved(Vec3(0.2f, 0.15f, -0.1f), turn, 2f))
        assertVec(Vec3(0.3f, 1.3f, -0.6f), out.pose.position)
        assertSameRotation(turn * start.pose.rotation, out.pose.rotation)
        assertEquals(2f, out.scale, 0f)
    }

    @Test fun moveAxesInLocalSpaceUsesTheObjectsAxesAtTheStart() {
        // Only along the object's own x axis (turned -20 degrees about +Y at the start).
        val c = TransformConstraints.moveAxes(x = true, y = false, z = false, space = ConstraintSpace.LOCAL)
        val axis = start.pose.right
        val out = c.run(moved(axis * 0.2f + Vec3(0f, 0.1f, 0f) + (axis cross Vec3.UP) * 0.05f))
        assertVec(start.pose.position + axis * 0.2f, out.pose.position)
    }

    @Test fun moveAxesWithEveryAxisAllowedReturnsTheProposedTransform() {
        val p = moved(Vec3(0.1f, 0.1f, 0.1f))
        assertSame(p, TransformConstraints.moveAxes(x = true, y = true, z = true).run(p))
    }

    @Test fun rotationAxesYOnlyMatchesKeepUpright() {
        val upright = ManipulationConstraints(keepUpright = true)
        val turns = listOf(
            Quat.axisAngle(Vec3.UP, deg(40f)),
            Quat.axisAngle(Vec3.UP, deg(-70f)) * Quat.axisAngle(Vec3.RIGHT, deg(25f)),
            Quat.axisAngle(Vec3(1f, 2f, 0.5f), deg(60f)),
            Quat.axisAngle(Vec3.RIGHT, deg(89.5f)), // forward nearly vertical: both fall back to the right axis
        )
        for (turn in turns) {
            val out = TransformConstraints.rotationAxes(x = false, y = true, z = false).run(moved(Vec3.ZERO, turn))
            val expected = ManipulationMath.constrain(turn, upright) * start.pose.rotation
            assertSameRotation(expected, out.pose.rotation, 1e-4f)
        }
    }

    @Test fun rotationAxesKeepsOnlyTheAllowedAxis() {
        val pitch = deg(30f)
        val turn = Quat.axisAngle(Vec3.RIGHT, pitch) * Quat.axisAngle(Vec3.UP, deg(50f))
        val noTurn = TransformConstraints.rotationAxes(x = false, y = false, z = false).run(moved(Vec3.ZERO, turn))
        assertSameRotation(start.pose.rotation, noTurn.pose.rotation)
        // About x alone: a pure pitch passes through unchanged; a pure yaw is removed.
        val xOnly = { q: Quat -> TransformConstraints.rotationAxes(x = true, y = false, z = false).run(moved(Vec3.ZERO, q)).pose.rotation }
        assertSameRotation(Quat.axisAngle(Vec3.RIGHT, pitch) * start.pose.rotation, xOnly(Quat.axisAngle(Vec3.RIGHT, pitch)))
        assertSameRotation(start.pose.rotation, xOnly(Quat.axisAngle(Vec3.UP, deg(50f))))
        // Roll alone.
        val zOnly = TransformConstraints.rotationAxes(x = false, y = false, z = true).run(moved(Vec3.ZERO, Quat.axisAngle(Vec3.FORWARD, deg(35f))))
        assertSameRotation(Quat.axisAngle(Vec3.FORWARD, deg(35f)) * start.pose.rotation, zOnly.pose.rotation)
    }

    @Test fun rotationAxesWithTwoAllowedRemovesTheTwistAboutTheLockedOne() {
        // No yaw: a pure yaw disappears, a pure pitch or roll stays.
        val c = { q: Quat -> TransformConstraints.rotationAxes(x = true, y = false, z = true).run(moved(Vec3.ZERO, q)).pose.rotation }
        assertSameRotation(start.pose.rotation, c(Quat.axisAngle(Vec3.UP, deg(45f))))
        assertSameRotation(Quat.axisAngle(Vec3.RIGHT, deg(30f)) * start.pose.rotation, c(Quat.axisAngle(Vec3.RIGHT, deg(30f))))
        assertSameRotation(Quat.axisAngle(Vec3.FORWARD, deg(20f)) * start.pose.rotation, c(Quat.axisAngle(Vec3.FORWARD, deg(20f))))
        // A mix: the result has no twist about +Y left.
        val out = c(Quat.axisAngle(Vec3.UP, deg(60f)) * Quat.axisAngle(Vec3.RIGHT, deg(20f)))
        val turn = out * start.pose.rotation.inverse()
        assertEquals(0f, ConstraintMath.twist(turn, Vec3.UP).y, 1e-4f)
    }

    @Test fun faceUserTurnsTheFaceTowardTheEye() {
        val at = Vec3(0.4f, 1.2f, -0.6f)
        val p = ManipulationTransform(Pose3(at, Quat.axisAngle(Vec3.RIGHT, deg(40f))), 1f)
        val upright = TransformConstraints.faceUser().run(p)
        val face = upright.pose.rotation.rotate(Vec3(0f, 0f, 1f))
        val toEye = Vec3(eye.position.x - at.x, 0f, eye.position.z - at.z).normalized()
        assertVec(toEye, face)
        assertVec(Vec3.UP, upright.pose.rotation.rotate(Vec3.UP))
        assertVec(at, upright.pose.position)
        val full = TransformConstraints.faceUser(yawOnly = false).run(p)
        assertVec((eye.position - at).normalized(), full.pose.rotation.rotate(Vec3(0f, 0f, 1f)))
        val back = TransformConstraints.faceUser(back = true).run(p)
        assertVec(-toEye, back.pose.rotation.rotate(Vec3(0f, 0f, 1f)))
    }

    @Test fun faceUserAtTheEyeKeepsTheRotation() {
        val p = ManipulationTransform(Pose3(eye.position, Quat.axisAngle(Vec3.UP, deg(10f))), 1f)
        assertSame(p, TransformConstraints.faceUser().run(p))
    }

    @Test fun fixedDistanceHoldsAfterTheHeadMoves() {
        val c = TransformConstraints.fixedDistance()
        val d0 = start.pose.position.distanceTo(eye.position)
        c.start(start, near)
        val walked = Pose3(Vec3(0.3f, 1.6f, 0.4f), Quat.axisAngle(Vec3.UP, deg(30f)))
        val proposed = moved(Vec3(0.2f, 0.1f, -0.3f))
        val out = c.apply(proposed, ConstraintContext(walked, ManipulationPhase.NEAR))
        assertEquals(d0, out.pose.position.distanceTo(walked.position), 1e-4f)
        // Along the line from the eye through the proposed position.
        val dir = (proposed.pose.position - walked.position).normalized()
        assertVec(walked.position + dir * d0, out.pose.position)
        assertSameRotation(proposed.pose.rotation, out.pose.rotation)
        // At the eye: placed straight ahead.
        val atEye = c.apply(ManipulationTransform(Pose3(walked.position), 1f), ConstraintContext(walked, ManipulationPhase.NEAR))
        assertVec(walked.position + walked.forward * d0, atEye.pose.position)
    }

    @Test fun fixedRotationToUserTurnsWithTheHead() {
        val c = TransformConstraints.fixedRotationToUser()
        c.start(start, near)
        val turned = Pose3(eye.position, Quat.axisAngle(Vec3.UP, deg(45f)))
        val out = c.apply(moved(Vec3(0.1f, 0f, 0f), Quat.axisAngle(Vec3.RIGHT, deg(30f))), ConstraintContext(turned, ManipulationPhase.FAR))
        assertSameRotation(Quat.axisAngle(Vec3.UP, deg(45f)) * start.pose.rotation, out.pose.rotation)
        assertVec(start.pose.position + Vec3(0.1f, 0f, 0f), out.pose.position)
    }

    @Test fun fixedRotationToWorldKeepsTheStartRotation() {
        val out = TransformConstraints.fixedRotationToWorld().run(moved(Vec3(0f, 0.1f, 0f), Quat.axisAngle(Vec3.UP, deg(90f)), 2f))
        assertSameRotation(start.pose.rotation, out.pose.rotation)
        assertEquals(2f, out.scale, 0f)
    }

    @Test fun withoutStartTheFirstTransformIsTheStart() {
        val c = TransformConstraints.fixedRotationToWorld()
        val first = c.apply(start, near)
        assertSameRotation(start.pose.rotation, first.pose.rotation)
        val later = c.apply(moved(Vec3.ZERO, Quat.axisAngle(Vec3.UP, deg(90f))), near)
        assertSameRotation(start.pose.rotation, later.pose.rotation)
    }

    @Test fun onlyInAppliesInItsPhasesAndAlwaysStarts() {
        val c = TransformConstraints.onlyIn(setOf(ManipulationPhase.TWO_HANDED), TransformConstraints.fixedRotationToWorld())
        c.start(start, near)
        val turned = moved(Vec3.ZERO, Quat.axisAngle(Vec3.UP, deg(60f)))
        assertSame(turned, c.apply(turned, near))
        val two = c.apply(turned, ConstraintContext(eye, ManipulationPhase.TWO_HANDED))
        assertSameRotation(start.pose.rotation, two.pose.rotation)
    }

    @Test fun laterConstraintsOverrideEarlierOnes() {
        val list = listOf(TransformConstraints.faceUser(), TransformConstraints.fixedRotationToWorld())
        list.forEach { it.start(start, near) }
        val out = ManipulationMath.applyConstraints(moved(Vec3(0.2f, 0f, 0f)), list, near)
        assertSameRotation(start.pose.rotation, out.pose.rotation)
        val reversed = list.reversed()
        val faced = ManipulationMath.applyConstraints(moved(Vec3(0.2f, 0f, 0f)), reversed, near)
        assertTrue(faced.pose.rotation.rotate(Vec3(0f, 0f, 1f)).x < 0f) // right of the eye, so the face points left
    }

    @Test fun applyConstraintsWithAnEmptyListReturnsTheSameObject() {
        val p = moved(Vec3(0.1f, 0f, 0f))
        assertSame(p, ManipulationMath.applyConstraints(p, emptyList(), near))
    }
}
