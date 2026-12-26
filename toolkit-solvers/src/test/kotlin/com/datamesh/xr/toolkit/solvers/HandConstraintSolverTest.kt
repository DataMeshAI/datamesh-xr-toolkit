// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandConstraintSolverTest {
    private val eye = Vec3(0f, 1.6f, 0f)
    // A left palm 40 cm ahead, 30 cm below the eye and a little left, turned toward the face (palm normal = −Y of the
    // joint points at the eye), fingers up.
    private val leftPalm = palmFacing(Vec3(-0.12f, 1.3f, -0.4f))
    private val rightPalm = palmFacing(Vec3(0.12f, 1.3f, -0.4f))

    private fun palmFacing(at: Vec3): Pose3 {
        val towardEye = (eye - at).normalized()
        // Joint +Y = dorsal = away from the eye; −Z = fingers = up-ish, so +Z = world up made perpendicular to y, negated.
        val y = -towardEye
        val z = -(Vec3.UP - y * (Vec3.UP dot y)).normalized()
        val x = (y cross z).normalized()
        return Pose3(at, Quat.fromAxes(x, y, z))
    }

    private fun near(a: Float, b: Float, eps: Float = 1e-4f) = abs(a - b) < eps

    @Test fun leftHandMenuGoesToTheUsersRight() {
        val p = HandConstraintSolver.solve(leftPalm, HandSide.LEFT, eye, 0.2f, 0.15f)
        assertTrue("left menu right of the palm: ${p.position}", p.position.x > leftPalm.position.x + 0.1f)
    }

    @Test fun rightHandMenuGoesToTheUsersLeft() {
        val p = HandConstraintSolver.solve(rightPalm, HandSide.RIGHT, eye, 0.2f, 0.15f)
        assertTrue("right menu left of the palm: ${p.position}", p.position.x < rightPalm.position.x - 0.1f)
    }

    @Test fun offsetIsPalmEdgePlusGapPlusHalfTheMenu() {
        val cfg = HandConstraintConfig(palmHalfWidthM = 0.04f, gapM = 0.03f, raiseM = 0.02f)
        val p = HandConstraintSolver.solve(leftPalm, HandSide.LEFT, eye, 0.2f, 0.15f, cfg)
        val d = p.position - leftPalm.position
        assertEquals(0.02f, d.y, 1e-4f)
        val horizontal = Vec3(d.x, 0f, d.z).length
        assertEquals(0.04f + 0.03f + 0.1f, horizontal, 1e-4f)
        // Sideways: perpendicular to the (horizontal) line of sight.
        val sight = (leftPalm.position - eye).let { Vec3(it.x, 0f, it.z).normalized() }
        assertEquals(0f, Vec3(d.x, 0f, d.z) dot sight, 1e-4f)
    }

    @Test fun panelFacesTheEyeWithoutRoll() {
        for ((palm, side) in listOf(leftPalm to HandSide.LEFT, rightPalm to HandSide.RIGHT)) {
            val p = HandConstraintSolver.solve(palm, side, eye, 0.2f, 0.15f)
            val face = p.rotation.rotate(Vec3(0f, 0f, 1f))
            val toEye = (eye - p.position).normalized()
            assertTrue("+Z faces the eye: $face vs $toEye", (face dot toEye) > 0.9999f)
            // No roll: the panel's right is horizontal.
            assertTrue("right is level: ${p.right}", near(p.right.y, 0f))
            assertTrue("up points up: ${p.up}", p.up.y > 0f)
        }
    }

    @Test fun wristRollDoesNotMoveOrTurnTheMenu() {
        val rolled = Pose3(leftPalm.position, leftPalm.rotation * Quat.axisAngle(Vec3(0f, 0f, 1f), 0.6f))
        val a = HandConstraintSolver.solve(leftPalm, HandSide.LEFT, eye, 0.2f, 0.15f)
        val b = HandConstraintSolver.solve(rolled, HandSide.LEFT, eye, 0.2f, 0.15f)
        assertTrue(a.position.distanceTo(b.position) < 1e-5f)
        assertTrue(abs(a.rotation.x * b.rotation.x + a.rotation.y * b.rotation.y + a.rotation.z * b.rotation.z + a.rotation.w * b.rotation.w) > 0.99999f)
    }

    @Test fun palmStraightBelowTheEyeStillGivesAPose() {
        val p = HandConstraintSolver.solve(Pose3(Vec3(0f, 1.0f, 0f)), HandSide.LEFT, eye, 0.2f, 0.15f)
        assertTrue(p.position.x > 0f)
        assertTrue(!p.position.x.isNaN() && !p.rotation.w.isNaN())
    }

    @Test fun smoothStartsAtTheTargetAndConverges() {
        val target = Pose3(Vec3(1f, 0f, 0f), Quat.axisAngle(Vec3.UP, 1f))
        assertEquals(target, HandConstraintSolver.smooth(null, target, 16))
        val start = Pose3(Vec3.ZERO, Quat.IDENTITY)
        val half = HandConstraintSolver.smooth(start, target, 60, halfLifeMs = 60)
        assertEquals(0.5f, half.position.x, 1e-4f)
        var p: Pose3 = start
        repeat(60) { p = HandConstraintSolver.smooth(p, target, 16) }
        assertTrue(p.position.distanceTo(target.position) < 1e-3f)
        val d = p.rotation.x * target.rotation.x + p.rotation.y * target.rotation.y + p.rotation.z * target.rotation.z + p.rotation.w * target.rotation.w
        assertTrue(abs(d) > 0.99999f)
    }

    @Test fun smoothTakesTheShortArcForANegatedQuaternion() {
        val q = Quat.axisAngle(Vec3.UP, 0.5f)
        val negQ = Quat(-q.x, -q.y, -q.z, -q.w)
        val r = HandConstraintSolver.nlerp(q, negQ, 0.5f)
        // Same rotation, not a detour through the opposite one (and not a zero quaternion).
        assertTrue(abs(r.x * q.x + r.y * q.y + r.z * q.z + r.w * q.w) > 0.99999f)
        val v = Vec3(1f, 0f, 0f)
        assertTrue(r.rotate(v).distanceTo(q.rotate(v)) < 1e-5f)
    }

    @Test fun smoothWithNoElapsedTimeKeepsThePrevious() {
        val prev = Pose3(Vec3(1f, 2f, 3f))
        assertEquals(prev, HandConstraintSolver.smooth(prev, Pose3(), 0))
    }
}
