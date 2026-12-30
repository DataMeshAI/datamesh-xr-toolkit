// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.voice.CommandMatcher
import com.datamesh.xr.toolkit.voice.SpeechAlternative
import com.datamesh.xr.toolkit.voice.SpeechEngine
import com.datamesh.xr.toolkit.voice.SpeechError
import com.datamesh.xr.toolkit.voice.SpeechResult
import com.datamesh.xr.toolkit.voice.SpeechState
import com.datamesh.xr.toolkit.voice.VoiceCommands
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Voice runs the same [appCommands] as the dock and the hand menu: a final speech result that says a command's label
 * runs that command on the procedure and marks it heard. The recognizer is replaced by a silent engine; [VoiceCommands.handle] is what
 * [VoiceCommands.run] calls for every final result.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class VoiceCommandTest {
    // tutorial:k2-test begin
    @Test fun sayingALabelRunsThatCommand() {
        val procedure = MaintenanceProcedure(benchViceSteps(RuntimeEnvironment.getApplication().resources))
        val voice = VoiceCommands(SilentSpeech(), CommandMatcher())

        val heard = voice.handle(final("next"), composedCommands(procedure))
        assertEquals("Next", heard?.label)
        assertEquals("Next shows step 2", 1, procedure.current)
        val commands = composedCommands(procedure)
        assertTrue("the dock and the hand menu show it as heard", voice.mark(commands).single { it.label == "Next" }.heard)

        assertEquals("Confirm", voice.handle(final("confirm"), commands)?.label)
        assertEquals("Confirm confirms step 2 and shows step 3", setOf(1), procedure.confirmed)
        assertEquals(2, procedure.current)

        assertNull(voice.handle(final("open the window"), composedCommands(procedure)))
    }

    private fun final(text: String) = SpeechResult(listOf(SpeechAlternative(text)), isFinal = true)
    // tutorial:k2-test end

    /** The app's commands for [procedure] as it is now, composed with the app's string resources. */
    private fun composedCommands(procedure: MaintenanceProcedure): List<XrCommand> {
        var commands: List<XrCommand> = emptyList()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controller.get().setContent { commands = appCommands(procedure) }
        shadowOf(Looper.getMainLooper()).idle()
        controller.pause().stop().destroy()
        return commands
    }

    /** A recognizer that never hears anything: the test passes results to [VoiceCommands.handle] itself. */
    private class SilentSpeech : SpeechEngine {
        override val state: StateFlow<SpeechState> = MutableStateFlow(SpeechState.IDLE)
        override val error: SpeechError? = null
        override val results: Flow<SpeechResult> = emptyFlow()
        override fun start() {}
        override fun stop() {}
        override fun close() {}
    }
}
