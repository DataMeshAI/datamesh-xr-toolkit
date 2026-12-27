// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.interaction

import com.datamesh.xr.toolkit.input.FarPointer
import com.datamesh.xr.toolkit.input.FarTarget
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.PokeButton
import com.datamesh.xr.toolkit.input.PokeStateMachine
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InteractionStateTest {
    private val poke = Interactor(InteractorKind.POKE, HandSide.RIGHT)
    private val ray = Interactor(InteractorKind.FAR_RAY, HandSide.LEFT)
    private val voice = Interactor(InteractorKind.VOICE)

    @Test fun derivedFlags() {
        assertFalse(InteractionState.IDLE.hovered); assertFalse(InteractionState.IDLE.selected); assertFalse(InteractionState.IDLE.heard)
        val s = InteractionState(hoveredBy = setOf(ray), selectedBy = setOf(voice))
        assertTrue(s.hovered); assertTrue(s.selected); assertTrue(s.heard)
        assertTrue(s.hoveredBy(InteractorKind.FAR_RAY)); assertFalse(s.hoveredBy(InteractorKind.POKE))
        assertTrue(s.selectedBy(InteractorKind.VOICE)); assertFalse(s.selectedBy(InteractorKind.FAR_RAY))
    }

    @Test fun mergeUnitesSetsAndTakesTheMaxima() {
        val a = InteractionState(hoveredBy = setOf(poke), selectedness = 0.4f, proximity = 0.9f)
        val b = InteractionState(hoveredBy = setOf(ray), selectedBy = setOf(ray), pressed = true, selectedness = 1f, proximity = 0.2f)
        val m = a.merge(b)
        assertEquals(setOf(poke, ray), m.hoveredBy); assertEquals(setOf(ray), m.selectedBy)
        assertTrue(m.pressed); assertEquals(1f, m.selectedness); assertEquals(0.9f, m.proximity)
        assertEquals(m, b.merge(a))
        assertEquals(m, InteractionState.merge(listOf(a, InteractionState.IDLE, b)))
        assertEquals(InteractionState.IDLE, InteractionState.merge(emptyList()))
        assertTrue(InteractionState(toggled = true).merge(InteractionState(disabled = true)).let { it.toggled && it.disabled })
    }

    @Test fun pressVisualRoundTripsUnchanged() {
        val values = listOf(0f, 0.25f, 0.3f, 0.6f, 0.8f, 1f, -0.1f, 1.2f)
        for (phase in PressPhase.values()) for (p in values) for (d in values) {
            val v = PressVisual(phase, p, d)
            assertEquals(v, v.toInteractionState(poke).toPressVisual())
        }
    }

    @Test fun pressVisualMapsToHoverSelectAndPress() {
        assertEquals(InteractionState.IDLE, PressVisual.IDLE.toInteractionState(poke))
        assertEquals(InteractionState(hoveredBy = setOf(poke), proximity = 0.6f), PressVisual(PressPhase.NEAR, 0.6f).toInteractionState(poke))
        assertEquals(
            InteractionState(hoveredBy = setOf(ray), selectedBy = setOf(ray), pressed = true, selectedness = 1f, proximity = 1f),
            PressVisual(PressPhase.PRESSED, 1f, 1f).toInteractionState(ray),
        )
    }

    @Test fun disabledDrawsIdle() {
        assertEquals(PressVisual.IDLE, InteractionState(hoveredBy = setOf(poke), pressed = true, proximity = 1f, disabled = true).toPressVisual())
    }

    @Test fun everyPokeVisualRoundTrips() {
        val buttons = listOf(PokeButton(RectM(-0.015f, -0.015f, 0.015f, 0.015f)))
        val m = PokeStateMachine()
        val zs = (0..40).map { 0.08f - it * 0.0025f } + (0..40).map { -0.02f + it * 0.0025f }
        val seen = mutableSetOf<PressPhase>()
        zs.forEachIndexed { i, z ->
            val r = m.update(Vec3(0f, 0f, z), buttons, i * 20L)
            val states = r.toInteractionStates(poke)
            assertEquals(r.visuals, states.map { it.toPressVisual() })
            seen += r.visuals.map { it.phase }
        }
        assertEquals(PressPhase.values().toSet(), seen)
    }

    @Test fun everyFarPointerVisualRoundTrips() {
        val eye = Vec3(0f, 1.6f, 0f)
        val target = FarTarget(Pose3(Vec3(0f, 1.6f, -1.5f)), listOf(PokeButton(RectM(-0.05f, -0.05f, 0.05f, 0.05f))))
        val on = Ray3.of(eye, Vec3(0f, 1.6f, -1.5f) - eye)
        val p = FarPointer()
        val seen = mutableSetOf<PressPhase>()
        listOf(false, true, true, false).forEachIndexed { i, pinch ->
            val r = p.update(on, pinch, listOf(target), 16L * (i + 1))
            val states = r.toInteractionStates(ray)
            assertEquals(r.targets.map { it.visuals }, states.map { t -> t.map { it.toPressVisual() } })
            seen += r.targets[0].visuals.map { it.phase }
            if (r.targets[0].visuals[0].phase == PressPhase.PRESSED) assertTrue(states[0][0].selectedBy(InteractorKind.FAR_RAY))
        }
        assertEquals(setOf(PressPhase.NEAR, PressPhase.PRESSED), seen)
    }
}
