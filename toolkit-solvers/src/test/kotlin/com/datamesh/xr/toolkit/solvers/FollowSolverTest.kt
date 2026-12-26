// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lazy follow (view cone, distance band, glide), pinning and the near-menu placement. */
class FollowSolverTest {
    private fun head(x: Float = 0f, z: Float = 0f, yawDeg: Float = 0f, pitchDeg: Float = 0f): Pose3 =
        Pose3(Vec3(x, 1.6f, z), Quat.axisAngle(Vec3.UP, CardPlacement.rad(yawDeg)) * Quat.axisAngle(Vec3.RIGHT, CardPlacement.rad(pitchDeg)))

    private fun eq(a: Vec3, b: Vec3, tol: Float = 1e-3f) {
        assertEquals(a.x, b.x, tol); assertEquals(a.y, b.y, tol); assertEquals(a.z, b.z, tol)
    }

    /** Runs [solver] for [ms] at 60 Hz from [startMs] with a fixed head. */
    private fun run(solver: FollowSolver, h: Pose3, startMs: Long, ms: Long): Pose3 {
        var p = solver.pose!!
        var t = startMs
        while (t < startMs + ms) { t += 16; p = solver.update(h, t) }
        return p
    }

    @Test fun targetIsAheadAndBelowTheHorizonAtTheRestDistance() {
        val c = FollowConfig()
        val t = FollowSolver(c).target(head())
        val drop = c.distanceM * kotlin.math.sin(CardPlacement.rad(c.belowGazeDeg))
        eq(Vec3(0f, 1.6f - drop, -c.distanceM * kotlin.math.cos(CardPlacement.rad(c.belowGazeDeg))), t.position)
        assertEquals(c.distanceM, t.position.distanceTo(head().position), 1e-4f)
        // The face (+Z) points back at the eye.
        assertEquals(1f, t.rotation.rotate(Vec3(0f, 0f, 1f)).z, 1e-4f)
    }

    @Test fun yawOnlyTargetIgnoresPitchButFollowModeDoesNot() {
        val down = head(pitchDeg = -40f)
        assertEquals(FollowSolver().target(head()).position.y, FollowSolver().target(down).position.y, 1e-4f)
        assertTrue(FollowSolver(FollowConfig(yawOnly = false)).target(down).position.y < FollowSolver().target(head()).position.y - 0.1f)
    }

    @Test fun firstUpdateSnapsToTheTarget() {
        val s = FollowSolver()
        eq(s.target(head()).position, s.update(head(), 0).position)
        assertFalse(s.catchingUp)
    }

    @Test fun smallTurnsInsideTheConeDoNotMoveIt() {
        val s = FollowSolver()
        val start = s.update(head(), 0).position
        val p = run(s, head(yawDeg = 20f), 0, 500)
        eq(start, p.position)
        assertFalse(s.catchingUp)
    }

    @Test fun leavingTheConeCatchesUpAndSettlesAtTheNewTarget() {
        val s = FollowSolver()
        s.update(head(), 0)
        val turned = head(yawDeg = 50f)
        s.update(turned, 16)
        assertTrue(s.catchingUp)
        // After one half-life about half the way is covered.
        val p = run(s, turned, 0, 2_000)
        eq(s.target(turned).position, p.position, 0.006f)
        assertFalse(s.catchingUp)
    }

    @Test fun glideHalvesTheGapPerHalfLife() {
        val s = FollowSolver(FollowConfig(halfLifeMs = 100f))
        s.update(head(), 0)
        val turned = head(yawDeg = 90f)
        val goal = s.target(turned).position
        val gap0 = s.pose!!.position.distanceTo(goal)
        s.update(turned, 0) // trips the cone; dt = 0, no move yet
        s.update(turned, 100)
        assertEquals(gap0 / 2, s.pose!!.position.distanceTo(goal), 0.002f)
    }

    @Test fun walkingAwayOrUpCloseTripsTheDistanceBand() {
        val s = FollowSolver()
        s.update(head(), 0)
        s.update(head(z = 0.4f), 16) // 0.4 m back: now about 0.85 m away
        assertTrue(s.catchingUp)
        val s2 = FollowSolver()
        s2.update(head(), 0)
        s2.update(head(z = -0.3f), 16) // walked up to it
        assertTrue(s2.catchingUp)
    }

    @Test fun pinnedMenuStaysWhenTheHeadMovesAndFollowsLazilyAfterUnpin() {
        val m = NearMenuPlacement()
        val start = m.update(head(), 0).position
        m.setPinned(true)
        var t = 0L
        repeat(60) { t += 16; eq(start, m.update(head(x = 1f, yawDeg = 90f), t).position) }
        // Unpinned: the menu is far out of the cone now, so it catches up.
        assertFalse(m.togglePin())
        repeat(200) { t += 16; m.update(head(x = 1f, yawDeg = 90f), t) }
        eq(m.follow.target(head(x = 1f, yawDeg = 90f)).position, m.pose!!.position, 0.006f)
    }

    @Test fun unpinningInsideTheConeDoesNotJump() {
        val m = NearMenuPlacement(pinned = true)
        val start = m.update(head(), 0).position
        m.setPinned(false)
        eq(start, m.update(head(yawDeg = 10f), 16).position)
    }

    @Test fun moveToPinsWhereDropped() {
        val m = NearMenuPlacement()
        m.update(head(), 0)
        val dropped = Pose3(Vec3(0.3f, 1.4f, -0.4f))
        m.moveTo(dropped, 16)
        assertTrue(m.pinned)
        eq(dropped.position, m.update(head(yawDeg = 120f), 32).position)
    }
}
