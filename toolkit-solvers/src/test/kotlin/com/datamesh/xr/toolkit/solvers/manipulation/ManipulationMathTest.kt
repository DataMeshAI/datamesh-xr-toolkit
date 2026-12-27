// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** One- and two-handed grab maths and the constraints. */
class ManipulationMathTest {
    private val start = ManipulationTransform(Pose3(Vec3(0f, 1.2f, -0.5f)), 1f)
    private val grip0 = Pose3(Vec3(0.1f, 1.2f, -0.5f))

    @Test fun pinchPointIsBetweenTheTips() {
        assertVec(Vec3(0.2f, 1.3f, -0.4f), ManipulationMath.pinchPoint(testHand(HandSide.RIGHT, Vec3(0.2f, 1.3f, -0.4f), true))!!)
        assertNull(ManipulationMath.pinchPoint(null))
        assertNull(ManipulationMath.grip(testHand(HandSide.RIGHT, Vec3.ZERO, true).copy(tracked = false)))
    }

    @Test fun nearGrabMovesWithTheHand() {
        val grip = Pose3(grip0.position + Vec3(0.1f, 0.05f, 0f))
        val t = ManipulationMath.oneHandNear(grip0, grip, start)
        assertVec(Vec3(0.1f, 1.25f, -0.5f), t.pose.position)
        assertSameRotation(Quat.IDENTITY, t.pose.rotation)
        assertEquals(1f, t.scale)
    }

    @Test fun nearGrabTurnsAboutTheGrip() {
        val turn = Quat.axisAngle(Vec3.UP, deg(90f))
        val t = ManipulationMath.oneHandNear(grip0, Pose3(grip0.position, turn), start)
        // The object was 0.1 m left of the grip; turned 90 degrees left about +Y it is 0.1 m in front (+Z) of the grip.
        assertVec(Vec3(0.1f, 1.2f, -0.4f), t.pose.position)
        assertSameRotation(turn, t.pose.rotation)
    }

    @Test fun keepUprightDropsTiltAndRoll() {
        val roll = Quat.axisAngle(Vec3.FORWARD, deg(40f))
        val yaw = Quat.axisAngle(Vec3.UP, deg(30f))
        val t = ManipulationMath.oneHandNear(grip0, Pose3(grip0.position, yaw * roll), start, ManipulationConstraints(keepUpright = true))
        assertSameRotation(yaw, t.pose.rotation)
        assertEquals(1.2f, t.pose.position.y, 1e-4f)
    }

    @Test fun constraintsCanLockMoveAndRotate() {
        val grip = Pose3(grip0.position + Vec3(0.2f, 0f, 0f), Quat.axisAngle(Vec3.UP, deg(45f)))
        val noMove = ManipulationMath.oneHandNear(grip0, grip, start, ManipulationConstraints(allowMove = false))
        assertVec(start.pose.position, noMove.pose.position)
        val noTurn = ManipulationMath.oneHandNear(grip0, grip, start, ManipulationConstraints(allowRotate = false))
        assertSameRotation(Quat.IDENTITY, noTurn.pose.rotation)
        assertVec(Vec3(0.2f, 1.2f, -0.5f), noTurn.pose.position)
    }

    @Test fun twoHandsScaleAndMoveBetweenTheHands() {
        val a0 = Vec3(-0.15f, 1.2f, -0.5f); val b0 = Vec3(0.15f, 1.2f, -0.5f)
        val t = ManipulationMath.twoHands(a0, b0, Vec3(-0.3f, 1.3f, -0.5f), Vec3(0.3f, 1.3f, -0.5f), start)
        assertEquals(2f, t.scale, 1e-4f)
        assertVec(Vec3(0f, 1.3f, -0.5f), t.pose.position)
        assertSameRotation(Quat.IDENTITY, t.pose.rotation)
    }

    @Test fun twoHandsScaleIsClamped() {
        val a0 = Vec3(-0.1f, 1.2f, -0.5f); val b0 = Vec3(0.1f, 1.2f, -0.5f)
        val c = ManipulationConstraints(minScale = 0.5f, maxScale = 1.5f)
        assertEquals(1.5f, ManipulationMath.twoHands(a0, b0, a0 * 1f - Vec3(0.5f, 0f, 0f), b0 + Vec3(0.5f, 0f, 0f), start, c).scale, 1e-4f)
        assertEquals(0.5f, ManipulationMath.twoHands(a0, b0, Vec3(-0.01f, 1.2f, -0.5f), Vec3(0.01f, 1.2f, -0.5f), start, c).scale, 1e-4f)
        assertEquals(1f, ManipulationMath.twoHands(a0, b0, a0 * 2f, b0 * 2f, start, ManipulationConstraints(allowScale = false)).scale, 1e-4f)
    }

    @Test fun twoHandsTurnWithTheLineBetweenThem() {
        val a0 = Vec3(-0.1f, 1.2f, -0.5f); val b0 = Vec3(0.1f, 1.2f, -0.5f)
        // The right hand goes forward, the left back: a turn of 90 degrees to the left (about +Y)... seen from above.
        val t = ManipulationMath.twoHands(a0, b0, Vec3(0f, 1.2f, -0.4f), Vec3(0f, 1.2f, -0.6f), start)
        assertSameRotation(Quat.axisAngle(Vec3.UP, deg(90f)), t.pose.rotation)
        // Lifting one hand tilts the object, unless it is kept upright.
        val tilt = ManipulationMath.twoHands(a0, b0, a0, b0 + Vec3(0f, 0.2f, 0f), start, ManipulationConstraints(keepUpright = true))
        assertSameRotation(Quat.IDENTITY, tilt.pose.rotation)
    }

    @Test fun withoutMoveTwoHandsTurnAndScaleAboutTheCentre() {
        val a0 = Vec3(0.1f, 1.2f, -0.5f); val b0 = Vec3(0.3f, 1.2f, -0.5f)
        val t = ManipulationMath.twoHands(a0, b0, Vec3(0.0f, 1.2f, -0.5f), Vec3(0.4f, 1.2f, -0.5f), start, ManipulationConstraints(allowMove = false))
        assertVec(start.pose.position, t.pose.position)
        assertEquals(2f, t.scale, 1e-4f)
    }

    @Test fun farGrabKeepsThePointOnTheRay() {
        val ray0 = Ray3.of(Vec3(0.2f, 1.3f, -0.2f), Vec3(0f, 0f, -1f))
        val obj = ManipulationTransform(Pose3(Vec3(0.2f, 1.3f, -1.5f)), 1f)
        val swung = Ray3.of(ray0.origin, Vec3(-1f, 0f, -1f))
        val t = ManipulationMath.oneHandFar(ray0, 1.2f, swung, 1.2f, obj)
        // The object's centre was 0.1 m beyond the hit point along the old ray; it keeps that offset (world).
        assertVec(swung.at(1.2f) + Vec3(0f, 0f, -0.1f), t.pose.position)
        assertSameRotation(Quat.IDENTITY, t.pose.rotation)
        assertEquals(obj, ManipulationMath.oneHandFar(ray0, 1.2f, swung, 1.2f, obj, ManipulationConstraints(allowMove = false)))
    }

    @Test fun farDistanceFollowsTheHandsReach() {
        val eye = Vec3(0f, 1.6f, 0f)
        val hand0 = Vec3(0f, 1.6f, -0.4f)
        assertEquals(1.2f, ManipulationMath.farDistance(1f, eye, hand0, Vec3(0f, 1.6f, -0.5f), 2f, 0.2f), 1e-4f)
        assertEquals(0.8f, ManipulationMath.farDistance(1f, eye, hand0, Vec3(0f, 1.6f, -0.3f), 2f, 0.2f), 1e-4f)
        assertEquals(0.2f, ManipulationMath.farDistance(0.3f, eye, hand0, Vec3(0f, 1.6f, -0.1f), 2f, 0.2f), 1e-4f)
    }

    @Test fun fromToAndYawOnly() {
        assertVec(Vec3(0f, 0f, 1f), ManipulationMath.fromTo(Vec3.FORWARD, Vec3(0f, 0f, 1f)).rotate(Vec3.FORWARD))
        assertVec(Vec3.UP, ManipulationMath.fromTo(Vec3.RIGHT, Vec3.UP).rotate(Vec3.RIGHT))
        assertSameRotation(Quat.IDENTITY, ManipulationMath.fromTo(Vec3.ZERO, Vec3.UP))
        val yaw = Quat.axisAngle(Vec3.UP, deg(-70f))
        assertSameRotation(yaw, ManipulationMath.yawOnly(yaw * Quat.axisAngle(Vec3.RIGHT, deg(30f))))
        // Pitched straight down: the heading comes from the right axis.
        assertSameRotation(yaw, ManipulationMath.yawOnly(yaw * Quat.axisAngle(Vec3.RIGHT, deg(-90f))))
    }
}
