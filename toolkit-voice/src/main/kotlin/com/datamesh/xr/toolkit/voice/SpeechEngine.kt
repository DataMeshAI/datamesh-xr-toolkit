// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/*
 * The pluggable voice layer: a speech engine turns audio into text and reports what it is doing. The toolkit ships
 * SystemSpeechEngine (the platform SpeechRecognizer); an offline engine or your own plugs in by implementing
 * SpeechEngine. Matching text to commands (CommandMatcher) and running them (VoiceCommands) do not care which engine
 * produced the text.
 */

/**
 * A speech recognizer. [start] listens for one utterance (or keeps listening, depending on the engine) and emits
 * [results]; [stop] stops listening and lets a pending final result arrive; [close] releases the engine.
 * Recording permission (`RECORD_AUDIO`) is your app's job: request it before calling [start].
 */
public interface SpeechEngine {
    /** What the engine is doing now. */
    public val state: StateFlow<SpeechState>

    /** Why the last attempt failed while [state] is [SpeechState.ERROR]; null otherwise. */
    public val error: SpeechError?

    /** Recognised speech: partial results while the user speaks (if the engine provides them), then a final one. */
    public val results: Flow<SpeechResult>

    /** Starts listening. Does nothing when the engine is [SpeechState.UNAVAILABLE] or already listening. */
    public fun start()

    /** Stops listening. A final result for what was already heard may still arrive. */
    public fun stop()

    /** Releases the engine. It cannot be started again. */
    public fun close()
}

/** What a [SpeechEngine] is doing. */
public enum class SpeechState {
    /** Ready, not listening. */
    IDLE,

    /** Listening for speech. */
    LISTENING,

    /** The last attempt failed ([SpeechEngine.error] says why). The engine can be started again. */
    ERROR,

    /** The engine cannot run on this device (no recognition service, no model). */
    UNAVAILABLE,
}

/** Why a recognition attempt failed. "Nothing was said" is not an error: the engine goes back to [SpeechState.IDLE]. */
public enum class SpeechError {
    /** Your app does not hold the recording permission. */
    NO_PERMISSION,

    /** The microphone or audio pipeline failed. */
    AUDIO,

    /** A network recognizer could not reach its service. */
    NETWORK,

    /** The recognizer is busy with another request. */
    BUSY,

    /** Any other failure. */
    OTHER,
}

/**
 * One recognition result.
 *
 * @property alternatives what the engine heard, most likely first. Never empty.
 * @property isFinal false for a partial result while the user is still speaking.
 */
public data class SpeechResult(val alternatives: List<SpeechAlternative>, val isFinal: Boolean) {
    init {
        require(alternatives.isNotEmpty()) { "a result needs at least one alternative" }
    }

    /** The most likely text. */
    public val text: String get() = alternatives.first().text
}

/**
 * One possible reading of an utterance.
 *
 * @property text the recognised text.
 * @property confidence 0 to 1, or null when the engine does not report one.
 */
public data class SpeechAlternative(val text: String, val confidence: Float? = null)
