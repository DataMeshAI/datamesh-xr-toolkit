// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.industrial

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.render.XrUiHost
import com.datamesh.xr.toolkit.render.XrUiKitBinding
import com.datamesh.xr.toolkit.spec.XrUiKitNode
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.DockButton
import com.datamesh.xr.toolkit.voice.CommandMatcher
import com.datamesh.xr.toolkit.voice.SpokenFeedback

/*
 * The two input fields. Each takes dictated speech (the host's unmatched speech), reads it back (shown, and spoken by
 * the kit's SpokenFeedback), and sets the host's field only once the wearer confirms it: with the field's confirm word
 * or button. Neither ever runs an action: the record goes out through the view's own button, which the app registers
 * as HOLD. A value heard and not confirmed is lost when the view changes.
 */

/**
 * `industrial.voiceField`: free text by voice, read back, confirmed with "Done" (word or button), editable.
 *
 * While it is not confirmed and not stopped it **captures** speech ([capturesSpeech]): the host then matches no view
 * command, so a phrase inside the dictation ("runs back to normal") never runs one, and everything said comes here.
 * Its own words are matched exactly, said on their own: "Done" confirms, "Change" clears what was heard, "Stop" stops
 * listening (the view's commands match again), and "Dictate" starts again. Anything else is dictation: said again
 * before it is confirmed, it replaces what was heard.
 */
internal class VoiceFieldBinding(
    override val node: XrUiKitNode,
    private val host: XrUiHost,
    private val words: IndustrialWords,
    private val voice: SpokenFeedback,
) : XrUiKitBinding {
    val field: String = node.properties["field"] as String
    val label: String = node.properties["label"] as String
    val maxChars: Int = (node.properties["maxChars"] as? Double)?.toInt() ?: MAX_TEXT

    /** What was heard and waits for its confirmation, or null. */
    var heard: String? by mutableStateOf(null)
        private set

    /** The confirmed value (the host's field), or null. A view showing a field already confirmed starts with it. */
    var confirmed: String? by mutableStateOf(host.fields[field])
        private set

    /** A refusal to show in place of the value (too long), or null. */
    var message: String? by mutableStateOf(null)
        private set

    /** True after "Stop": the field does not listen until "Dictate" or its button. */
    var stopped: Boolean by mutableStateOf(false)
        private set

    override val capturesSpeech: Boolean get() = confirmed == null && !stopped

    override fun onSpeech(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return false
        val said = Words.normalize(t)
        if (!capturesSpeech) {
            // Not listening: only its own word to start again (it is also a voice command then).
            if (stopped && said == Words.normalize(words.dictate)) { dictate(); return true }
            return false
        }
        when (said) {
            Words.normalize(words.done) -> { confirm(); return true }
            Words.normalize(words.change) -> { change(); return true }
            Words.normalize(words.stop) -> { stop(); return true }
        }
        // The read-back spoken aloud may reach the microphone: it never replaces what was heard.
        val h = heard
        if (h != null && said == Words.normalize(words.readBack(h))) return true
        if (t.codePointCount(0, t.length) > maxChars) {
            heard = null
            message = words.tooLong
            voice.speak(words.tooLong)
            return true
        }
        heard = t
        message = null
        voice.speak(words.readBack(t))
        return true
    }

    /** Confirms what was heard: the host's field is set, and the field stops capturing. */
    fun confirm(): Boolean {
        val h = heard ?: return false
        host.setField(field, h)
        confirmed = h
        heard = null
        voice.speak(words.confirmed(h))
        return true
    }

    /** Clears the value (heard or confirmed, and the host's field) to say it again; the field listens again. */
    fun change() {
        heard = null
        message = null
        stopped = false
        if (confirmed != null) host.clearField(field)
        confirmed = null
    }

    /** Stops listening and drops what was heard and not confirmed: the view's voice commands match again. */
    fun stop() {
        heard = null
        message = null
        stopped = true
    }

    /** Listens again after [stop]. */
    fun dictate() {
        stopped = false
    }

    // While capturing, its words are matched in onSpeech, exactly: no command could be found inside a dictation.
    override val voiceCommands: List<XrCommand>
        get() = when {
            capturesSpeech -> emptyList()
            stopped -> listOf(XrCommand(words.dictate, null, CommandStyle.TONAL) { dictate() })
            else -> listOf(XrCommand(words.change, null, CommandStyle.TONAL) { change() })
        }

    @Composable
    override fun Content(modifier: Modifier) {
        val colors = LocalXrTheme.current.colors
        val c = confirmed
        val h = heard
        val line: AnnotatedString
        val color: Color
        // What is heard or confirmed takes both lines, so the whole text shows (IndustrialSizes sizes it for maxChars).
        val long = c != null || h != null
        when {
            c != null -> { line = AnnotatedString("$CHECK $c"); color = colors.pass }
            h != null -> { line = AnnotatedString(words.readBack(h)); color = colors.textHi }
            message != null -> { line = AnnotatedString(message!!); color = colors.warn }
            stopped -> { line = AnnotatedString(words.stopped); color = colors.faint }
            else -> { line = AnnotatedString(words.sayText); color = colors.faint }
        }
        // One button: Done while a value waits, Change once it is confirmed, Dictate after Stop.
        val button = when {
            c != null -> words.change to true
            stopped -> words.dictate to true
            else -> words.done to (h != null)
        }
        FieldRow(modifier, if (long) null else label, line, color, if (long) FieldText.TWO_CAPTION_LINES else FieldText.BODY,
            first = button, onFirst = { if (c != null) change() else if (stopped) dictate() else confirm() }, second = null, onSecond = {})
    }

    companion object {
        /** The longest text a description may hold, and a voice field's default `maxChars`. */
        const val MAX_TEXT: Int = 200
    }
}

/** Words compared as the voice layer compares them (toolkit-voice's normalisation), for exact matches only. */
internal object Words {
    private val matcher = CommandMatcher()

    fun normalize(s: String): String = matcher.normalize(s)
}

/**
 * `industrial.numberConfirm`: a number the wearer read by hand (a gauge, a counter), said aloud, read back, then
 * confirmed digit by digit; refused when outside its range. Always tagged as a manual reading.
 */
internal class NumberConfirmBinding(
    override val node: XrUiKitNode,
    private val host: XrUiHost,
    private val words: IndustrialWords,
    private val voice: SpokenFeedback,
) : XrUiKitBinding {
    val field: String = node.properties["field"] as String
    val label: String = node.properties["label"] as String
    val unit: String? = node.properties["unit"] as? String
    val min: Double
    val max: Double

    init {
        val r = node.properties["range"] as List<*>
        min = r[0] as Double
        max = r[1] as Double
    }

    /** The number heard and being confirmed (as said, with a `.` for the decimal mark), or null. */
    var reading: String? by mutableStateOf(null)
        private set

    /** How many of [reading]'s digits are confirmed. */
    var digitsConfirmed: Int by mutableIntStateOf(0)
        private set

    /** The confirmed number (the host's field), or null. */
    var confirmed: String? by mutableStateOf(host.fields[field])
        private set

    /** A refusal to show (not a number, out of range), or null. */
    var message: String? by mutableStateOf(null)
        private set

    /** The positions of [reading]'s digits. */
    private fun digits(r: String): List<Int> = r.indices.filter { r[it].isDigit() }

    override fun onSpeech(text: String): Boolean {
        if (confirmed != null) return false
        if (text.isBlank()) return false
        // While digits are confirmed, its words are matched exactly, on their own ("not correct" confirms nothing).
        if (reading != null) when (Words.normalize(text)) {
            Words.normalize(words.correct) -> { correct(); return true }
            Words.normalize(words.change) -> { change(); return true }
            Words.normalize(words.stop) -> { change(); return true }
        }
        val n = ManualNumber.parse(text, unit)
        // While digits are being confirmed, only another number replaces the reading: other speech (the spoken
        // prompts reaching the microphone, a remark) is ignored.
        if (reading != null && n == null) return false
        if (n == null) {
            reading = null
            message = words.notANumber
            voice.speak(words.notANumber)
            return true
        }
        val v = n.toDouble()
        if (v < min || v > max) {
            reading = null
            message = words.outOfRange(n, ManualNumber.format(min), ManualNumber.format(max))
            voice.speak(message!!)
            return true
        }
        reading = n
        digitsConfirmed = 0
        message = null
        val d = digits(n)
        voice.speak(words.readBack(n + (unit?.let { " $it" } ?: "")))
        voice.speak(words.digitPrompt(n[d[0]], 1, d.size))
        return true
    }

    /** Confirms the current digit; after the last one, the host's field is set to the number. */
    fun correct(): Boolean {
        val r = reading ?: return false
        val d = digits(r)
        digitsConfirmed++
        if (digitsConfirmed < d.size) {
            voice.speak(words.digitPrompt(r[d[digitsConfirmed]], digitsConfirmed + 1, d.size))
            return true
        }
        host.setField(field, r)
        confirmed = r
        reading = null
        digitsConfirmed = 0
        voice.speak(words.confirmed(r))
        return true
    }

    /** Clears the number (being confirmed or confirmed, and the host's field) to say it again. */
    fun change() {
        reading = null
        digitsConfirmed = 0
        message = null
        if (confirmed != null) host.clearField(field)
        confirmed = null
    }

    /**
     * While digits are being confirmed the field captures speech: no view command matches, and "Correct", "Change" and
     * "Stop" (which starts again, like "Change") are matched exactly in [onSpeech].
     */
    override val capturesSpeech: Boolean get() = reading != null

    override val voiceCommands: List<XrCommand>
        get() = if (confirmed != null) listOf(XrCommand(words.change, null, CommandStyle.TONAL) { change() }) else emptyList()

    @Composable
    override fun Content(modifier: Modifier) {
        val colors = LocalXrTheme.current.colors
        val c = confirmed
        val r = reading
        val suffix = unit?.let { " $it" } ?: ""
        val line: AnnotatedString
        val color: Color
        when {
            c != null -> { line = AnnotatedString("$CHECK $c$suffix"); color = colors.pass }
            r != null -> {
                val d = digits(r)
                val current = d.getOrNull(digitsConfirmed)
                line = buildAnnotatedString {
                    r.forEachIndexed { i, ch ->
                        when {
                            i == current -> withStyle(SpanStyle(color = colors.accent, textDecoration = TextDecoration.Underline)) { append(ch) }
                            current == null || i < current -> withStyle(SpanStyle(color = colors.pass)) { append(ch) }
                            else -> append(ch)
                        }
                    }
                    append(suffix)
                }
                color = colors.textHi
            }
            message != null -> { line = AnnotatedString(message!!); color = colors.warn }
            else -> { line = AnnotatedString(words.sayNumber); color = colors.faint }
        }
        FieldRow(modifier, "${words.manualReading} · $label", line, color, if (r != null || c != null) FieldText.TITLE else FieldText.BODY,
            first = words.correct to (r != null), onFirst = { correct() },
            second = words.change to (r != null || c != null), onSecond = { change() })
    }
}

/** A number as said: digits, a decimal mark and a sign, or the English words for them. */
internal object ManualNumber {
    private val words = mapOf(
        "zero" to "0", "oh" to "0", "one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5", "six" to "6",
        "seven" to "7", "eight" to "8", "nine" to "9", "point" to ".", "dot" to ".", "minus" to "-", "negative" to "-",
    )
    private val number = Regex("-?\\d{1,9}(\\.\\d{1,6})?")

    /**
     * [text] as a number string (`86.4`), [unit] at its end ignored; null when it is not one number. A comma is
     * refused: `1,450` may be a thousands separator or a decimal mark, and the two are 1000 times apart.
     */
    fun parse(text: String, unit: String?): String? {
        var t = text.trim().lowercase()
        if (unit != null) t = t.removeSuffix(unit.lowercase()).trim()
        val tokens = t.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val joined = if (tokens.isNotEmpty() && tokens.all { it in words }) tokens.joinToString("") { words.getValue(it) } else tokens.joinToString("")
        return if (number.matches(joined)) joined else null
    }

    /** [v] as text: whole numbers without a decimal part. */
    fun format(v: Double): String = if (v == Math.rint(v) && kotlin.math.abs(v) < 1e15) v.toLong().toString() else v.toString()
}

/** How a field's value line is drawn. */
private enum class FieldText { BODY, TITLE, TWO_CAPTION_LINES }

/**
 * A field's row: its caption (none when the value takes two lines) and value, and two buttons, within
 * [IndustrialSizes] for the field. The text is never cut off at the estimated width.
 */
@Composable
private fun FieldRow(
    modifier: Modifier,
    caption: String?,
    line: AnnotatedString,
    lineColor: Color,
    text: FieldText,
    first: Pair<String, Boolean>,
    onFirst: () -> Unit,
    second: Pair<String, Boolean>?,
    onSecond: () -> Unit,
) {
    val colors = LocalXrTheme.current.colors
    val bw = IndustrialSizes.BUTTON_WIDTH.dp
    val bh = IndustrialSizes.BUTTON_HEIGHT.dp
    Row(modifier.fillMaxWidth().heightIn(min = bh), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.Center) {
            if (caption != null) Text(caption, style = XrType.Meta, color = colors.meta, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val style = when (text) {
                FieldText.BODY -> XrType.Body
                FieldText.TITLE -> XrType.Title
                FieldText.TWO_CAPTION_LINES -> XrType.Meta
            }
            Text(line, style = style, color = lineColor, maxLines = if (text == FieldText.TWO_CAPTION_LINES) 2 else 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(IndustrialSizes.BUTTON_GAP.dp))
        DockButton(first.first, null, CommandStyle.TONAL, enabled = first.second, heard = false, width = bw, height = bh, onClick = onFirst)
        if (second != null) {
            Spacer(Modifier.width(IndustrialSizes.BUTTON_GAP.dp))
            DockButton(second.first, null, CommandStyle.TONAL, enabled = second.second, heard = false, width = bw, height = bh, onClick = onSecond)
        }
    }
}

/** The mark of a confirmed value (with its text and colour, so colour is not the only cue). */
private const val CHECK = "✓"
