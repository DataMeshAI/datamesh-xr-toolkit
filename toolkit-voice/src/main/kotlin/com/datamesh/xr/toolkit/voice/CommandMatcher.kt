// Copyright 2026 DataMesh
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
 * 3. **Leading words** (only with [prefixMatching], in scripts written with spaces): the text starts with a phrase's
 *    leading words, whole words compared one by one, a plural taken for its singular ("records" for "record"), words
 *    after them ignored. "fill", "fill in ..." and "fill in records" all name "Fill in record". At least the first word
 *    and at least [MIN_PREFIX_CHARS] letters must match; the command whose phrase matches the most leading words wins,
 *    and when two commands match as many, none does (the text is ambiguous).
 * 4. **Keywords** (only for commands with [keywords]): the text contains a command's keyword as a whole word (a plural
 *    taken for its singular), and no other enabled command has a keyword in the text: "billion record" names "Fill in
 *    record" when it has the keyword "record". Two commands' keywords in the text name neither. For words the
 *    recogniser hears reliably when it mishears the rest of the label; no fuzzy or phonetic matching.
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
    /**
     * Whether rule 3, leading words, applies. Off by default; [forGlasses] turns it on. Recognisers on glasses often
     * return a little more or a little less than the label ("fill in records", "fill"), and the wearer cannot see a
     * list of phrases. A command that needs a confirmation still needs it: the matcher only says which command was
     * named.
     */
    public var prefixMatching: Boolean = false

    /**
     * The keywords of each command, declared by the app: single whole words (rule 4), for example `"record"` for "Fill
     * in record". Empty by default. Set it with a function of the command, or with [keywordsByLabel].
     */
    public var keywords: (XrCommand) -> Collection<String> = { emptyList() }

    /** Sets [keywords] from a map of command label to its keywords. */
    public fun keywordsByLabel(byLabel: Map<String, Collection<String>>) {
        keywords = { byLabel[it.label].orEmpty() }
    }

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
        if (best != null) return best
        if (prefixMatching) leadingWords(t, candidates)?.let { return it }
        return keyword(t, candidates.map { it.first })
    }

    /** Rule 4: the only enabled command with a keyword in [t], as a whole word; null when none or more than one. */
    private fun keyword(t: String, commands: List<XrCommand>): XrCommand? {
        if (t.any(::isUnspaced)) return null
        val words = t.split(' ')
        var found: XrCommand? = null
        for (c in commands) {
            val ks = keywords(c).map(::normalize).filter { it.isNotEmpty() && !it.contains(' ') }
            if (ks.none { k -> words.any { w -> sameWord(w, k) } }) continue
            if (found != null) return null
            found = c
        }
        return found
    }

    /** Rule 3: the command whose phrase's leading words [t] starts with, most words first; null when none or tied. */
    private fun leadingWords(t: String, candidates: List<Pair<XrCommand, List<String>>>): XrCommand? {
        if (t.any(::isUnspaced)) return null
        val words = t.split(' ')
        var best: XrCommand? = null
        var bestWords = 0
        var tied = false
        for ((c, ps) in candidates) {
            var most = 0
            for (p in ps) {
                if (p.any(::isUnspaced)) continue
                val pw = p.split(' ')
                var n = 0
                var chars = 0
                while (n < words.size && n < pw.size && sameWord(words[n], pw[n])) { chars += pw[n].length; n++ }
                if (n >= 1 && chars >= MIN_PREFIX_CHARS && n > most) most = n
            }
            if (most == 0) continue
            when {
                most > bestWords -> { best = c; bestWords = most; tied = false }
                most == bestWords && c !== best -> tied = true
            }
        }
        return if (tied) null else best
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

    /** Constants and factories. */
    public companion object {
        /** The fewest letters the leading words must match (rule 3). */
        public const val MIN_PREFIX_CHARS: Int = 3

        /** A matcher for glasses: [prefixMatching] on. */
        @JvmStatic
        @JvmOverloads
        public fun forGlasses(locale: Locale = Locale.ROOT, aliases: (XrCommand) -> Collection<String> = { emptyList() }): CommandMatcher =
            CommandMatcher(locale, aliases).also { it.prefixMatching = true }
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

/** Whether two normalised words are the same, a plural taken for its singular ("records", "record"; "boxes", "box"). */
internal fun sameWord(a: String, b: String): Boolean {
    if (a == b) return true
    fun singular(w: String) = when {
        w.length > 4 && w.endsWith("es") && (w.endsWith("ses") || w.endsWith("xes") || w.endsWith("ches") || w.endsWith("shes")) -> w.dropLast(2)
        w.length > 3 && w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
        else -> w
    }
    return singular(a) == singular(b)
}
