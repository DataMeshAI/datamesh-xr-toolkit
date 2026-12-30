// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The Confirm button of the palm-up hand menu, pressed by simulated hands on a virtual clock: the left palm comes up,
 * the right index finger pokes the button through the same code the adb receiver runs (`poke_button`), and the
 * app's own commands ([appCommands]) and procedure ([benchViceSteps]) take the click.
 *
 * Robolectric only supplies the app's string resources: the labels and the steps the app shows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConfirmButtonTest {
    private val res = RuntimeEnvironment.getApplication().resources
    private val labels = CommandLabels.from(res)
    private val procedure = MaintenanceProcedure(benchViceSteps(res))
    private val commands get() = appCommands(labels, procedure)
    private val confirm = commands.indexOfFirst { it.label == labels.confirm }
    private val sim = SimHands(buttonCount = commands.size, commands = { commands })

    /** Raises the left palm until the hand menu shows, and brings the right hand up to poke. */
    private fun raiseMenu() {
        assertTrue(sim.command("palm_up:left"))
        sim.step(1_000)
        assertTrue("the hand menu is shown", sim.menu.shown)
        assertTrue(sim.command("pointer:right"))
        sim.step(500)
    }

    /** Pokes the Confirm button with the right index finger and lets the press finish. */
    private fun pokeConfirm() {
        assertTrue("Confirm is on the shown menu", sim.command("poke_button:right:$confirm"))
        sim.step(1_500)
    }

    @Test fun confirmIsTheFirstButton() {
        assertEquals(0, confirm)
        assertEquals("Confirm", commands[confirm].label)
    }

    @Test fun pokingConfirmConfirmsTheStepAndShowsTheNextOne() {
        raiseMenu()
        pokeConfirm()

        assertEquals("one poke, one click", listOf(confirm), sim.clicks)
        assertEquals(setOf(0), procedure.confirmed)
        assertEquals(1, procedure.current)
        assertTrue("Confirm is ready for the next step", commands[confirm].enabled)
    }

    @Test fun eachPokeConfirmsOneStep() {
        raiseMenu()
        repeat(3) { pokeConfirm() }

        assertEquals(List(3) { confirm }, sim.clicks)
        assertEquals(setOf(0, 1, 2), procedure.confirmed)
        assertEquals(3, procedure.current)
    }

    @Test fun confirmOnAStepAlreadyConfirmedDoesNothing() {
        raiseMenu()
        pokeConfirm()
        procedure.back() // back to step 1, which is confirmed
        assertFalse("Confirm is disabled", commands[confirm].enabled)

        pokeConfirm()

        assertEquals("a disabled button does not click", listOf(confirm), sim.clicks)
        assertEquals(setOf(0), procedure.confirmed)
        assertEquals(0, procedure.current)
    }

    @Test fun confirmingEveryStepCompletesTheProcedure() {
        raiseMenu()
        repeat(procedure.steps.size) { pokeConfirm() }

        assertTrue(procedure.complete)
        assertEquals(procedure.steps.lastIndex, procedure.current)
        assertFalse("nothing left to confirm", commands[confirm].enabled)
    }

    @Test fun withoutTheHandMenuThereIsNothingToPoke() {
        assertFalse(sim.command("poke_button:right:$confirm"))
        sim.step(1_500)
        assertTrue(sim.clicks.isEmpty())
        assertTrue(procedure.confirmed.isEmpty())
    }
}
