// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.interaction

import com.datamesh.xr.toolkit.input.HandSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InteractionRegistryTest {
    private val poke = Interactor(InteractorKind.POKE, HandSide.RIGHT)
    private val ray = Interactor(InteractorKind.FAR_RAY, HandSide.LEFT)
    private val voice = Interactor(InteractorKind.VOICE)
    private fun hover(i: Interactor, proximity: Float = 1f) = InteractionState(hoveredBy = setOf(i), proximity = proximity)

    @Test fun registeredControlsStartIdleInOrder() {
        val r = InteractionRegistry<String>()
        r.register("b"); r.register("a", toggled = true)
        assertEquals(listOf("b", "a"), r.states.value.keys.toList())
        assertEquals(InteractionState.IDLE, r.state("b"))
        assertEquals(InteractionState(toggled = true), r.state("a"))
        assertEquals(InteractionState.IDLE, r.state("missing"))
    }

    @Test fun sourcesMergePerControl() {
        val r = InteractionRegistry<String>()
        r.register("ok")
        r.report(poke, mapOf("ok" to hover(poke, 0.3f)))
        r.report(ray, mapOf("ok" to InteractionState(hoveredBy = setOf(ray), selectedBy = setOf(ray), pressed = true, selectedness = 1f, proximity = 1f)))
        val s = r.state("ok")
        assertEquals(setOf(poke, ray), s.hoveredBy); assertTrue(s.pressed); assertEquals(1f, s.selectedness); assertEquals(1f, s.proximity)
    }

    @Test fun aReportReplacesTheSourcesPreviousOne() {
        val r = InteractionRegistry<String>()
        r.register("a"); r.register("b")
        r.report(ray, mapOf("a" to hover(ray)))
        r.report(ray, mapOf("b" to hover(ray)))
        assertFalse(r.state("a").hovered); assertTrue(r.state("b").hovered)
        r.report(ray, emptyMap())
        assertFalse(r.state("b").hovered)
        r.report(voice, mapOf("a" to InteractionState(selectedBy = setOf(voice))))
        assertTrue(r.state("a").heard)
        r.clear(voice)
        assertEquals(InteractionState.IDLE, r.state("a"))
    }

    @Test fun declarationsWinOverContributions() {
        val r = InteractionRegistry<String>()
        r.register("t")
        r.report(poke, mapOf("t" to InteractionState(hoveredBy = setOf(poke), toggled = true, disabled = true)))
        assertFalse(r.state("t").toggled); assertFalse(r.state("t").disabled); assertTrue(r.state("t").hovered)
        r.setToggled("t", true)
        assertTrue(r.state("t").toggled)
    }

    @Test fun disabledControlsAreNeverHoveredOrPressed() {
        val r = InteractionRegistry<String>()
        r.register("d", toggled = true, disabled = true)
        r.report(poke, mapOf("d" to InteractionState(hoveredBy = setOf(poke), selectedBy = setOf(poke), pressed = true, selectedness = 1f, proximity = 1f)))
        assertEquals(InteractionState(toggled = true, disabled = true), r.state("d"))
        r.setDisabled("d", false)
        assertTrue(r.state("d").pressed); assertTrue(r.state("d").toggled)
    }

    @Test fun unregisteredKeysAreIgnoredUntilRegistered() {
        val r = InteractionRegistry<String>()
        r.report(poke, mapOf("later" to hover(poke)))
        assertTrue(r.states.value.isEmpty())
        r.setToggled("later", true)
        r.register("later")
        assertTrue(r.state("later").hovered); assertFalse(r.state("later").toggled)
        r.unregister("later")
        assertTrue(r.states.value.isEmpty())
    }

    @Test fun everyChangePublishesANewMap() {
        val r = InteractionRegistry<Int>()
        r.register(1)
        val before = r.states.value
        r.report(poke, mapOf(1 to hover(poke)))
        assertFalse(before[1]!!.hovered)
        assertTrue(r.states.value[1]!!.hovered)
    }
}
