// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

/**
 * Keeps a [SpeechEngine] listening while the user wants it to, for a "Listen" switch. An engine such as
 * [SystemSpeechEngine] hears one utterance per [SpeechEngine.start] and then goes back to [SpeechState.IDLE], so a
 * switch bound to [SpeechState.LISTENING] turns itself off after every phrase. Bind the switch to [on] instead: while
 * it is on (and not [pause]d), [run] starts the engine again after each result, after "nothing was heard" and after a
 * timeout, with [ContinuousListeningConfig.restartDelayMs] between attempts (longer after several silent attempts in a
 * row: [ContinuousListeningConfig.quietFirstGapMs]). On an error it waits longer each time
 * ([ContinuousListeningConfig.firstRetryMs], doubling up to [ContinuousListeningConfig.maxRetryMs]) rather than
 * retrying in a tight loop. Without the recording permission ([SpeechError.NO_PERMISSION]) it turns [on] off and
 * says so in [stoppedBy]. An engine that keeps listening by itself (`VoskSpeechEngine`) is simply left listening.
 *
 * Only a final result counts as speech for the gaps: a partial result alone (often noise) does not. With [speaking]
 * (for example [SystemTextToSpeech.speaking]) it does not listen while the app is speaking: an attempt running when a
 * read-back starts is stopped, and the next starts [ContinuousListeningConfig.afterSpeechMs] after it ends, so the
 * microphone does not hear the app's own voice; a result while it speaks does not count as speech either. Drop the
 * results heard meanwhile with [ReadBackGate].
 *
 * ```kotlin
 * val listening = remember(engine) { ContinuousListening(engine) }
 * LaunchedEffect(listening) { listening.run() }
 * val on by listening.on.collectAsState()
 * XrSwitch("Listen", on) { listening.setOn(it) }   // request RECORD_AUDIO first
 * // and listening.pause() / listening.resume() with the activity's ON_PAUSE / ON_RESUME
 * ```
 *
 * Call [run] on the thread the engine needs (the main thread for [SystemSpeechEngine]). Results still come from
 * [SpeechEngine.results], for example into [VoiceCommands.run]; a final result for what was heard just before the
 * switch was turned off may still arrive.
 *
 * @param engine the engine to keep listening. Closing it stays with the caller.
 * @param config the delays between attempts.
 * @param speaking whether the app is speaking (a text-to-speech read-back), or null when it never speaks.
 */
public class ContinuousListening @JvmOverloads constructor(
    private val engine: SpeechEngine,
    private val config: ContinuousListeningConfig = ContinuousListeningConfig(),
    private val speaking: StateFlow<Boolean>? = null,
) {
    private val _on = MutableStateFlow(false)
    private val _paused = MutableStateFlow(false)
    private val _status = MutableStateFlow(ListeningStatus.OFF)
    private val _stoppedBy = MutableStateFlow<SpeechError?>(null)

    /** What the user asked for: the switch's state. It stays on between utterances. Off at first. */
    public val on: StateFlow<Boolean> = _on.asStateFlow()

    /** Whether the app has paused listening ([pause]), for example while its activity is not in front. */
    public val paused: StateFlow<Boolean> = _paused.asStateFlow()

    /** What is happening from moment to moment, for a subtle hint next to the switch (not for the switch itself). */
    public val status: StateFlow<ListeningStatus> = _status.asStateFlow()

    /**
     * Why listening turned [on] off by itself ([SpeechError.NO_PERMISSION]: ask for the permission again), or null.
     * Cleared when [on] is set again.
     */
    public val stoppedBy: StateFlow<SpeechError?> = _stoppedBy.asStateFlow()

    /** Turns listening on or off, as the user sets the switch. Turning it off stops the engine. */
    public fun setOn(on: Boolean) {
        if (on) _stoppedBy.value = null
        _on.value = on
    }

    /** Stops the engine for now, keeping [on] as it is (the activity left the screen). */
    public fun pause() {
        _paused.value = true
    }

    /** Listens again after [pause] if [on] is set. */
    public fun resume() {
        _paused.value = false
    }

    /** Keeps the engine listening while [on] is set and not [paused], until cancelled; stops the engine when cancelled. */
    public suspend fun run(): Nothing {
        try {
            combine(_on, _paused) { on, paused -> on && !paused }.distinctUntilChanged().collectLatest { wanted ->
                if (wanted) keepListening() else stopEngine()
            }
            awaitCancellation()
        } finally {
            if (engine.state.value == SpeechState.LISTENING) engine.stop()
            _status.value = idleStatus()
        }
    }

    private fun stopEngine() {
        if (engine.state.value == SpeechState.LISTENING) engine.stop()
        _status.value = idleStatus()
    }

    private fun idleStatus(): ListeningStatus = if (_on.value) ListeningStatus.PAUSED else ListeningStatus.OFF

    private suspend fun keepListening(): Unit = coroutineScope {
        // Whether the current attempt heard anything (a partial or a final result), to tell speech from silence.
        var heard = false
        val watch = launch { engine.results.collect { if (it.isFinal && speaking?.value != true) heard = true } }
        var failures = 0
        var quiet = 0
        while (true) {
            if (speaking?.value == true) {
                // The app is speaking: not now. Listen again a little after it stops.
                _status.value = ListeningStatus.WAITING
                if (engine.state.value == SpeechState.LISTENING) engine.stop()
                speaking.first { !it }
                delay(config.afterSpeechMs)
                continue
            }
            when (engine.state.value) {
                SpeechState.UNAVAILABLE -> {
                    _status.value = ListeningStatus.WAITING
                    engine.state.first { it != SpeechState.UNAVAILABLE }
                    continue
                }
                // Still listening (an engine that keeps listening, or a stop that has not finished yet): wait for it.
                SpeechState.LISTENING -> Unit
                else -> engine.start()
            }
            // The loop waits for the engine's state, not for its changes: a start that fails at once can go
            // ERROR -> LISTENING -> ERROR faster than a collector sees it.
            if (engine.state.value != SpeechState.LISTENING) {
                _status.value = ListeningStatus.WAITING
                if (!retryAfterError(++failures)) break
                continue
            }
            heard = false
            _status.value = ListeningStatus.LISTENING
            val talking = speaking ?: NEVER
            combine(engine.state, talking) { state, speaks -> state != SpeechState.LISTENING || speaks }.first { it }
            if (engine.state.value == SpeechState.LISTENING) {
                // A read-back started while listening: stop, and wait for it (at the top of the loop).
                engine.stop()
                engine.state.first { it != SpeechState.LISTENING }
                yield()
                continue
            }
            val end = engine.state.value
            yield()   // let a final result emitted with the end reach the watcher first
            _status.value = ListeningStatus.WAITING
            if (speaking?.value == true && end != SpeechState.ERROR) continue
            when (end) {
                SpeechState.ERROR -> if (!retryAfterError(++failures)) break
                SpeechState.UNAVAILABLE -> Unit
                // A result, or nothing heard, or a timeout: listen again after a short gap (an immediate restart is
                // often refused as busy). After several silent attempts in a row the gap grows, since many
                // recognition services play a sound at every start and stop.
                else -> {
                    failures = 0
                    quiet = if (heard) 0 else quiet + 1
                    delay(restartDelayMs(quiet, config))
                }
            }
        }
        watch.cancel()
    }

    /** Waits before the next attempt; false (and [on] turned off) when retrying cannot help. */
    private suspend fun retryAfterError(failures: Int): Boolean {
        if (engine.error == SpeechError.NO_PERMISSION) {
            _stoppedBy.value = SpeechError.NO_PERMISSION
            _status.value = ListeningStatus.OFF
            _on.value = false
            return false
        }
        delay(retryDelayMs(failures, config))
        return true
    }
}

/** A flow that never says the app is speaking. */
private val NEVER: StateFlow<Boolean> = MutableStateFlow(false)

/** The gap before listening again after [quiet] silent attempts in a row (0: the last attempt heard speech). */
internal fun restartDelayMs(quiet: Int, config: ContinuousListeningConfig): Long {
    if (quiet <= config.quietAttemptsBeforeLongerGaps) return config.restartDelayMs
    var d = config.quietFirstGapMs
    repeat((quiet - config.quietAttemptsBeforeLongerGaps - 1).coerceIn(0, 30)) { d = (d * 2).coerceAtMost(config.quietMaxGapMs) }
    return d.coerceAtMost(config.quietMaxGapMs).coerceAtLeast(config.restartDelayMs)
}

/** How long to wait before attempt [failures] + 1 after that many errors in a row: doubling, capped. */
internal fun retryDelayMs(failures: Int, config: ContinuousListeningConfig): Long {
    var d = config.firstRetryMs.coerceAtLeast(1)
    repeat((failures - 1).coerceIn(0, 30)) { d = (d * 2).coerceAtMost(config.maxRetryMs) }
    return d.coerceAtMost(config.maxRetryMs.coerceAtLeast(1))
}

/**
 * The delays [ContinuousListening] waits between attempts. The defaults are starting points: tune them on a device.
 *
 * Many recognition services play a short sound each time listening starts and stops, and nothing in the platform API
 * turns it off. In silence a one-shot engine ends an attempt every few seconds, so after
 * [quietAttemptsBeforeLongerGaps] silent attempts in a row the gap grows, from [quietFirstGapMs] doubling up to
 * [quietMaxGapMs]; speech resets it. Speech in a gap is not heard. For no longer gaps, set [quietFirstGapMs] and
 * [quietMaxGapMs] to [restartDelayMs].
 *
 * @property restartDelayMs the gap before listening again after a result, nothing heard or a timeout, ms.
 * @property firstRetryMs the wait after the first error in a row, ms; it doubles with each further error.
 * @property maxRetryMs the longest wait after errors, ms.
 * @property quietAttemptsBeforeLongerGaps how many silent attempts in a row keep the short gap.
 * @property quietFirstGapMs the gap after the next silent attempt, ms.
 * @property quietMaxGapMs the longest gap after silent attempts, ms.
 * @property afterSpeechMs the gap after the app stops speaking before listening again, ms (see
 *   [ContinuousListening]'s `speaking`): room for the last of the read-back to die away.
 */
public data class ContinuousListeningConfig(
    val restartDelayMs: Long = 300,
    val firstRetryMs: Long = 1_000,
    val maxRetryMs: Long = 15_000,
    val quietAttemptsBeforeLongerGaps: Int = 2,
    val quietFirstGapMs: Long = 5_000,
    val quietMaxGapMs: Long = 15_000,
    val afterSpeechMs: Long = 500,
)

/** What [ContinuousListening] is doing from moment to moment. */
public enum class ListeningStatus {
    /** The switch is off. */
    OFF,

    /** The engine is listening. */
    LISTENING,

    /** The switch is on and the engine is between attempts: after an utterance, or waiting after an error. */
    WAITING,

    /** The switch is on, but the app paused listening ([ContinuousListening.pause]) or [ContinuousListening.run] stopped. */
    PAUSED,
}
