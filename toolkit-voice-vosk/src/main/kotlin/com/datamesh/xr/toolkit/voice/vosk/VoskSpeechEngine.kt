// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice.vosk

import com.datamesh.xr.toolkit.voice.SpeechAlternative
import com.datamesh.xr.toolkit.voice.SpeechEngine
import com.datamesh.xr.toolkit.voice.SpeechError
import com.datamesh.xr.toolkit.voice.SpeechResult
import com.datamesh.xr.toolkit.voice.SpeechState
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService

/**
 * [Vosk](https://alphacephei.com/vosk/) offline recognition as a [SpeechEngine]. Unlike the platform recognizer it
 * keeps listening after [start], emitting a final result at the end of each utterance, until [stop].
 *
 * Your app downloads and unpacks a Vosk model and loads it (`Model(path)`, off the main thread); the toolkit bundles
 * none. Recording permission is your app's job. Call [start], [stop] and [close] on the main thread; results arrive on
 * it. Closing the engine does not close [model].
 *
 * @param model a loaded Vosk model.
 * @param grammar if not null, the phrases to recognise (for example `CommandMatcher.phrases(commands)`): grammar-limited
 *   recognition is faster and far more accurate for commands. Words must be in the model's vocabulary. Read at each
 *   [start].
 * @param sampleRate the microphone sample rate, Hz.
 */
public class VoskSpeechEngine(
    private val model: Model,
    grammar: List<String>? = null,
    private val sampleRate: Float = 16_000f,
) : SpeechEngine {
    private val _state = MutableStateFlow(SpeechState.IDLE)
    private val _results = MutableSharedFlow<SpeechResult>(extraBufferCapacity = 16)
    private var recognizer: Recognizer? = null
    private var service: SpeechService? = null
    private var closed = false

    /** The phrases to recognise, or null for free speech. Read at each [start]; set it when the commands change. */
    public var grammar: List<String>? = grammar

    override val state: StateFlow<SpeechState> = _state.asStateFlow()
    override var error: SpeechError? = null
        private set
    override val results: Flow<SpeechResult> = _results.asSharedFlow()

    override fun start() {
        if (closed || service != null) return
        try {
            val g = grammar
            val r = if (g == null) Recognizer(model, sampleRate) else Recognizer(model, sampleRate, voskGrammar(g))
            recognizer = r
            service = SpeechService(r, sampleRate).also { it.startListening(listener) }
            error = null
            _state.value = SpeechState.LISTENING
        } catch (e: IOException) {
            release()
            error = SpeechError.AUDIO
            _state.value = SpeechState.ERROR
        }
    }

    override fun stop() {
        // Vosk delivers the pending utterance as onFinalResult, which releases the service.
        if (service?.stop() != true) release()
    }

    override fun close() {
        closed = true
        service?.cancel()
        release()
    }

    private fun release() {
        service?.shutdown()
        service = null
        recognizer?.close()
        recognizer = null
        if (_state.value == SpeechState.LISTENING) _state.value = SpeechState.IDLE
    }

    private val listener = object : RecognitionListener {
        override fun onPartialResult(hypothesis: String?) {
            parseVosk(hypothesis, isFinal = false)?.let { _results.tryEmit(it) }
        }

        override fun onResult(hypothesis: String?) {
            parseVosk(hypothesis, isFinal = true)?.let { _results.tryEmit(it) }
        }

        override fun onFinalResult(hypothesis: String?) {
            parseVosk(hypothesis, isFinal = true)?.let { _results.tryEmit(it) }
            release()
        }

        override fun onError(exception: Exception?) {
            release()
            error = SpeechError.OTHER
            _state.value = SpeechState.ERROR
        }

        override fun onTimeout() {
            release()
        }
    }
}

/**
 * A Vosk grammar (a JSON array) for [phrases], lower-cased, plus `[unk]` so speech outside the grammar is reported as
 * unknown instead of forced onto the nearest phrase.
 */
public fun voskGrammar(phrases: List<String>): String {
    val array = JSONArray()
    phrases.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().forEach { array.put(it) }
    array.put(UNKNOWN)
    return array.toString()
}

private const val UNKNOWN = "[unk]"

/**
 * A result from Vosk's JSON: `{"partial": "..."}`, `{"text": "..."}` or `{"alternatives": [{"text": ..., "confidence": ...}]}`.
 * Vosk's alternative scores are not probabilities, so confidences are null. Empty text and `[unk]` give null.
 */
internal fun parseVosk(json: String?, isFinal: Boolean): SpeechResult? {
    if (json.isNullOrBlank()) return null
    val o = try { JSONObject(json) } catch (e: org.json.JSONException) { return null }
    val texts = o.optJSONArray("alternatives")?.let { a -> (0 until a.length()).map { a.optJSONObject(it)?.optString("text").orEmpty() } }
        ?: listOf(o.optString(if (isFinal) "text" else "partial"))
    val alternatives = texts.map { it.replace(UNKNOWN, " ").trim().replace(Regex("\\s+"), " ") }
        .filter { it.isNotEmpty() }.distinct().map { SpeechAlternative(it) }
    return if (alternatives.isEmpty()) null else SpeechResult(alternatives, isFinal)
}
