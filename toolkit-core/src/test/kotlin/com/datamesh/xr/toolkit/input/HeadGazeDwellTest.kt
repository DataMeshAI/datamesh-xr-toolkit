// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The dwell timer and head-gaze dwell over far targets, on a virtual clock. */
class HeadGazeDwellTest {
    private val config = DwellConfig(dwellMs = 1_000, cooldownMs = 500, graceMs = 150, hitRadiusM = 0.02f)

    // A panel 1 m ahead of a head at the origin, two 10 cm buttons side by side, centred at x = -0.06 and x = +0.06.
    private val panel = Pose3(Vec3(0f, 0f, -1f), Quat.IDENTITY)
    private fun target(secondEnabled: Boolean = true) = listOf(FarTarget(panel, listOf(
        PokeButton(RectM(-0.11f, -0.05f, -0.01f, 0.05f)),
        PokeButton(RectM(0.01f, -0.05f, 0.11f, 0.05f), enabled = secondEnabled),
    )))

    /** A gaze from the origin at the panel point (x, y). */
    private fun at(x: Float, y: Float = 0f) = Ray3.of(Vec3.ZERO, Vec3(x, y, -1f))

    /** Runs the dwell from [from] to [to] ms in 16 ms steps looking along [ray]; returns the results. */
    private fun HeadGazeDwell.run(ray: Ray3?, from: Long, to: Long, targets: List<FarTarget> = target()): List<DwellResult> {
        val out = mutableListOf<DwellResult>()
        var t = from
        while (t <= to) { out += update(ray, targets, t); t += 16 }
        return out
    }

    @Test fun timerFiresOnceAfterTheDwellTime() {
        val timer = DwellTimer(config)
        assertEquals(0f, timer.update("a", 0).progress, 0f)
        assertEquals(0.5f, timer.update("a", 500).progress, 1e-4f)
        assertFalse(timer.update("a", 999).fired)
        assertTrue(timer.update("a", 1_000).fired)
        val after = timer.update("a", 3_000)
        assertFalse(after.fired)
        assertEquals(1f, after.progress, 0f)
    }

    @Test fun timerStartsOverOnAnotherKey() {
        val timer = DwellTimer(config)
        timer.update("a", 0); timer.update("a", 800)
        assertEquals(0f, timer.update("b", 816).progress, 0f)
        assertEquals(0.5f, timer.update("b", 1_316).progress, 1e-4f)
    }

    @Test fun timerGraceHoldsTheProgressThenDropsIt() {
        val timer = DwellTimer(config)
        timer.update("a", 0); timer.update("a", 600)
        val blink = timer.update(null, 700)
        assertEquals("a", blink.key)
        assertEquals(0.6f, blink.progress, 1e-4f)
        // Back within the grace: the progress continues (without counting the time away).
        assertEquals(0.6f, timer.update("a", 800).progress, 1e-4f)
        assertEquals(0.8f, timer.update("a", 1_000).progress, 1e-4f)
        timer.update(null, 1_016)
        val gone = timer.update(null, 1_200)
        assertNull(gone.key)
        assertEquals(0f, gone.progress, 0f)
    }

    @Test fun timerNeedsTheLookToLeaveAndTheCooldownToPass() {
        val timer = DwellTimer(config)
        timer.update("a", 0)
        assertTrue(timer.update("a", 1_000).fired)
        // Straight to another key: it waits for the cool-down before counting.
        timer.update("b", 1_016)
        assertEquals(0f, timer.update("b", 1_400).progress, 0f)
        // After the cool-down it counts from there.
        timer.update("b", 1_516)
        assertEquals(0.516f, timer.update("b", 2_016).progress, 1e-3f) // 16 ms after the cool-down, then 500 ms
        // Leaving "a" and coming back re-arms it.
        timer.update(null, 2_100); timer.update(null, 2_300)
        timer.update("a", 2_316)
        assertTrue(timer.update("a", 3_316).fired)
    }

    @Test fun lookingAtAButtonFillsItsProgressAndSelectsOnce() {
        val dwell = HeadGazeDwell(config)
        val results = dwell.run(at(0.06f), 0, 1_600)
        val half = results.first { it.progress >= 0.5f }
        assertEquals(0 to 1, half.dwelling)
        val v = half.targets[0].visuals[1]
        assertEquals(PressPhase.NEAR, v.phase)
        assertEquals(half.progress, v.depth, 0f)
        assertEquals(PressVisual.IDLE, half.targets[0].visuals[0])
        assertEquals(1, results.count { it.clicked == (0 to 1) })
    }

    @Test fun lookingAwayResetsTheProgress() {
        val dwell = HeadGazeDwell(config)
        dwell.run(at(0.06f), 0, 600)
        dwell.run(at(0.5f), 616, 1_000)
        val back = dwell.update(at(0.06f), target(), 1_016)
        assertEquals(0f, back.progress, 0f)
        assertTrue(dwell.run(at(0.06f), 1_032, 1_900).none { it.clicked != null })
    }

    @Test fun headTremorAtTheEdgeKeepsTheDwell() {
        val dwell = HeadGazeDwell(config)
        dwell.run(at(0.06f), 0, 400)
        // 1.5 cm past the button's right edge, inside the 2 cm hit radius: still on it, still filling.
        val edge = dwell.run(at(0.125f), 416, 1_200)
        assertTrue(edge.all { it.dwelling == (0 to 1) })
        assertEquals(1, edge.count { it.clicked == (0 to 1) })
    }

    @Test fun theHitRadiusDoesNotStartADwell() {
        val dwell = HeadGazeDwell(config)
        assertTrue(dwell.run(at(0.125f), 0, 1_500).all { it.dwelling == null })
    }

    @Test fun disabledButtonsStopTheRayButNeverDwell() {
        val dwell = HeadGazeDwell(config)
        val r = dwell.run(at(0.06f), 0, 1_500, target(secondEnabled = false))
        assertTrue(r.all { it.dwelling == null && it.clicked == null })
        assertEquals(1, r.last().hit?.button)
    }

    @Test fun noHeadOrAChangedLayoutDropsTheDwell() {
        val dwell = HeadGazeDwell(config)
        dwell.run(at(0.06f), 0, 600)
        dwell.run(null, 616, 900)
        assertEquals(0f, dwell.update(at(0.06f), target(), 916).progress, 0f)
        dwell.run(at(0.06f), 932, 1_500)
        val changed = listOf(FarTarget(panel, target()[0].buttons + PokeButton(RectM(0.2f, -0.05f, 0.3f, 0.05f))))
        assertEquals(0f, dwell.update(at(0.06f), changed, 1_516).progress, 0f)
    }

    @Test fun headPoseGivesTheGazeRay() {
        val head = Pose3(Vec3(0f, 1.6f, 0f), Quat.axisAngle(Vec3.UP, Math.toRadians(90.0).toFloat()))
        val ray = HeadGazeDwell.ray(head)
        assertEquals(Vec3(0f, 1.6f, 0f), ray.origin)
        assertEquals(-1f, ray.direction.x, 1e-5f)
        assertEquals(0f, ray.direction.z, 1e-5f)
    }
}
