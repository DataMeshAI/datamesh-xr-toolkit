// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Listens only while the user asks: a "Hold to talk" button ([press] on touch down, [release] on touch up), or a key or
 * an accessibility action that listens for one utterance ([tapToTalk]). Nothing restarts by itself, so on a device
 * whose recognition service plays a sound at every start and stop (the platform recogniser on Android XR glasses) the
 * user hears one pair of sounds per utterance, and only when they mean to speak. Use it instead of
 * [ContinuousListening] there (docs/voice.md, "Push to talk or keep listening").
 *
 * - **Hold.** [press] starts the engine; [release] stops it [PushToTalkConfig.graceMs] later, so the last words are not
 *   cut off, and the final result arrives after that from [SpeechEngine.results] as usual (the platform recogniser
 *   gives it when stopped). A one-shot engine that ends by itself while the button is still held (the user paused) is
 *   started again after [PushToTalkConfig.restartDelayMs].
 * - **Tap.** [tapToTalk] listens for one utterance: a one-shot engine ends by itself; an engine that keeps listening
 *   (`VoskSpeechEngine`) is stopped after its first final result. [release] or [cancel] end it early.
 * - **While the app speaks** ([speaking], for example [SystemTextToSpeech.speaking]): a press waits for the read-back
 *   to end ([PushToTalkStatus.WAITING]) and then listens, if still held, [PushToTalkConfig.afterSpeechMs] after it; a
 *   read-back that starts while listening stops the engine until it ends. Drop what is heard meanwhile with
 *   [ReadBackGate].
 * - **Errors.** Without the recording permission ([SpeechError.NO_PERMISSION]) it stops and says so in [stoppedBy]:
 *   ask for the permission, then press again. Any other error ends the press as well (no retry loop); [stoppedBy]
 *   says which.
 *
 * ```kotlin
 * val talk = remember(engine) { PushToTalk(engine, speaking = tts.speaking) }
 * LaunchedEffect(talk) { talk.run() }
 * Button(onClick = {}, modifier = Modifier.pointerInput(talk) {
 *     detectTapGestures(onPress = { talk.press(); tryAwaitRelease(); talk.release() })
 * }) { Text("Hold to talk") }
 * ```
 *
 * Call [run] on the thread the engine needs (the main thread for [SystemSpeechEngine]); [press], [release],
 * [tapToTalk] and [cancel] only record what the user asked, from any thread.
 *
 * @param engine the engine to start and stop. Closing it stays with the caller.
 * @param config the delays.
 * @param speaking whether the app is speaking, or null when it never speaks.
 */
public class PushToTalk @JvmOverloads constructor(
    private val engine: SpeechEngine,
    private val config: PushToTalkConfig = PushToTalkConfig(),
    private val speaking: StateFlow<Boolean>? = null,
) {
    private val want = MutableStateFlow(Want.NONE)
    private val _status = MutableStateFlow(PushToTalkStatus.IDLE)
    private val _stoppedBy = MutableStateFlow<SpeechError?>(null)

    /** What is happening: for the button's look (pressed and listening, waiting for a read-back, finishing). */
    public val status: StateFlow<PushToTalkStatus> = _status.asStateFlow()

    /** Why the last press ended by itself (an engine error, [SpeechError.NO_PERMISSION] first of all), or null. Cleared by the next press or tap. */
    public val stoppedBy: StateFlow<SpeechError?> = _stoppedBy.asStateFlow()

    /** The button is held: listen until [release]. */
    public fun press() {
        _stoppedBy.value = null
        want.value = Want.HOLD
    }

    /** The button is let go: stop listening after the grace, and let the final result come. */
    public fun release() {
        if (want.value == Want.HOLD || want.value == Want.TAP) want.value = Want.NONE
    }

    /** Listen for one utterance, without holding: for a key, a voice-access or TalkBack action. */
    public fun tapToTalk() {
        _stoppedBy.value = null
        want.value = Want.TAP
    }

    /** Stop at once, without the grace (the activity left the screen). A final result may still arrive. */
    public fun cancel() {
        want.value = Want.CANCEL
    }

    /** Starts and stops the engine as asked, until cancelled; stops the engine when cancelled. */
    public suspend fun run(): Nothing {
        try {
            want.collectLatest { w ->
                when (w) {
                    Want.HOLD -> listen(once = false)
                    Want.TAP -> listen(once = true)
                    Want.NONE -> finish(grace = true)
                    Want.CANCEL -> finish(grace = false)
                }
            }
            awaitCancellation()
        } finally {
            if (engine.state.value == SpeechState.LISTENING) engine.stop()
            _status.value = PushToTalkStatus.IDLE
        }
    }

    private suspend fun finish(grace: Boolean) {
        if (engine.state.value != SpeechState.LISTENING) {
            _status.value = PushToTalkStatus.IDLE
            return
        }
        _status.value = PushToTalkStatus.FINISHING
        if (grace) delay(config.graceMs)
        engine.stop()
        withTimeoutOrNull(config.finishTimeoutMs) { engine.state.first { it != SpeechState.LISTENING } }
        _status.value = PushToTalkStatus.IDLE
    }

    private suspend fun listen(once: Boolean): Unit = coroutineScope {
        val heardFinal = MutableStateFlow(false)
        val watch = if (once) launch { engine.results.collect { if (it.isFinal && speaking?.value != true) heardFinal.value = true } } else null
        try {
            while (true) {
                if (speaking?.value == true) {
                    _status.value = PushToTalkStatus.WAITING
                    if (engine.state.value == SpeechState.LISTENING) engine.stop()
                    speaking.first { !it }
                    delay(config.afterSpeechMs)
                    continue
                }
                when (engine.state.value) {
                    SpeechState.UNAVAILABLE -> { end(SpeechError.OTHER); return@coroutineScope }
                    SpeechState.LISTENING -> Unit
                    else -> engine.start()
                }
                if (engine.state.value != SpeechState.LISTENING) {
                    end(engine.error ?: SpeechError.OTHER)
                    return@coroutineScope
                }
                _status.value = PushToTalkStatus.LISTENING
                val talking = speaking ?: NOT_SPEAKING
                combine(engine.state, talking, heardFinal) { s, t, f -> s != SpeechState.LISTENING || t || f }.first { it }
                if (engine.state.value == SpeechState.LISTENING) {
                    // A read-back started (wait for it at the top), or a tap's engine keeps listening after its utterance.
                    engine.stop()
                    engine.state.first { it != SpeechState.LISTENING }
                    if (!heardFinal.value) continue
                }
                val ended = engine.state.value
                if (ended == SpeechState.ERROR) { end(engine.error ?: SpeechError.OTHER); return@coroutineScope }
                if (speaking?.value == true) continue
                if (once) { end(null); return@coroutineScope }
                // Still held and the one-shot engine ended by itself: the user paused. Listen again.
                _status.value = PushToTalkStatus.WAITING
                delay(config.restartDelayMs)
            }
        } finally {
            watch?.cancel()
        }
    }

    /** The press or tap is over by itself: [error] (null: a tap's utterance done). */
    private fun end(error: SpeechError?) {
        _stoppedBy.value = error
        _status.value = PushToTalkStatus.IDLE
        want.value = Want.NONE
    }

    private enum class Want { NONE, HOLD, TAP, CANCEL }
}

private val NOT_SPEAKING: StateFlow<Boolean> = MutableStateFlow(false)

/**
 * The delays of [PushToTalk]. Starting points: tune them on a device.
 *
 * @property graceMs how long the engine keeps listening after [PushToTalk.release], ms, so the last words are heard.
 * @property finishTimeoutMs how long to wait for the engine to stop after that, ms.
 * @property restartDelayMs the gap before listening again when a one-shot engine ends by itself while still held, ms.
 * @property afterSpeechMs the gap after the app stops speaking before listening, ms.
 */
public data class PushToTalkConfig(
    val graceMs: Long = 400,
    val finishTimeoutMs: Long = 3_000,
    val restartDelayMs: Long = 300,
    val afterSpeechMs: Long = 500,
) {
    init {
        require(graceMs >= 0 && finishTimeoutMs >= 0 && restartDelayMs >= 0 && afterSpeechMs >= 0) { "delays must not be negative" }
    }
}

/** What [PushToTalk] is doing. */
public enum class PushToTalkStatus {
    /** Not listening. */
    IDLE,

    /** Asked to listen, but waiting: for the app's read-back to end, or between two attempts while held. */
    WAITING,

    /** The engine is listening. */
    LISTENING,

    /** Let go: listening a moment longer for the last words, then stopping. */
    FINISHING,
}
