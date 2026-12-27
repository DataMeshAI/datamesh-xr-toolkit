// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.audio

import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.PressVisual
import org.junit.Assert.assertEquals
import org.junit.Test

class SoundsForTest {
    private val idle = PressVisual.IDLE
    private val near = PressVisual(PressPhase.NEAR, proximity = 0.5f)
    private val pressed = PressVisual(PressPhase.PRESSED, 1f, 1f)

    @Test fun pressVisualTransitions() {
        assertEquals(listOf(XrSound.HOVER), soundsFor(idle, near))
        assertEquals(emptyList<XrSound>(), soundsFor(near, near.copy(proximity = 0.9f)))
        assertEquals(listOf(XrSound.PRESS), soundsFor(near, pressed))
        assertEquals(listOf(XrSound.RELEASE), soundsFor(pressed, near))
        assertEquals(listOf(XrSound.RELEASE), soundsFor(pressed, idle))
        assertEquals(emptyList<XrSound>(), soundsFor(near, idle))
        assertEquals("straight to pressed: no hover on top", listOf(XrSound.PRESS), soundsFor(idle, pressed))
    }

    @Test fun toggles() {
        val off = SoundInput(hovered = false, pressed = false, toggled = false)
        assertEquals(listOf(XrSound.TOGGLE_ON), soundsFor(off, off.copy(toggled = true)))
        assertEquals(listOf(XrSound.TOGGLE_OFF), soundsFor(off.copy(toggled = true), off))
        assertEquals("not a toggle", emptyList<XrSound>(), soundsFor(off.copy(toggled = null), off))
        assertEquals(XrSound.TOGGLE_ON, toggleSound(true))
    }

    @Test fun feedbackSettingsGateThePlayer() {
        val played = mutableListOf<Pair<XrSound, Float>>()
        val player = object : XrSoundPlayer {
            override fun play(sound: XrSound, volume: Float) { played += sound to volume }
            override fun release() {}
        }
        XrAudioFeedback(volume = 2f).play(player, XrSound.PRESS)
        XrAudioFeedback(hover = false).play(player, XrSound.HOVER)
        XrAudioFeedback.Off.play(player, XrSound.PRESS)
        assertEquals(listOf(XrSound.PRESS to 1f), played)
    }
}
