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
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.datamesh.xr.toolkit.voice.SpeechAlternative
import com.datamesh.xr.toolkit.voice.SpeechEngine
import com.datamesh.xr.toolkit.voice.SpeechResult
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.merge

/**
 * Debug builds only (this source set is not in a release build): [engine] plus speech typed in with adb, for the
 * emulator, whose microphone hears nothing useful. The text goes through the same path as heard speech (a final
 * result of the engine, matched by `VoiceCommands`, then the industrial kit's fields):
 *
 * ```bash
 * adb shell am broadcast -a com.example.pumpalarm.SAY --es text "bearing noise"
 * ```
 */
@Composable
fun rememberDebugSpeech(engine: SpeechEngine): SpeechEngine {
    val context = LocalContext.current
    val typed = remember(engine) { TypedSpeech(engine) }
    DisposableEffect(typed) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val text = intent.getStringExtra("text")?.takeIf { it.isNotBlank() } ?: return
                Log.i(PumpDevice.LogTag, "typed speech: $text")
                typed.say(text)
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(SayAction), ContextCompat.RECEIVER_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return typed
}

private const val SayAction = "com.example.pumpalarm.SAY"

/** [inner] with typed results merged into its own. */
private class TypedSpeech(private val inner: SpeechEngine) : SpeechEngine by inner {
    private val typed = MutableSharedFlow<SpeechResult>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    override val results: Flow<SpeechResult> = merge(inner.results, typed)

    fun say(text: String) {
        typed.tryEmit(SpeechResult(listOf(SpeechAlternative(text, 1f)), true))
    }
}
