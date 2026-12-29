// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationPhase
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Manipulation tab's far-grab drift check ([ManipulationScene.farDriftM], adb `--ef manipFarDriftM 0.03`): the
 * script really slips the ray off the cube as the fingers close, and the far-grab grace still grabs it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FarDriftSceneTest {
    /** One pass of the script with [graceMs]: whether the ray was on the cube before the pinch, and the phases. */
    private fun run(graceMs: Long?): Pair<Boolean, List<ManipulationPhase>> {
        val scene = ManipulationScene().also { it.farDriftM = 0.03f; graceMs?.let { ms -> it.manipulator.farGrabGraceMs = ms } }
        scene.reset()
        var t = 0L
        var hoveredBefore = false
        val phases = ArrayList<ManipulationPhase>()
        while (t < 4_000L) {
            val n = t + 16L
            scene.farDriftScript(t, n)
            scene.step()
            if (t in 1_000L..1_390L && HandSide.RIGHT in scene.state.rayHits) hoveredBefore = true
            phases += scene.state.phase
            t = n
        }
        return hoveredBefore to phases
    }

    @Test fun theDriftingPinchGrabsTheHoveredCube() {
        val (hovered, phases) = run(null)
        assertTrue("the ray is on the cube before the pinch", hovered)
        assertTrue(ManipulationPhase.FAR in phases)
    }

    @Test fun withoutTheGraceItMisses() {
        val (hovered, phases) = run(0L)
        assertTrue(hovered)
        assertTrue(phases.all { it == ManipulationPhase.IDLE })
    }
}
