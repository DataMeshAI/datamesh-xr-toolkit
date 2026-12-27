// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

import com.datamesh.xr.toolkit.commands.XrCommand
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Optional glue between a [SpeechEngine] and a screen's commands: each final result is matched with [matcher], the
 * matching command runs, and its label is [heard] for [heardMs] so presenters can highlight it ([mark]).
 *
 * ```kotlin
 * val voice = remember { VoiceCommands(engine) }
 * val heard by voice.heard.collectAsState()
 * LaunchedEffect(voice) { voice.run(commands = { latestCommands }) }
 * CommandDock(voice.mark(commands), cardWidth)
 * ```
 *
 * To speak a confirmation when a command runs, use the constructor that takes a [SpokenFeedback].
 *
 * @param engine where the speech comes from. Starting and stopping it stays with the caller.
 * @param matcher how text is matched to a command.
 * @param heardMs how long a matched command stays highlighted, ms.
 */
public class VoiceCommands(
    private val engine: SpeechEngine,
    private val matcher: CommandMatcher = CommandMatcher(),
    private val heardMs: Long = 1_500,
) {
    private var spoken: SpokenFeedback = NoSpokenFeedback
    private var confirmation: (XrCommand) -> String? = { null }

    /**
     * Like the primary constructor, and when a command runs, [spoken] says [confirmation] for it (your text, for example
     * "Saved"; null says nothing).
     *
     * @param engine where the speech comes from.
     * @param matcher how text is matched to a command.
     * @param heardMs how long a matched command stays highlighted, ms.
     * @param spoken what speaks the confirmations, for example [SystemTextToSpeech]. Closing it stays with the caller.
     * @param confirmation the text to speak for a command that ran, or null for none.
     */
    public constructor(
        engine: SpeechEngine,
        matcher: CommandMatcher = CommandMatcher(),
        heardMs: Long = 1_500,
        spoken: SpokenFeedback,
        confirmation: (XrCommand) -> String?,
    ) : this(engine, matcher, heardMs) {
        this.spoken = spoken
        this.confirmation = confirmation
    }

    private val _heard = MutableStateFlow<String?>(null)

    /** The label of the command matched last, until [heardMs] has passed; null otherwise. */
    public val heard: StateFlow<String?> = _heard.asStateFlow()

    /**
     * Runs final results from the engine against [commands] (read at each result, so it can change) until cancelled.
     * [onUnmatched] receives results that name no enabled command. Also clears [heard] after [heardMs].
     */
    public suspend fun run(commands: () -> List<XrCommand>, onUnmatched: (SpeechResult) -> Unit = {}): Unit = coroutineScope {
        launch { _heard.collectLatest { if (it != null) { delay(heardMs); _heard.value = null } } }
        engine.results.collect { r ->
            if (r.isFinal && handle(r, commands()) == null) onUnmatched(r)
        }
    }

    /**
     * Matches [result] (for example typed text wrapped in a [SpeechResult]) against [commands]; runs and marks the
     * match, and speaks its confirmation if one is set. Returns the command that ran, or null. While [run] is active,
     * the mark clears after [heardMs].
     */
    public fun handle(result: SpeechResult, commands: List<XrCommand>): XrCommand? {
        val c = matcher.match(result, commands) ?: return null
        _heard.value = c.label
        c.onClick()
        confirmation(c)?.let { spoken.speak(it) }
        return c
    }

    /** [commands] with [XrCommand.heard] set on the one matched last (and cleared on the others). */
    public fun mark(commands: List<XrCommand>): List<XrCommand> {
        val label = _heard.value
        return commands.map { if (it.heard == (it.label == label)) it else it.copy(heard = it.label == label) }
    }
}
