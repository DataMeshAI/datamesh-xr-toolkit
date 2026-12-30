// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The adb commands the debug build takes, run on simulated hands with a virtual clock. */
class SimCommandTest {
    // tutorial:k4-sim-test begin
    @Test fun palmUpShowsTheMenuAndPokeButtonClicksThatButton() {
        val sim = SimHands(buttonCount = 3)
        assertFalse("no menu to poke yet", sim.command("poke_button:right:1"))
        assertTrue(sim.command("palm_up:left"))
        sim.step(1_000)
        assertTrue(sim.menu.shown)
        assertTrue(sim.command("pointer:right"))
        sim.step(500)
        assertTrue(sim.command("poke_button:right:1"))
        sim.step(1_500)
        assertEquals(listOf(1), sim.clicks)
    }
    // tutorial:k4-sim-test end

    @Test fun unknownCommandsAreRefused() {
        val sim = SimHands(buttonCount = 3)
        assertFalse(sim.command("wave:left"))
        assertFalse(sim.command("poke_button:right:7"))
    }
}
