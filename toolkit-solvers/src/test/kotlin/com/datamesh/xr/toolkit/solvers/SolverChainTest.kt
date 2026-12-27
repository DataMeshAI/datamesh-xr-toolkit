// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.anchors.InMemoryWorldAnchors
import com.datamesh.xr.toolkit.anchors.SimPlane
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The chain's steps one by one, their order, and the smoothing at the end, on a virtual clock. */
class SolverChainTest {
    private val eye = Vec3(0f, 1.6f, 0f)
    private val head = Pose3(eye)
    private val frame = SolverFrame(head, 0L)
    private val face = Vec3(0f, 0f, 1f)
    private val wall = SimPlane(Vec3(0f, 0f, -2f), Vec3(0f, 0f, 1f))

    private fun eq(a: Vec3, b: Vec3, tol: Float = 1e-3f) {
        assertEquals("x", a.x, b.x, tol); assertEquals("y", a.y, b.y, tol); assertEquals("z", a.z, b.z, tol)
    }

    private fun rad(deg: Float) = Math.toRadians(deg.toDouble()).toFloat()

    @Test fun followTargetIsTheFollowRestSpot() {
        val config = FollowConfig(distanceM = 0.8f)
        val turned = Pose3(eye, Quat.axisAngle(Vec3.UP, rad(40f)))
        val p = PoseSteps.followTarget(config).apply(Pose3(Vec3(5f, 5f, 5f)), SolverFrame(turned, 0L))
        val expected = FollowSolver(config).target(turned)
        eq(expected.position, p.position)
        eq(expected.rotation.rotate(face), p.rotation.rotate(face))
    }

    @Test fun fixedDistancePlacesAlongTheLineFromTheEye() {
        val goal = Pose3(Vec3(0.3f, 1.2f, -0.4f), Quat.axisAngle(Vec3.UP, rad(10f)))
        val p = PoseSteps.fixedDistance(1.5f).apply(goal, frame)
        assertEquals(1.5f, p.position.distanceTo(eye), 1e-4f)
        eq((goal.position - eye).normalized(), (p.position - eye).normalized())
        assertEquals(goal.rotation, p.rotation)
        // A goal at the eye goes straight ahead of the head.
        val turned = Pose3(eye, Quat.axisAngle(Vec3.UP, rad(90f)))
        eq(eye + turned.forward * 1.5f, PoseSteps.fixedDistance(1.5f).apply(Pose3(eye), SolverFrame(turned, 0L)).position)
    }

    @Test fun faceUserTurnsTheFaceToTheEye() {
        val at = Vec3(0.5f, 1.0f, -1f)
        val upright = PoseSteps.faceUser().apply(Pose3(at), frame)
        eq(Vec3(-at.x, 0f, -at.z).normalized(), upright.rotation.rotate(face))
        eq(Vec3.UP, upright.up)
        val tilted = PoseSteps.faceUser(yawOnly = false).apply(Pose3(at), frame)
        eq((eye - at).normalized(), tilted.rotation.rotate(face))
        val atEye = Pose3(eye, Quat.axisAngle(Vec3.UP, rad(30f)))
        assertSame(atEye, PoseSteps.faceUser().apply(atEye, frame))
    }

    @Test fun surfaceSnapsOntoTheWallTowardTheGoalAndPassesThroughOnAMiss() {
        val step = PoseSteps.surface(InMemoryWorldAnchors(listOf(wall)), SurfaceMagnetismConfig(surfaceOffsetM = 0.02f,
            orientation = MagnetismOrientation.ALIGN_TO_SURFACE))
        val p = step.apply(Pose3(Vec3(0f, 1.6f, -1f)), frame)
        eq(Vec3(0f, 1.6f, -1.98f), p.position)
        eq(Vec3(0f, 0f, 1f), p.rotation.rotate(face))
        // Pointing away from the wall: nothing to hit, the goal passes through.
        val behind = Pose3(Vec3(0f, 1.6f, 1f))
        assertSame(behind, step.apply(behind, frame))
        // Beyond maxDistanceM counts as a miss.
        val short = PoseSteps.surface(InMemoryWorldAnchors(listOf(wall)), SurfaceMagnetismConfig(maxDistanceM = 1f))
        val g = Pose3(Vec3(0f, 1.6f, -1f))
        assertSame(g, short.apply(g, frame))
    }

    @Test fun orderMatters() {
        val anchors = InMemoryWorldAnchors(listOf(wall))
        val toWall = PoseSteps.surface(anchors, SurfaceMagnetismConfig(surfaceOffsetM = 0f, orientation = MagnetismOrientation.ALIGN_TO_SURFACE))
        val atOne = PoseSteps.fixedDistance(1f)
        val start = Pose3(Vec3(0.5f, 1.6f, -1f))
        val wallLast = (atOne then toWall).apply(start, frame)
        val distanceLast = (toWall then atOne).apply(start, frame)
        assertEquals(-2f, wallLast.position.z, 1e-3f)
        assertEquals(1f, distanceLast.position.distanceTo(eye), 1e-4f)
        assertTrue(wallLast.position.distanceTo(distanceLast.position) > 0.5f)
        // A chain runs its list in the same order as `then`.
        val chain = SolverChain(listOf(atOne, toWall), halfLifeMs = 0f)
        eq(wallLast.position, chain.update(frame, start).position)
    }

    @Test fun theChainStartsFromTheHeadByDefault() {
        val chain = SolverChain(listOf(PoseSteps.fixedDistance(1.2f), PoseSteps.faceUser()), halfLifeMs = 0f)
        val turned = Pose3(eye, Quat.axisAngle(Vec3.UP, rad(-30f)))
        val p = chain.update(SolverFrame(turned, 0L))
        eq(eye + turned.forward * 1.2f, p.position)
        eq(-turned.forward, p.rotation.rotate(face))
    }

    @Test fun theEndSmoothingHalvesTheGapEveryHalfLife() {
        var target = Vec3(0f, 1.6f, -1f)
        val chain = SolverChain(listOf(PoseStep { _, _ -> Pose3(target) }), halfLifeMs = 100f)
        eq(target, chain.update(SolverFrame(head, 0L)).position) // the first update snaps
        target = Vec3(1f, 1.6f, -1f)
        assertEquals(0.5f, chain.update(SolverFrame(head, 100L)).position.x, 1e-3f)
        assertEquals(0.75f, chain.update(SolverFrame(head, 200L)).position.x, 1e-3f)
        // The same time again (dt = 0) does not move it; a clock going back counts as no time.
        assertEquals(0.75f, chain.update(SolverFrame(head, 200L)).position.x, 1e-4f)
        assertEquals(0.75f, chain.update(SolverFrame(head, 150L)).position.x, 1e-4f)
        chain.reset()
        assertEquals(1f, chain.update(SolverFrame(head, 300L)).position.x, 1e-4f)
        chain.halfLifeMs = 0f
        target = Vec3(-1f, 1.6f, -1f)
        assertEquals(-1f, chain.update(SolverFrame(head, 316L)).position.x, 1e-4f)
    }

    @Test fun theEndSmoothingTurnsToo() {
        var yaw = 0f
        val chain = SolverChain(listOf(PoseStep { _, _ -> Pose3(Vec3(0f, 1.6f, -1f), Quat.axisAngle(Vec3.UP, rad(yaw))) }), halfLifeMs = 100f)
        chain.update(SolverFrame(head, 0L))
        yaw = 90f
        val half = chain.update(SolverFrame(head, 100L)).rotation.rotate(Vec3.FORWARD)
        // nlerp halfway between 0 and 90 degrees is the 45 degree direction.
        eq(Quat.axisAngle(Vec3.UP, rad(45f)).rotate(Vec3.FORWARD), half)
    }

    @Test fun theChainCopiesItsList() {
        val steps = mutableListOf<PoseStep>(PoseSteps.fixedDistance(1f))
        val chain = SolverChain(steps, halfLifeMs = 0f)
        steps += PoseSteps.fixedDistance(2f)
        assertEquals(1f, chain.update(frame).position.distanceTo(eye), 1e-4f)
    }
}
