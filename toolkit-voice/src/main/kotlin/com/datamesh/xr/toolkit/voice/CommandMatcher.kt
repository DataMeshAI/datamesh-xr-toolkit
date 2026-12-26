// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

import com.datamesh.xr.toolkit.commands.XrCommand
import java.text.Normalizer
import java.util.Locale

/**
 * Matches recognised text to a command. A command's phrases are its label plus any [aliases]. Only enabled commands
 * match. The rules, in order:
 *
 * 1. **Exact**: the normalised text equals a phrase.
 * 2. **Contains**: the text contains a phrase ("go to the next page" contains "next page"). The longest phrase wins,
 *    then the earlier command. In scripts written with spaces, a phrase must sit on word boundaries ("next" is not
 *    found in "nextdoor"); in scripts written without spaces (Chinese, Japanese, Thai and similar) any substring
 *    counts.
 *
 * Normalisation ([normalize]) applies Unicode NFKC (full-width letters become ASCII), lower-cases with [locale],
 * turns punctuation and symbols into spaces and collapses whitespace.
 *
 * @param locale the locale for lower-casing (for example Turkish dotted and dotless i). [Locale.ROOT] by default.
 * @param aliases extra phrases for a command, for example `{ if (it.label == "Next") listOf("forward") else emptyList() }`.
 */
public class CommandMatcher(
    private val locale: Locale = Locale.ROOT,
    private val aliases: (XrCommand) -> Collection<String> = { emptyList() },
) {
    /** A matcher whose extra phrases are looked up by command label in [aliases]. */
    public constructor(aliases: Map<String, Collection<String>>, locale: Locale = Locale.ROOT) :
        this(locale, { aliases[it.label].orEmpty() })

    /** The enabled command that [text] names, or null. */
    public fun match(text: String, commands: List<XrCommand>): XrCommand? {
        val t = normalize(text)
        if (t.isEmpty()) return null
        val candidates = commands.filter { it.enabled }.map { it to phrasesOf(it) }
        candidates.firstOrNull { (_, ps) -> t in ps }?.let { return it.first }
        var best: XrCommand? = null
        var bestLength = 0
        for ((c, ps) in candidates) for (p in ps) {
            if (p.length > bestLength && containsPhrase(t, p)) { best = c; bestLength = p.length }
        }
        return best
    }

    /** The first alternative of [result] that names a command, tried most likely first, or null. */
    public fun match(result: SpeechResult, commands: List<XrCommand>): XrCommand? =
        result.alternatives.firstNotNullOfOrNull { match(it.text, commands) }

    /**
     * Every normalised phrase of the enabled [commands] (labels and aliases), without duplicates: for example a
     * grammar for an engine that recognises a fixed phrase list.
     */
    public fun phrases(commands: List<XrCommand>): List<String> =
        commands.filter { it.enabled }.flatMap { phrasesOf(it) }.distinct()

    /** [text] as the matcher compares it: NFKC, lower case, punctuation as spaces, single spaces, trimmed. */
    public fun normalize(text: String): String {
        val folded = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(locale)
        val sb = StringBuilder(folded.length)
        var space = false
        for (ch in folded) {
            val keep = Character.isLetterOrDigit(ch) || Character.getType(ch).let {
                it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt()
            }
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

    private fun phrasesOf(c: XrCommand): List<String> =
        (listOf(c.label) + aliases(c)).map(::normalize).filter { it.isNotEmpty() }.distinct()
}

/** Whether [phrase] occurs in [text] on word boundaries; a side next to an unspaced-script letter is a boundary. */
internal fun containsPhrase(text: String, phrase: String): Boolean {
    var from = 0
    while (true) {
        val i = text.indexOf(phrase, from)
        if (i < 0) return false
        val end = i + phrase.length
        val startOk = i == 0 || text[i - 1] == ' ' || isUnspaced(text[i - 1]) || isUnspaced(phrase.first())
        val endOk = end == text.length || text[end] == ' ' || isUnspaced(text[end]) || isUnspaced(phrase.last())
        if (startOk && endOk) return true
        from = i + 1
    }
}

/** Letters of scripts written without spaces between words (and the Japanese long-vowel mark, U+30FC). */
internal fun isUnspaced(ch: Char): Boolean = ch == '\u30FC' || when (Character.UnicodeScript.of(ch.code)) {
    Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
    Character.UnicodeScript.THAI, Character.UnicodeScript.LAO, Character.UnicodeScript.KHMER,
    Character.UnicodeScript.MYANMAR, Character.UnicodeScript.TIBETAN,
    -> true
    else -> false
}
