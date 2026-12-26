// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ControlCommandsTest {
    @Test fun toggleCommandsUseTheCallersPhrases() {
        val calls = mutableListOf<Boolean>()
        val cmds = toggleCommands(XrTogglePhrases("Lights on", "Lights off", "Switch lights"), checked = true, onCheckedChange = { calls += it })
        assertEquals(listOf("Lights on", "Lights off", "Switch lights"), cmds.map { it.label })
        cmds.forEach { assertNull(it.icon) }
        cmds.forEach { it.onClick() }
        assertEquals(listOf(true, false, false), calls)
    }

    @Test fun toggleWithoutAToggleFlipPhraseHasTwoCommands() {
        val cmds = toggleCommands(XrTogglePhrases("A on", "A off"), checked = false, onCheckedChange = {}, enabled = false)
        assertEquals(2, cmds.size)
        cmds.forEach { assertFalse(it.enabled) }
    }

    @Test fun sliderCommandsStepAndJump() {
        var v = 4f
        fun cmds() = sliderCommands(XrSliderPhrases("Louder", "Quieter", "Mute", "Loudest"), v, { v = it }, 0f..10f, steps = 4)
        assertEquals(listOf("Louder", "Quieter", "Mute", "Loudest"), cmds().map { it.label })
        cmds()[0].onClick(); assertEquals(6f, v, 1e-5f)
        cmds()[1].onClick(); cmds()[1].onClick(); assertEquals(2f, v, 1e-5f)
        cmds()[3].onClick(); assertEquals(10f, v, 0f)
        cmds()[0].onClick(); assertEquals(10f, v, 0f)
        cmds()[2].onClick(); assertEquals(0f, v, 0f)
    }

    @Test fun sliderPhrasesMayOmitTheEnds() {
        assertEquals(2, sliderCommands(XrSliderPhrases("Up", "Down"), 0.5f, {}).size)
    }

    @Test fun listItemCommandsSelectByIndex() {
        var picked = -1
        val cmds = listItemCommands(listOf("Lobby", "Workshop"), { picked = it })
        assertEquals(listOf("Lobby", "Workshop"), cmds.map { it.label })
        cmds[1].onClick()
        assertEquals(1, picked)
    }
}
