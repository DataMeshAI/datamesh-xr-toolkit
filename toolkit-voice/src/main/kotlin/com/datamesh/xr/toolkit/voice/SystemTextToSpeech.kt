// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * The platform [TextToSpeech] as [SpokenFeedback]. The engine starts asynchronously: text spoken before it is ready is
 * kept (only the latest) and spoken once it is. If the engine cannot start, or [language] is not available, it says
 * nothing. On API 30 and later your app declares a `<queries>` entry for `android.intent.action.TTS_SERVICE` in its
 * manifest, or the engine is not visible (package visibility).
 *
 * @param context any context; the application context is kept.
 * @param language the language to speak (for example `Locale.JAPAN`), or null for the engine's default.
 */
public class SystemTextToSpeech(context: Context, private val language: Locale? = null) : SpokenFeedback {
    private val gate = SpeechGate()
    private val main = Handler(Looper.getMainLooper())
    private var nextId = 0
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        // The listener may come on another thread; keep the gate on the main thread.
        main.post { onInit(status == TextToSpeech.SUCCESS) }
    }

    private fun onInit(success: Boolean) {
        val ok = success && (language == null || tts.setLanguage(language) >= TextToSpeech.LANG_AVAILABLE)
        gate.onReady(ok)?.let(::say)
    }

    private fun say(text: String) {
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "xr-toolkit-${nextId++}")
    }

    override fun speak(text: String) {
        if (text.isBlank()) return
        gate.speak(text)?.let(::say)
    }

    override fun stop() {
        gate.stop()
        tts.stop()
    }

    override fun close() {
        gate.close()
        tts.stop()
        tts.shutdown()
    }
}
