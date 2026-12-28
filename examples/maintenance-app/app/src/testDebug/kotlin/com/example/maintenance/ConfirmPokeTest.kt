// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Confirm button of the palm-up hand menu, pressed by simulated hands on a virtual clock. The hands are driven
 * with the same text commands, and the same code, as the debug build's adb receiver; the engine runs the app's own
 * commands with their enabled flags, as the app does.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConfirmPokeTest {
    private val steps = 5

    @Test fun pokingConfirmConfirmsTheStepAndMovesToTheNext() {
        var procedure = Procedure(steps)
        val commands = composeAppCommands(procedure) { change -> procedure = change(procedure) }
        val confirm = commands.indexOfFirst { it.label == "Confirm" }
        assertEquals("Confirm is the hand menu's first button", 0, confirm)

        val sim = SimHands(commands.size, enabled = { commands[it].enabled }, onClick = { commands[it].onClick() })
        pressOnThePalmMenu(sim, confirm)

        assertEquals("one press clicks Confirm once, and nothing else", listOf(confirm), sim.clicks)
        assertEquals("step 1 is done", setOf(0), procedure.done)
        assertEquals("step 2 is shown", 1, procedure.index)
    }

    @Test fun pokingConfirmDoesNothingWhenTheStepIsAlreadyDone() {
        val start = Procedure(steps, index = 2, done = setOf(2))
        var procedure = start
        val commands = composeAppCommands(procedure) { change -> procedure = change(procedure) }
        val confirm = commands.indexOfFirst { it.label == "Confirm" }
        assertTrue("Confirm is disabled on a done step", !commands[confirm].enabled)

        val sim = SimHands(commands.size, enabled = { commands[it].enabled }, onClick = { commands[it].onClick() })
        pressOnThePalmMenu(sim, confirm)

        assertEquals("a disabled button does not click", emptyList<Int>(), sim.clicks)
        assertEquals(start, procedure)
    }

    /** Raises the left palm until the menu shows, brings the right hand up and pokes [button] with it. */
    private fun pressOnThePalmMenu(sim: SimHands, button: Int) {
        assertTrue(sim.command("palm_up:left"))
        sim.step(1_000)
        assertTrue("the palm-up menu is shown", sim.menu.shown)
        assertTrue(sim.command("pointer:right"))
        sim.step(500)
        assertTrue(sim.command("poke_button:right:$button"))
        sim.step(1_500)
    }
}
