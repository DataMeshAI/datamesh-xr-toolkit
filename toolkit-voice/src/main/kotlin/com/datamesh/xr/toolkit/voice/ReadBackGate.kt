// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter

/**
 * [engine] with the results that arrive while the app is speaking dropped: a microphone near the speaker hears the
 * app's own read-back, which would otherwise come back as a command or as dictated text. Everything else is
 * [engine]'s. Give it to [VoiceCommands] and to [ContinuousListening] with the same [speaking]: the listening then
 * also stops while the app speaks and starts again only a little after, so nothing is heard in the read-back's tail.
 *
 * ```kotlin
 * val tts = SystemTextToSpeech(context)
 * val speech = ReadBackGate(SystemSpeechEngine(context), tts.speaking)
 * val listening = ContinuousListening(speech, speaking = tts.speaking)
 * ```
 *
 * @param engine the engine to take results from. Closing the gate closes it.
 * @param speaking whether the app is speaking.
 */
public class ReadBackGate(
    private val engine: SpeechEngine,
    private val speaking: StateFlow<Boolean>,
) : SpeechEngine by engine {
    /** [engine]'s results, less those that arrive while the app speaks. */
    override val results: Flow<SpeechResult> = engine.results.filter { !speaking.value }
}
