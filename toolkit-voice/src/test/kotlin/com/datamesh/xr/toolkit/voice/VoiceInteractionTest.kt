// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.interaction.InteractionRegistry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceInteractionTest {
    private object Engine : SpeechEngine {
        override val state: StateFlow<SpeechState> = MutableStateFlow(SpeechState.IDLE)
        override val error: SpeechError? = null
        override val results = MutableSharedFlow<SpeechResult>()
        override fun start() {}
        override fun stop() {}
        override fun close() {}
    }

    private val commands = listOf("Lights", "Fan").map { XrCommand(it, null, CommandStyle.TONAL) {} }
    private fun say(text: String) = SpeechResult(listOf(SpeechAlternative(text)), isFinal = true)

    @Test fun contributionSelectsTheMappedControlByVoice() {
        val c = heardContribution("Lights") { if (it == "Lights") 1 else null }
        assertEquals(setOf(1), c.keys)
        assertTrue(c.getValue(1).heard)
        assertTrue(heardContribution<Int>("Fan") { null }.isEmpty())
        assertTrue(heardContribution<Int>(null) { 1 }.isEmpty())
    }

    @Test fun heardCommandMarksTheRegisteredControlUntilTheMarkClears() = runTest {
        val registry = InteractionRegistry<String>().apply { register("Lights"); register("Fan") }
        val voice = VoiceCommands(Engine, heardMs = 1_000)
        val run = launch { voice.run({ commands }) }
        val report = launch { voice.reportHeardTo(registry) { it } }
        runCurrent()
        voice.handle(say("lights"), commands)
        runCurrent()
        assertTrue(registry.state("Lights").heard)
        assertFalse(registry.state("Fan").heard)
        advanceTimeBy(1_001); runCurrent()
        assertFalse(registry.state("Lights").heard)
        voice.handle(say("fan"), commands); runCurrent()
        report.cancel(); runCurrent()
        assertFalse("cancelling clears the contribution", registry.state("Fan").heard)
        run.cancel()
    }
}
