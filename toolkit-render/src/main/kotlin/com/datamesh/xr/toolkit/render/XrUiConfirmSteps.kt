// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.spec.XrUiButton
import java.text.Normalizer
import java.util.Locale

/*
 * Two-step confirmation without a pointer: a button that needs a confirmation (CONFIRM or HOLD) can also be confirmed
 * by holding the confirm key (the same hold and bar as a pointer), by TalkBack (one custom action arms it, a second one
 * that exists only while armed runs it) and by voice (the button's phrase arms it, the confirm word on its own runs
 * it). Every path has an explicit second step; a single press, phrase or action never runs it. The text is the app's:
 * the library ships no UI strings, so TalkBack and voice confirmation stay off until the app gives its words.
 */

/** How the wearer confirmed an action that needed a confirmation ([XrActionCall.confirmedWith]). */
public enum class XrConfirmInput {
    /** A pointer or a touch held on the button for the hold time. */
    POINTER_HOLD,

    /** The confirm key (Enter, the numeric keypad's Enter, the D-pad centre or Space) held on the focused button. */
    KEY_HOLD,

    /** TalkBack: the button's arming action, then its confirm action ([XrUiAccessibilityConfirm]). */
    ACCESSIBILITY,

    /** Voice: the button's phrase, then a confirm word on its own ([XrUiVoiceConfirm]). */
    VOICE,
}

/**
 * Voice confirmation of the buttons that need one, for [XrUiHost.voiceConfirm]. Saying a button's label (or a `voice`
 * phrase of its action) arms it: the button is drawn heard and [prompt] is shown under it. Saying one of [phrases] on its
 * own within [timeoutMs] runs it. Anything else cancels: another phrase or command, a phrase said with the confirm word
 * ("submit confirm", "do not confirm"), the timeout, a new view. Your words, in your app's language.
 *
 * The confirm word reaches the host as speech that matched no command, so wire it with `onUnmatched`, and keep it out
 * of your labels (a button labelled with it runs that button instead, and cancels):
 *
 * ```kotlin
 * host.voiceConfirm = XrUiVoiceConfirm(listOf("Confirm"), prompt = { "Say \"Confirm\" to $it" })
 * LaunchedEffect(voice) {
 *     voice.run(commands = { host.voiceCommands }, onUnmatched = { host.onUnmatchedSpeech(it.text) })
 * }
 * ```
 *
 * With a grammar-limited engine, add [phrases] to its grammar.
 *
 * @property phrases the confirm words, for example `listOf("Confirm")`. Compared whole, ignoring case, punctuation and
 *   spacing.
 * @property prompt the text shown under the armed button, from its action's registered name ([XrAction.name]), or its label when the action has none, for example
 *   `{ "Say \"Confirm\" to $it" }`: never from the label alone, which the description writes.
 *   It is also announced by TalkBack.
 * @property timeoutMs how long the button stays armed, milliseconds. A starting point (5 s); tune it with your users.
 */
public class XrUiVoiceConfirm(
    public val phrases: List<String>,
    public val prompt: (name: String) -> String,
    public val timeoutMs: Long = 5_000,
) {
    init {
        require(phrases.any { normalizePhrase(it).isNotEmpty() }) { "a voice confirmation needs a confirm word" }
        require(timeoutMs > 0) { "timeoutMs must be positive" }
    }

    internal fun matches(text: String): Boolean {
        val t = normalizePhrase(text)
        return t.isNotEmpty() && phrases.any { normalizePhrase(it) == t }
    }
}

/**
 * TalkBack confirmation of the buttons that need one, for [XrUiHost.accessibilityConfirm]. The button gets a custom
 * action named [arm]; choosing it arms the button, shows and announces [prompt] and replaces the action with [confirm]
 * and [cancel]. Choosing [confirm] within [timeoutMs] runs it. A double tap (a click) never arms or runs it. Your words,
 * in your app's language.
 *
 * ```kotlin
 * host.accessibilityConfirm = XrUiAccessibilityConfirm(
 *     arm = { "$it, needs confirmation" }, confirm = { "Confirm $it" }, cancel = "Cancel",
 *     prompt = { "Choose Confirm $it in the actions to finish" },
 * )
 * ```
 *
 * @property arm the name of the first custom action, from the button's action's registered name ([XrAction.name]), or its label when the action has none.
 * @property confirm the name of the custom action that runs the armed button, from its action's registered name ([XrAction.name]), or its label when the action has none.
 * @property cancel the name of the custom action that disarms it.
 * @property prompt the text shown under the armed button and announced, from its action's registered name ([XrAction.name]), or its label when the action has none.
 * @property timeoutMs how long the button stays armed, milliseconds. A starting point (10 s, to leave time to open the
 *   actions menu again); tune it with your users.
 */
public class XrUiAccessibilityConfirm(
    public val arm: (name: String) -> String,
    public val confirm: (name: String) -> String,
    public val cancel: String,
    public val prompt: (name: String) -> String,
    public val timeoutMs: Long = 10_000,
) {
    init {
        require(timeoutMs > 0) { "timeoutMs must be positive" }
    }
}

/** A button armed by TalkBack or voice, waiting for its second step. */
internal class PendingConfirm(
    val button: XrUiButton,
    val viewId: String,
    val input: XrConfirmInput,
    val prompt: String,
    val armedAtMs: Long,
    val timeoutMs: Long,
    val token: Long,
)

/** [text] as a whole phrase: NFKC, lower case, punctuation and symbols as spaces, single spaces, trimmed. */
internal fun normalizePhrase(text: String): String {
    val folded = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
    val sb = StringBuilder(folded.length)
    var space = false
    for (ch in folded) {
        val type = Character.getType(ch)
        val keep = Character.isLetterOrDigit(ch) || type == Character.NON_SPACING_MARK.toInt() ||
            type == Character.COMBINING_SPACING_MARK.toInt()
        if (keep) {
            if (space && sb.isNotEmpty()) sb.append(' ')
            sb.append(ch)
            space = false
        } else {
            space = true
        }
    }
    return sb.toString()
}
