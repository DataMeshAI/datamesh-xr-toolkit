// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The platform [SpeechRecognizer] as a [SpeechEngine]: one utterance per [start]. Create, start, stop and close it on
 * the main thread (a `SpeechRecognizer` requirement). Your app holds `RECORD_AUDIO` and, on API 30 and later, declares
 * a `<queries>` entry for `android.speech.RecognitionService` in its manifest, or the service is not visible and the
 * engine reports [SpeechState.UNAVAILABLE].
 *
 * @param context any context; the application context is kept.
 * @param language the language to recognise (for example `Locale.JAPAN`), or null for the device's default.
 * @param partialResults whether to emit partial results while the user speaks.
 * @param maxResults how many alternatives to ask for.
 */
public class SystemSpeechEngine(
    context: Context,
    private val language: Locale? = null,
    private val partialResults: Boolean = true,
    private val maxResults: Int = 5,
) : SpeechEngine {
    private val app = context.applicationContext
    private val available = SpeechRecognizer.isRecognitionAvailable(app)
    private val _state = MutableStateFlow(if (available) SpeechState.IDLE else SpeechState.UNAVAILABLE)
    private val _results = MutableSharedFlow<SpeechResult>(extraBufferCapacity = 16)
    private var recognizer: SpeechRecognizer? = null
    private var closed = false

    override val state: StateFlow<SpeechState> = _state.asStateFlow()
    override var error: SpeechError? = null
        private set
    override val results: Flow<SpeechResult> = _results.asSharedFlow()

    override fun start() {
        if (!available || closed || _state.value == SpeechState.LISTENING) return
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(app).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, partialResults)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, maxResults)
        language?.let { intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, it.toLanguageTag()) }
        error = null
        _state.value = SpeechState.LISTENING
        r.startListening(intent)
    }

    override fun stop() {
        recognizer?.stopListening()
    }

    override fun close() {
        closed = true
        recognizer?.destroy()
        recognizer = null
        if (_state.value != SpeechState.UNAVAILABLE) _state.value = SpeechState.IDLE
    }

    private val listener = object : RecognitionListener {
        override fun onResults(results: Bundle?) {
            _state.value = SpeechState.IDLE
            results?.toResult(isFinal = true)?.let { _results.tryEmit(it) }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            partialResults?.toResult(isFinal = false)?.let { _results.tryEmit(it) }
        }

        override fun onError(code: Int) {
            val e = errorFor(code)
            error = e
            _state.value = if (e == null) SpeechState.IDLE else SpeechState.ERROR
        }

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun Bundle.toResult(isFinal: Boolean): SpeechResult? = speechResult(
        getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION),
        getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES),
        isFinal,
    )
}

/** A result from the recognizer's texts and scores (a score below 0 means "not reported"); null when nothing was heard. */
internal fun speechResult(texts: List<String>?, scores: FloatArray?, isFinal: Boolean): SpeechResult? {
    val alternatives = texts.orEmpty().mapIndexedNotNull { i, t ->
        if (t.isBlank()) null else SpeechAlternative(t, scores?.getOrNull(i)?.takeIf { it >= 0f })
    }
    return if (alternatives.isEmpty()) null else SpeechResult(alternatives, isFinal)
}

/** The failure behind a [SpeechRecognizer] error code, or null when nothing was heard (not an error). */
internal fun errorFor(error: Int): SpeechError? = when (error) {
    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechError.NO_PERMISSION
    SpeechRecognizer.ERROR_AUDIO -> SpeechError.AUDIO
    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> SpeechError.NETWORK
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> SpeechError.BUSY
    else -> SpeechError.OTHER
}
