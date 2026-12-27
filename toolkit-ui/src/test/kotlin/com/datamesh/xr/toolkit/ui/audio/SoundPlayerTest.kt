// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.audio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.interaction.InteractionState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The AudioTrack player and the press sound effect on the JVM (Robolectric's audio track plays nothing). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SoundPlayerTest {
    @get:Rule val rule = createComposeRule()

    @Test fun audioTrackPlayerPlaysEverySoundAndReleases() {
        val player = AudioTrackSoundPlayer()
        for (s in XrSound.entries) { player.play(s, 0.5f); player.play(s, 0.5f) }
        player.release()
        player.play(XrSound.PRESS, 1f) // ignored after release
    }

    @Test fun pressSoundEffectPlaysOnTransitions() {
        val played = mutableListOf<XrSound>()
        val player = object : XrSoundPlayer {
            override fun play(sound: XrSound, volume: Float) { played += sound }
            override fun release() {}
        }
        var visual by mutableStateOf(PressVisual.IDLE)
        rule.setContent { PressSoundEffect(visual, player) }
        rule.waitForIdle()
        visual = PressVisual(PressPhase.NEAR, 0.5f)
        rule.waitForIdle()
        visual = PressVisual(PressPhase.PRESSED, 1f, 1f)
        rule.waitForIdle()
        visual = PressVisual.IDLE
        rule.waitForIdle()
        assertEquals(listOf(XrSound.HOVER, XrSound.PRESS, XrSound.RELEASE), played)
    }

    @Test fun interactionSoundEffectPlaysToggles() {
        val played = mutableListOf<XrSound>()
        val player = object : XrSoundPlayer {
            override fun play(sound: XrSound, volume: Float) { played += sound }
            override fun release() {}
        }
        var state by mutableStateOf(InteractionState.IDLE)
        rule.setContent { InteractionSoundEffect(state, player) }
        rule.waitForIdle()
        state = state.copy(toggled = true)
        rule.waitForIdle()
        state = state.copy(toggled = false)
        rule.waitForIdle()
        assertEquals(listOf(XrSound.TOGGLE_ON, XrSound.TOGGLE_OFF), played)
    }
}
