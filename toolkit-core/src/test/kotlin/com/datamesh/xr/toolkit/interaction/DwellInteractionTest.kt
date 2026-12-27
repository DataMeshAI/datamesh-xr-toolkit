// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.interaction

import com.datamesh.xr.toolkit.input.DwellConfig
import com.datamesh.xr.toolkit.input.DwellTimer
import com.datamesh.xr.toolkit.input.FarTarget
import com.datamesh.xr.toolkit.input.HeadGazeDwell
import com.datamesh.xr.toolkit.input.PokeButton
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Head-gaze dwell as a GAZE_DWELL source of InteractionState. */
class DwellInteractionTest {
    private val targets = listOf(FarTarget(Pose3(Vec3(0f, 0f, -1f)), listOf(
        PokeButton(RectM(-0.11f, -0.05f, -0.01f, 0.05f)), PokeButton(RectM(0.01f, -0.05f, 0.11f, 0.05f)))))
    private val gaze = Ray3.of(Vec3.ZERO, Vec3(0.06f, 0f, -1f))

    @Test fun theButtonLookedAtIsHoveredByGazeWithItsProgress() {
        val dwell = HeadGazeDwell(DwellConfig(dwellMs = 1_000))
        dwell.update(gaze, targets, 0)
        val states = dwell.update(gaze, targets, 400).toInteractionStates()
        val s = states[0][1]
        assertTrue(s.hoveredBy(InteractorKind.GAZE_DWELL))
        assertFalse(s.selected)
        assertFalse(s.pressed)
        assertEquals(0.4f, s.selectedness, 1e-4f)
        assertEquals(InteractionState.IDLE, states[0][0])
        // The bridge back to PressVisual gives what HeadGazeDwell draws.
        assertEquals(PressPhase.NEAR, s.toPressVisual().phase)
        assertEquals(0.4f, s.toPressVisual().depth, 1e-4f)
    }

    @Test fun theSelectingUpdateSelectsByGaze() {
        val dwell = HeadGazeDwell(DwellConfig(dwellMs = 1_000))
        var t = 0L
        var selected = 0
        while (t <= 1_500) {
            val s = dwell.update(gaze, targets, t).toInteractionStates()[0][1]
            if (s.selectedBy(InteractorKind.GAZE_DWELL)) selected++
            t += 16
        }
        assertEquals(1, selected)
    }

    @Test fun timerStateMapsToo() {
        val timer = DwellTimer(DwellConfig(dwellMs = 100))
        assertEquals(InteractionState.IDLE, timer.update(null, 0).toInteractionState())
        timer.update("a", 0)
        assertEquals(0.5f, timer.update("a", 50).toInteractionState().selectedness, 1e-4f)
        assertTrue(timer.update("a", 100).toInteractionState().selected)
    }

    @Test fun mergesWithOtherSources() {
        val poke = InteractionState(hoveredBy = setOf(Interactor(InteractorKind.POKE)), proximity = 0.3f, selectedness = 0.1f)
        val gazeState = InteractionState(hoveredBy = setOf(GazeDwellInteractor), proximity = 1f, selectedness = 0.7f)
        val m = poke.merge(gazeState)
        assertEquals(0.7f, m.selectedness, 0f)
        assertTrue(m.hoveredBy(InteractorKind.POKE) && m.hoveredBy(InteractorKind.GAZE_DWELL))
    }
}
