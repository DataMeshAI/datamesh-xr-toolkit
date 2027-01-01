// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

import android.speech.SpeechRecognizer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PushToTalkTest {
    /**
     * A one-shot engine like [SystemSpeechEngine]: [start] listens; [stop] asks, and the platform's final result comes
     * with the end ([stopDelivers]). [keepsListening] makes it an engine that listens until stopped, like Vosk.
     */
    private class FakeEngine(private val keepsListening: Boolean = false) : SpeechEngine {
        override val state = MutableStateFlow(SpeechState.IDLE)
        override var error: SpeechError? = null
        override val results = MutableSharedFlow<SpeechResult>(extraBufferCapacity = 8)
        val startTimes = mutableListOf<Long>()
        val stopTimes = mutableListOf<Long>()
        var clock: () -> Long = { 0 }
        var failOnStart: SpeechError? = null
        /** What a stop delivers as the final result, or null (nothing heard). */
        var stopDelivers: String? = null

        override fun start() {
            if (state.value == SpeechState.LISTENING) return
            startTimes += clock()
            error = null
            state.value = SpeechState.LISTENING
            failOnStart?.let { error = it; state.value = SpeechState.ERROR }
        }

        override fun stop() {
            stopTimes += clock()
            if (state.value != SpeechState.LISTENING) return
            state.value = SpeechState.IDLE
            stopDelivers?.let { results.tryEmit(SpeechResult(listOf(SpeechAlternative(it)), isFinal = true)) }
        }

        override fun close() {}

        fun hear(text: String, final: Boolean = true) {
            if (final && !keepsListening) state.value = SpeechState.IDLE
            results.tryEmit(SpeechResult(listOf(SpeechAlternative(text)), isFinal = final))
        }

        fun end(code: Int) {
            val e = errorFor(code)
            error = e
            state.value = if (e == null) SpeechState.IDLE else SpeechState.ERROR
        }
    }

    private val config = PushToTalkConfig(graceMs = 400, finishTimeoutMs = 3_000, restartDelayMs = 300, afterSpeechMs = 500)

    private fun TestScope.started(engine: FakeEngine = FakeEngine(), speaking: MutableStateFlow<Boolean>? = null): Triple<FakeEngine, PushToTalk, MutableList<String>> {
        engine.clock = { currentTime }
        val talk = PushToTalk(engine, config, speaking)
        val heard = mutableListOf<String>()
        backgroundScope.launch { talk.run() }
        backgroundScope.launch { engine.results.collect { if (it.isFinal) heard += it.text } }
        runCurrent()
        return Triple(engine, talk, heard)
    }

    @Test fun nothingListensUntilPressed() = runTest {
        val (engine, talk, _) = started()
        advanceTimeBy(60_000)
        assertEquals(emptyList<Long>(), engine.startTimes)
        assertEquals(PushToTalkStatus.IDLE, talk.status.value)
    }

    @Test fun pressListensAndReleaseStopsAfterTheGraceWithTheFinalResult() = runTest {
        val (engine, talk, heard) = started()
        talk.press()
        runCurrent()
        assertEquals(listOf(0L), engine.startTimes)
        assertEquals(PushToTalkStatus.LISTENING, talk.status.value)
        advanceTimeBy(2_000)
        engine.stopDelivers = "details"
        talk.release()
        runCurrent()
        assertEquals(PushToTalkStatus.FINISHING, talk.status.value)
        advanceTimeBy(399)
        assertEquals("the last words are still heard", emptyList<Long>(), engine.stopTimes)
        advanceTimeBy(2)
        assertEquals(listOf(2_400L), engine.stopTimes)
        assertEquals(listOf("details"), heard)
        assertEquals(PushToTalkStatus.IDLE, talk.status.value)
        // No restart afterwards: one start and one stop per utterance.
        advanceTimeBy(60_000)
        assertEquals(1, engine.startTimes.size)
        assertNull(talk.stoppedBy.value)
    }

    @Test fun aOneShotEngineThatEndsWhileHeldIsStartedAgain() = runTest {
        val (engine, talk, heard) = started()
        talk.press()
        runCurrent()
        engine.hear("sensor location")
        advanceTimeBy(299)
        assertEquals(1, engine.startTimes.size)
        advanceTimeBy(2)
        assertEquals(2, engine.startTimes.size)
        engine.end(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
        advanceTimeBy(301)
        assertEquals(3, engine.startTimes.size)
        talk.release()
        advanceTimeBy(1_000)
        assertEquals(listOf("sensor location"), heard)
        assertEquals(PushToTalkStatus.IDLE, talk.status.value)
    }

    @Test fun aPressDuringAReadBackWaitsAndAReleaseThenStartsNothing() = runTest {
        val speaking = MutableStateFlow(true)
        val (engine, talk, _) = started(speaking = speaking)
        talk.press()
        runCurrent()
        assertEquals(PushToTalkStatus.WAITING, talk.status.value)
        assertEquals(emptyList<Long>(), engine.startTimes)
        // Let go while it still speaks: nothing starts, then or after.
        talk.release()
        runCurrent()
        speaking.value = false
        advanceTimeBy(10_000)
        assertEquals(emptyList<Long>(), engine.startTimes)
        assertEquals(PushToTalkStatus.IDLE, talk.status.value)
        // Held through the read-back: listens a little after it ends.
        speaking.value = true
        talk.press()
        runCurrent()
        speaking.value = false
        advanceTimeBy(499)
        assertEquals(emptyList<Long>(), engine.startTimes)
        advanceTimeBy(2)
        assertEquals(1, engine.startTimes.size)
        assertEquals(PushToTalkStatus.LISTENING, talk.status.value)
    }

    @Test fun aReadBackWhileListeningStopsTheEngineAndReleasingDuringItEndsThePress() = runTest {
        val speaking = MutableStateFlow(false)
        val (engine, talk, _) = started(speaking = speaking)
        talk.press()
        runCurrent()
        speaking.value = true
        runCurrent()
        assertEquals(1, engine.stopTimes.size)
        assertEquals(PushToTalkStatus.WAITING, talk.status.value)
        talk.release()
        runCurrent()
        speaking.value = false
        advanceTimeBy(10_000)
        assertEquals(1, engine.startTimes.size)
        assertEquals(PushToTalkStatus.IDLE, talk.status.value)
    }

    @Test fun withoutThePermissionItStopsAndSaysWhy() = runTest {
        val (engine, talk, _) = started()
        engine.failOnStart = SpeechError.NO_PERMISSION
        talk.press()
        runCurrent()
        advanceTimeBy(10_000)
        assertEquals("no retry loop", 1, engine.startTimes.size)
        assertEquals(SpeechError.NO_PERMISSION, talk.stoppedBy.value)
        assertEquals(PushToTalkStatus.IDLE, talk.status.value)
        talk.release()
        // Granted, pressed again: it listens, and the reason is cleared.
        engine.failOnStart = null
        talk.press()
        runCurrent()
        assertNull(talk.stoppedBy.value)
        assertEquals(PushToTalkStatus.LISTENING, talk.status.value)
    }

    @Test fun anErrorEndsThePressWithoutRetrying() = runTest {
        val (engine, talk, _) = started()
        talk.press()
        runCurrent()
        engine.end(SpeechRecognizer.ERROR_NETWORK)
        advanceTimeBy(10_000)
        assertEquals(1, engine.startTimes.size)
        assertEquals(SpeechError.NETWORK, talk.stoppedBy.value)
        assertEquals(PushToTalkStatus.IDLE, talk.status.value)
    }

    @Test fun tapToTalkListensForOneUtterance() = runTest {
        val (engine, talk, heard) = started()
        talk.tapToTalk()
        runCurrent()
        assertEquals(PushToTalkStatus.LISTENING, talk.status.value)
        engine.hear("back")
        advanceTimeBy(10_000)
        assertEquals(1, engine.startTimes.size)
        assertEquals(listOf("back"), heard)
        assertEquals(PushToTalkStatus.IDLE, talk.status.value)
        // Nothing heard: the engine's own timeout ends it too, with no restart.
        talk.tapToTalk()
        runCurrent()
        engine.end(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
        advanceTimeBy(10_000)
        assertEquals(2, engine.startTimes.size)
        assertEquals(PushToTalkStatus.IDLE, talk.status.value)
    }

    @Test fun tapToTalkStopsAnEngineThatKeepsListeningAfterItsFirstResult() = runTest {
        val (engine, talk, heard) = started(FakeEngine(keepsListening = true))
        talk.tapToTalk()
        runCurrent()
        engine.hear("det", final = false)
        runCurrent()
        assertEquals(SpeechState.LISTENING, engine.state.value)
        engine.hear("details")
        runCurrent()
        assertEquals(SpeechState.IDLE, engine.state.value)
        assertEquals(listOf("details"), heard)
        assertEquals(PushToTalkStatus.IDLE, talk.status.value)
    }

    @Test fun cancelStopsAtOnce() = runTest {
        val (engine, talk, _) = started()
        talk.press()
        runCurrent()
        advanceTimeBy(1_000)
        talk.cancel()
        runCurrent()
        assertEquals(listOf(1_000L), engine.stopTimes)
        assertEquals(PushToTalkStatus.IDLE, talk.status.value)
    }
}
