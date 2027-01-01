// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The platform [TextToSpeech] as [SpokenFeedback]. The engine starts asynchronously: text spoken before it is ready is
 * kept (only the latest) and spoken once it is. If the engine cannot start, or [language] is not available, it says
 * nothing. On API 30 and later your app declares a `<queries>` entry for `android.intent.action.TTS_SERVICE` in its
 * manifest, or the engine is not visible (package visibility).
 *
 * [speaking] says while it is speaking, for a microphone that should not hear it ([ContinuousListening] and
 * [ReadBackGate] take it).
 *
 * @param context any context; the application context is kept.
 * @param language the language to speak (for example `Locale.JAPAN`), or null for the engine's default.
 */
public class SystemTextToSpeech(context: Context, private val language: Locale? = null) : SpokenFeedback {
    private val gate = SpeechGate()
    private val main = Handler(Looper.getMainLooper())
    private var nextId = 0
    private val _speaking = MutableStateFlow(false)
    private var lastId: String? = null
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        // The listener may come on another thread; keep the gate on the main thread.
        main.post { onInit(status == TextToSpeech.SUCCESS) }
    }.also { t ->
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) = ended(utteranceId)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = ended(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = ended(utteranceId)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = ended(utteranceId)
        })
    }

    /**
     * Whether it is speaking: true from [speak] until the engine has finished (or dropped) the text, false after
     * [stop]. On the main thread.
     */
    public val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    /** The engine's callbacks come on its own thread; only the latest text's end clears [speaking]. */
    private fun ended(id: String?) {
        main.post { if (id == lastId) _speaking.value = false }
    }

    private fun onInit(success: Boolean) {
        val ok = success && (language == null || tts.setLanguage(language) >= TextToSpeech.LANG_AVAILABLE)
        gate.onReady(ok)?.let(::say)
    }

    private fun say(text: String) {
        val id = "xr-toolkit-${nextId++}"
        lastId = id
        _speaking.value = true
        if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) _speaking.value = false
    }

    override fun speak(text: String) {
        if (text.isBlank()) return
        gate.speak(text)?.let(::say)
    }

    override fun stop() {
        gate.stop()
        tts.stop()
        lastId = null
        _speaking.value = false
    }

    override fun close() {
        gate.close()
        tts.stop()
        tts.shutdown()
        lastId = null
        _speaking.value = false
    }
}
