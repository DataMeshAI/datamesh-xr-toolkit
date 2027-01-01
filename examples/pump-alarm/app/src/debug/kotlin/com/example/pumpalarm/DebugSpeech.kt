// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.datamesh.xr.toolkit.voice.SpeechAlternative
import com.datamesh.xr.toolkit.voice.SpeechEngine
import com.datamesh.xr.toolkit.voice.SpeechError
import com.datamesh.xr.toolkit.voice.SpeechResult
import com.datamesh.xr.toolkit.voice.SpeechState
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.merge

/**
 * Debug builds only (this source set is not in a release build): [engine] plus speech typed in with adb, for the
 * emulator, whose microphone hears nothing useful. The text goes through the same path as heard speech (a final
 * result of the engine, matched by `VoiceCommands`, then the industrial kit's fields):
 *
 * ```bash
 * adb shell am broadcast -a com.example.pumpalarm.SAY --es text "bearing noise"
 * adb shell am broadcast -a com.example.pumpalarm.ONE_SHOT_SPEECH   # then the typed speech acts as a one-shot recogniser
 * ```
 *
 * After `ONE_SHOT_SPEECH` the typed speech stands in for the platform recogniser, one utterance per start: "Hold to
 * talk" shows up even where the emulator has no recognition service, typed text is heard only while it is listening
 * (the button held), and each utterance ends the attempt, as on a device. Each start is logged ("debug speech:
 * start"), so the starts per press can be counted in logcat.
 */
@Composable
fun rememberDebugSpeech(engine: SpeechEngine): SpeechEngine {
    val context = LocalContext.current
    val typed = remember(engine) { TypedSpeech(engine) }
    LaunchedEffect(typed) { typed.mirror() }
    DisposableEffect(typed) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action == OneShotAction) {
                    Log.i(PumpDevice.LogTag, "debug speech: typed speech is a one-shot recogniser")
                    typed.oneShot()
                    return
                }
                val text = intent.getStringExtra("text")?.takeIf { it.isNotBlank() } ?: return
                Log.i(PumpDevice.LogTag, "typed speech: $text")
                typed.say(text)
            }
        }
        val filter = IntentFilter().apply { addAction(SayAction); addAction(OneShotAction) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return typed
}

private const val SayAction = "com.example.pumpalarm.SAY"
private const val OneShotAction = "com.example.pumpalarm.ONE_SHOT_SPEECH"

/** [inner] with typed results merged into its own; after [oneShot], the typed speech is the recogniser instead. */
private class TypedSpeech(private val inner: SpeechEngine) : SpeechEngine {
    private val typed = MutableSharedFlow<SpeechResult>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val _state = MutableStateFlow(inner.state.value)
    private var fake = false

    override val state: StateFlow<SpeechState> = _state.asStateFlow()
    override val error: SpeechError? get() = if (fake) null else inner.error
    override val results: Flow<SpeechResult> = merge(inner.results, typed)

    /** Follows the inner engine's state until [oneShot]. */
    suspend fun mirror() {
        inner.state.collect { if (!fake) _state.value = it }
    }

    fun oneShot() {
        if (fake) return
        if (inner.state.value == SpeechState.LISTENING) inner.stop()
        fake = true
        _state.value = SpeechState.IDLE
    }

    override fun start() {
        if (!fake) {
            inner.start()
            _state.value = inner.state.value   // at once: a caller reads the state right after start()
            return
        }
        if (_state.value == SpeechState.LISTENING) return
        Log.i(PumpDevice.LogTag, "debug speech: start")
        _state.value = SpeechState.LISTENING
    }

    override fun stop() {
        if (!fake) {
            inner.stop()
            _state.value = inner.state.value
            return
        }
        Log.i(PumpDevice.LogTag, "debug speech: stop")
        _state.value = SpeechState.IDLE
    }

    override fun close() = inner.close()

    fun say(text: String) {
        if (fake) {
            if (_state.value != SpeechState.LISTENING) {
                Log.i(PumpDevice.LogTag, "debug speech: not listening, \"$text\" not heard")
                return
            }
            _state.value = SpeechState.IDLE   // one utterance per start, as the platform recogniser
        }
        typed.tryEmit(SpeechResult(listOf(SpeechAlternative(text, 1f)), true))
    }
}
