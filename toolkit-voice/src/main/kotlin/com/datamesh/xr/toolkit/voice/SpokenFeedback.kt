// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

/**
 * Speaks short confirmations ("Saved", "Next step") to the user. [SystemTextToSpeech] is the platform engine;
 * [NoSpokenFeedback] says nothing. The text comes from your app, in its language.
 */
public interface SpokenFeedback {
    /** Speaks [text], replacing anything still being spoken. */
    public fun speak(text: String)

    /** Stops speaking. */
    public fun stop()

    /** Releases the engine; it speaks nothing afterwards. */
    public fun close()
}

/** A [SpokenFeedback] that says nothing. */
public object NoSpokenFeedback : SpokenFeedback {
    override fun speak(text: String) {}
    override fun stop() {}
    override fun close() {}
}

/**
 * Holds what to say until the engine is ready: only the latest text (an old confirmation is not worth hearing late).
 * Pure, so the hand-off is tested without an engine.
 */
internal class SpeechGate {
    private var ready = false
    private var closed = false
    private var pending: String? = null

    /** Returns [text] if it can be spoken now; otherwise keeps it for [onReady]. */
    fun speak(text: String): String? = when {
        closed -> null
        ready -> text
        else -> { pending = text; null }
    }

    /** The engine is ready (or failed: [ok] false drops the pending text). Returns the text to speak now, if any. */
    fun onReady(ok: Boolean): String? {
        if (closed) return null
        ready = ok
        return pending.also { pending = null }?.takeIf { ok }
    }

    /** Drops anything pending. */
    fun stop() { pending = null }

    fun close() { closed = true; pending = null }
}
