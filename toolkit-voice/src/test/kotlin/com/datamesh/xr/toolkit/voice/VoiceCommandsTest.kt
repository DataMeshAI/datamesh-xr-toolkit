// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceCommandsTest {
    /** An engine driven by the test. */
    private class FakeEngine : SpeechEngine {
        override val state: StateFlow<SpeechState> = MutableStateFlow(SpeechState.IDLE)
        override val error: SpeechError? = null
        override val results = MutableSharedFlow<SpeechResult>(extraBufferCapacity = 8)
        override fun start() {}
        override fun stop() {}
        override fun close() {}
        fun say(text: String, final: Boolean = true) = results.tryEmit(SpeechResult(listOf(SpeechAlternative(text)), final))
    }

    private val ran = mutableListOf<String>()
    private val commands = listOf("Confirm", "Back").map { l -> XrCommand(l, null, CommandStyle.TONAL) { ran += l } }

    @Test fun finalResultRunsAndMarksTheCommandThenClears() = runTest {
        val engine = FakeEngine()
        val voice = VoiceCommands(engine, heardMs = 1_000)
        val unmatched = mutableListOf<String>()
        val job = launch { voice.run({ commands }, onUnmatched = { unmatched += it.text }) }
        runCurrent()

        engine.say("conf", final = false)
        engine.say("confirm please")
        engine.say("hello")
        runCurrent()
        assertEquals(listOf("Confirm"), ran)
        assertEquals(listOf("hello"), unmatched)
        assertEquals("Confirm", voice.heard.value)
        assertEquals(listOf(true, false), voice.mark(commands).map { it.heard })

        advanceTimeBy(1_001)
        runCurrent()
        assertNull(voice.heard.value)
        assertTrue(voice.mark(commands).none { it.heard })
        job.cancel()
    }

    @Test fun handleRunsTypedText() {
        val voice = VoiceCommands(FakeEngine())
        assertEquals("Back", voice.handle(SpeechResult(listOf(SpeechAlternative("BACK")), true), commands)?.label)
        assertNull(voice.handle(SpeechResult(listOf(SpeechAlternative("nope")), true), commands))
        assertEquals(listOf("Back"), ran)
        assertEquals("Back", voice.heard.value)
    }
}
