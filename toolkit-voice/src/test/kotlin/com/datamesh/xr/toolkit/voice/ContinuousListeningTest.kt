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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ContinuousListeningTest {
    /**
     * A one-shot engine like [SystemSpeechEngine]: [start] listens for one utterance; the test ends it with a recognizer
     * code or a result. [stop] only asks (the platform's callback comes later), so the state stays LISTENING until
     * [end]. [keepsListening] makes it an engine that listens until stopped, like Vosk.
     */
    private class FakeEngine(private val keepsListening: Boolean = false) : SpeechEngine {
        override val state = MutableStateFlow(SpeechState.IDLE)
        override var error: SpeechError? = null
        override val results = MutableSharedFlow<SpeechResult>(extraBufferCapacity = 8)
        val startTimes = mutableListOf<Long>()
        var stops = 0
        var clock: () -> Long = { 0 }

        /** When set, a start fails at once with this error (the state goes ERROR -> LISTENING -> ERROR in one call). */
        var failOnStart: SpeechError? = null

        override fun start() {
            if (state.value == SpeechState.LISTENING) return
            startTimes += clock()
            error = null
            state.value = SpeechState.LISTENING
            failOnStart?.let { error = it; state.value = SpeechState.ERROR }
        }

        override fun stop() {
            stops++
            if (keepsListening) state.value = SpeechState.IDLE
        }

        override fun close() {}

        /** The utterance ends with a final result: the state first, then the result, in SystemSpeechEngine's order. */
        fun hear(text: String) {
            state.value = SpeechState.IDLE
            results.tryEmit(SpeechResult(listOf(SpeechAlternative(text)), isFinal = true))
        }

        /** The utterance ends with a recognizer error code, mapped as the platform adapter maps it. */
        fun end(code: Int) {
            val e = errorFor(code)
            error = e
            state.value = if (e == null) SpeechState.IDLE else SpeechState.ERROR
        }
    }

    private val config = ContinuousListeningConfig(
        restartDelayMs = 300, firstRetryMs = 1_000, maxRetryMs = 8_000,
        quietAttemptsBeforeLongerGaps = 2, quietFirstGapMs = 5_000, quietMaxGapMs = 15_000,
    )

    private fun TestScope.started(engine: FakeEngine = FakeEngine()): Pair<FakeEngine, ContinuousListening> {
        engine.clock = { currentTime }
        val listening = ContinuousListening(engine, config)
        backgroundScope.launch { listening.run() }
        runCurrent()
        return engine to listening
    }

    @Test fun offAtFirstAndNothingStarts() = runTest {
        val (engine, listening) = started()
        advanceTimeBy(10_000)
        assertFalse(listening.on.value)
        assertEquals(ListeningStatus.OFF, listening.status.value)
        assertTrue(engine.startTimes.isEmpty())
    }

    @Test fun staysOnAcrossSeveralResults() = runTest {
        val (engine, listening) = started()
        listening.setOn(true)
        runCurrent()
        assertEquals(1, engine.startTimes.size)
        assertEquals(ListeningStatus.LISTENING, listening.status.value)
        repeat(3) { i ->
            engine.hear("number ${i + 1}")
            runCurrent()
            assertTrue(listening.on.value)
            assertEquals(ListeningStatus.WAITING, listening.status.value)
            advanceTimeBy(config.restartDelayMs + 1)
            assertEquals(i + 2, engine.startTimes.size)
            assertEquals(ListeningStatus.LISTENING, listening.status.value)
        }
    }

    @Test fun nothingHeardAndATimeoutListenAgain() = runTest {
        val (engine, listening) = started()
        listening.setOn(true)
        runCurrent()
        engine.end(SpeechRecognizer.ERROR_NO_MATCH)
        advanceTimeBy(config.restartDelayMs + 1)
        engine.end(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
        advanceTimeBy(config.restartDelayMs + 1)
        assertEquals(3, engine.startTimes.size)
        assertTrue(listening.on.value)
        assertEquals(ListeningStatus.LISTENING, listening.status.value)
    }

    @Test fun turningOffStopsAndALateResultDoesNotRestart() = runTest {
        val (engine, listening) = started()
        listening.setOn(true)
        runCurrent()
        listening.setOn(false)
        runCurrent()
        assertEquals(1, engine.stops)
        engine.hear("late")   // the final result for what was heard before the switch went off
        advanceTimeBy(60_000)
        assertEquals(1, engine.startTimes.size)
        assertEquals(ListeningStatus.OFF, listening.status.value)
    }

    @Test fun offThenOnAtOnceWaitsForTheStopInsteadOfStartingTwice() = runTest {
        val (engine, listening) = started()
        listening.setOn(true)
        runCurrent()
        listening.setOn(false)
        runCurrent()
        listening.setOn(true)   // the engine has not finished stopping: still LISTENING
        runCurrent()
        assertEquals(1, engine.startTimes.size)
        engine.end(SpeechRecognizer.ERROR_NO_MATCH)   // the stop completes
        advanceTimeBy(config.restartDelayMs + 1)
        assertEquals(2, engine.startTimes.size)
    }

    @Test fun pausingStopsAndResumingListensAgain() = runTest {
        val (engine, listening) = started()
        listening.setOn(true)
        runCurrent()
        listening.pause()
        runCurrent()
        assertEquals(1, engine.stops)
        engine.end(SpeechRecognizer.ERROR_NO_MATCH)
        advanceTimeBy(60_000)
        assertEquals(1, engine.startTimes.size)
        assertTrue("the switch stays on", listening.on.value)
        assertEquals(ListeningStatus.PAUSED, listening.status.value)
        listening.resume()
        runCurrent()
        assertEquals(2, engine.startTimes.size)
    }

    @Test fun cancellingRunStopsTheEngine() = runTest {
        val engine = FakeEngine()
        val listening = ContinuousListening(engine, config)
        val job = launch { listening.run() }
        listening.setOn(true)
        runCurrent()
        job.cancel()
        runCurrent()
        assertEquals(1, engine.stops)
        assertEquals(ListeningStatus.PAUSED, listening.status.value)
    }

    @Test fun errorsBackOffInsteadOfLooping() = runTest {
        val (engine, listening) = started()
        listening.setOn(true)
        runCurrent()
        // Busy, client (OTHER), network, busy, busy, busy: each ends an attempt as soon as it starts.
        val codes = listOf(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_NETWORK) +
            List(3) { SpeechRecognizer.ERROR_RECOGNIZER_BUSY }
        val waits = mutableListOf<Long>()
        for (code in codes) {
            val before = engine.startTimes.size
            val failedAt = currentTime
            engine.end(code)
            runCurrent()
            advanceTimeBy(config.maxRetryMs + 1)
            assertEquals("one attempt per wait", before + 1, engine.startTimes.size)
            waits += engine.startTimes.last() - failedAt
        }
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 8_000L, 8_000L), waits)
        assertTrue(listening.on.value)
        // A result resets the wait to the short restart gap.
        val heardAt = currentTime
        engine.hear("ok")
        advanceTimeBy(config.restartDelayMs + 1)
        assertEquals(config.restartDelayMs, engine.startTimes.last() - heardAt)
        engine.end(SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
        val failedAt = currentTime
        advanceTimeBy(config.maxRetryMs + 1)
        assertEquals("the first wait again", config.firstRetryMs, engine.startTimes.last() - failedAt)
    }

    @Test fun aStartThatFailsAtOnceBacksOffToo() = runTest {
        val engine = FakeEngine().apply { failOnStart = SpeechError.AUDIO }
        val (_, listening) = started(engine)
        listening.setOn(true)
        advanceTimeBy(20_000)
        // 0, 1 s, 3 s, 7 s, 15 s: five attempts in 20 s, not thousands.
        assertEquals(listOf(0L, 1_000L, 3_000L, 7_000L, 15_000L), engine.startTimes)
        assertEquals(ListeningStatus.WAITING, listening.status.value)
    }

    @Test fun noPermissionTurnsListeningOffAndSaysWhy() = runTest {
        val (engine, listening) = started()
        listening.setOn(true)
        runCurrent()
        engine.end(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
        advanceTimeBy(60_000)
        assertFalse(listening.on.value)
        assertEquals(SpeechError.NO_PERMISSION, listening.stoppedBy.value)
        assertEquals(ListeningStatus.OFF, listening.status.value)
        assertEquals(1, engine.startTimes.size)
        listening.setOn(true)   // after the app has the permission again
        runCurrent()
        assertNull(listening.stoppedBy.value)
        assertEquals(2, engine.startTimes.size)
    }

    @Test fun anEngineThatKeepsListeningIsLeftListening() = runTest {
        val (engine, listening) = started(FakeEngine(keepsListening = true))
        listening.setOn(true)
        runCurrent()
        engine.results.tryEmit(SpeechResult(listOf(SpeechAlternative("one")), true))
        engine.results.tryEmit(SpeechResult(listOf(SpeechAlternative("two")), true))
        advanceTimeBy(60_000)
        assertEquals(1, engine.startTimes.size)
        assertEquals(ListeningStatus.LISTENING, listening.status.value)
        listening.setOn(false)
        runCurrent()
        assertEquals(SpeechState.IDLE, engine.state.value)
    }

    @Test fun longSilenceWidensTheGapAndSpeechResetsIt() = runTest {
        val (engine, listening) = started()
        listening.setOn(true)
        runCurrent()
        val gaps = mutableListOf<Long>()
        fun endAndMeasure(end: () -> Unit) {
            val before = engine.startTimes.size
            val endedAt = currentTime
            end()
            advanceTimeBy(config.quietMaxGapMs + 1)
            assertEquals("one attempt per gap", before + 1, engine.startTimes.size)
            gaps += engine.startTimes.last() - endedAt
        }
        repeat(6) { endAndMeasure { engine.end(SpeechRecognizer.ERROR_SPEECH_TIMEOUT) } }
        assertEquals(listOf(300L, 300L, 5_000L, 10_000L, 15_000L, 15_000L), gaps)
        assertTrue(listening.on.value)
        // A final result is speech: the short gap again, and the silent count starts over.
        gaps.clear()
        endAndMeasure { engine.hear("eight six") }
        endAndMeasure { engine.end(SpeechRecognizer.ERROR_NO_MATCH) }
        endAndMeasure { engine.end(SpeechRecognizer.ERROR_NO_MATCH) }
        endAndMeasure { engine.end(SpeechRecognizer.ERROR_NO_MATCH) }
        assertEquals(listOf(300L, 300L, 300L, 5_000L), gaps)
        // A partial result alone is not: on a device the recogniser reports partials from noise and from the app's own
        // read-backs, which would keep the gap short for ever. The silent count goes on (the fourth silent attempt).
        gaps.clear()
        endAndMeasure {
            engine.results.tryEmit(SpeechResult(listOf(SpeechAlternative("eig")), isFinal = false))
            engine.end(SpeechRecognizer.ERROR_NO_MATCH)
        }
        assertEquals(listOf(10_000L), gaps)
    }

    @Test fun noListeningWhileTheAppSpeaks() = runTest {
        val engine = FakeEngine().also { it.clock = { currentTime } }
        val speaking = MutableStateFlow(false)
        val listening = ContinuousListening(engine, config.copy(afterSpeechMs = 500), speaking)
        backgroundScope.launch { listening.run() }
        listening.setOn(true)
        runCurrent()
        assertEquals(1, engine.startTimes.size)
        // A result, then the app reads it back: the attempt that would start 300 ms later waits for the read-back.
        engine.hear("reading eight six")
        speaking.value = true
        advanceTimeBy(5_000)
        assertEquals("nothing starts while it speaks", 1, engine.startTimes.size)
        assertEquals(ListeningStatus.WAITING, listening.status.value)
        speaking.value = false
        advanceTimeBy(499)
        assertEquals(1, engine.startTimes.size)
        advanceTimeBy(2)
        assertEquals("listening again a little after", 2, engine.startTimes.size)
        // A read-back that starts while listening stops the attempt; a result it produces is not speech.
        speaking.value = true
        runCurrent()
        assertEquals(1, engine.stops)
        engine.hear("reading eight six")
        advanceTimeBy(3_000)
        assertEquals(2, engine.startTimes.size)
        speaking.value = false
        advanceTimeBy(501)
        assertEquals(3, engine.startTimes.size)
        assertTrue(listening.on.value)
    }

    @Test fun theReadBackGateDropsResultsWhileTheAppSpeaks() = runTest {
        val engine = FakeEngine()
        val speaking = MutableStateFlow(false)
        val gate = ReadBackGate(engine, speaking)
        val got = mutableListOf<String>()
        backgroundScope.launch { gate.results.collect { got += it.text } }
        runCurrent()
        engine.hear("details")
        runCurrent()
        speaking.value = true
        engine.hear("reading eight six")
        runCurrent()
        speaking.value = false
        engine.hear("back")
        runCurrent()
        assertEquals(listOf("details", "back"), got)
        assertEquals(engine.state, gate.state)
    }

    @Test fun withNoShortSilentAttemptsOnlySpeechGetsTheShortGap() {
        // The pump example on the glasses: after a command, one attempt 300 ms later for a follow-up; after a silent
        // attempt, 10 s doubling to 30 s.
        val c = ContinuousListeningConfig(quietAttemptsBeforeLongerGaps = 0, quietFirstGapMs = 10_000, quietMaxGapMs = 30_000)
        assertEquals(listOf(300L, 10_000L, 20_000L, 30_000L, 30_000L), (0..4).map { restartDelayMs(it, c) })
    }

    @Test fun retryDelaysDoubleUpToTheCap() {
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 8_000L), (1..5).map { retryDelayMs(it, config) })
        assertEquals(8_000L, retryDelayMs(1_000, config))
    }
}
