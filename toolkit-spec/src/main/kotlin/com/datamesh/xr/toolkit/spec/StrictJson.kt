// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction

/** A JSON syntax or encoding error: the first one found stops reading (docs/spec/ui.md, "Errors"). */
internal class JsonError(val code: String, val path: String, override val message: String, val line: Int, val column: Int) :
    Exception(message)

/**
 * A strict RFC 8259 JSON reader for UI descriptions. Objects become [LinkedHashMap]s (key order kept), arrays
 * [ArrayList]s, numbers [Double]s. Unlike a lenient reader it rejects duplicate keys, comments, trailing commas, leading
 * zeros, raw control characters in strings, unpaired surrogates and any whitespace other than space, tab, line feed and
 * carriage return, and it refuses nesting deeper than [maxNesting] before it can exhaust the stack.
 *
 * It records the offset of every value under its document path, so later checks can report the line and column where a
 * value starts ([lineColumn]). Paths are written as in docs/spec/ui.md: `root.children[3].label`; the document itself
 * is the empty path.
 */
internal class StrictJson private constructor(private val s: String, private val maxNesting: Int) {
    private var i = 0
    private var nesting = 0
    val offsets = HashMap<String, Int>()

    private fun fail(code: String, path: String, message: String, at: Int = i): Nothing {
        val (line, column) = lineColumn(s, at)
        throw JsonError(code, path, message, line, column)
    }

    private fun syntax(path: String, message: String, at: Int = i): Nothing = fail("json.syntax", path, message, at)

    private fun skipSpace() {
        while (i < s.length) {
            when (s[i]) {
                ' ', '\t', '\r', '\n' -> i++
                else -> return
            }
        }
    }

    /**
     * The character at [at] for a message: the whole code point (a surrogate pair is one), written `'x' (U+0078)`, or
     * `character U+000A` when it is a control character, whitespace or an unpaired surrogate.
     */
    private fun describe(at: Int): String {
        val cp = s.codePointAt(at)
        val hex = "U+%04X".format(cp)
        val hidden = cp < 0x20 || cp in 0x7F..0x9F || cp in 0xD800..0xDFFF || (cp <= 0xFFFF && cp.toChar().isWhitespace())
        return if (hidden) "character $hex" else "'${String(Character.toChars(cp))}' ($hex)"
    }

    private fun value(path: String): Any? {
        skipSpace()
        if (i >= s.length) syntax(path, "unexpected end of input, expected a value")
        offsets[path] = i
        return when (val c = s[i]) {
            '{' -> nested(path) { obj(path) }
            '[' -> nested(path) { array(path) }
            '"' -> string(path)
            't' -> word(path, "true", true)
            'f' -> word(path, "false", false)
            'n' -> word(path, "null", null)
            else -> if (c == '-' || c in '0'..'9') number(path) else syntax(path, "unexpected ${describe(i)}, expected a value")
        }
    }

    private inline fun <T> nested(path: String, read: () -> T): T {
        if (++nesting > maxNesting) fail("limit.depth", path, "JSON nesting deeper than $maxNesting levels")
        val v = read()
        nesting--
        return v
    }

    private fun word(path: String, w: String, v: Any?): Any? {
        if (!s.startsWith(w, i)) syntax(path, "unexpected ${describe(i)}, expected a value")
        i += w.length
        return v
    }

    private fun digits(path: String) {
        if (i >= s.length || s[i] !in '0'..'9') syntax(path, "malformed number: expected a digit")
        while (i < s.length && s[i] in '0'..'9') i++
    }

    private fun number(path: String): Double {
        val start = i
        if (s[i] == '-') i++
        if (i < s.length && s[i] == '0') {
            i++
            if (i < s.length && s[i] in '0'..'9') syntax(path, "malformed number: leading zero", start)
        } else digits(path)
        if (i < s.length && s[i] == '.') { i++; digits(path) }
        if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
            i++
            if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
            digits(path)
        }
        val v = s.substring(start, i).toDouble()
        if (v.isInfinite()) syntax(path, "number out of range", start)
        return v
    }

    private fun hex4(path: String): Int {
        if (i + 4 > s.length) syntax(path, "malformed \\u escape")
        var v = 0
        for (k in 0 until 4) {
            // ASCII only: Character.digit would also take other scripts' digits and fullwidth letters.
            val d = when (val c = s[i + k]) {
                in '0'..'9' -> c - '0'
                in 'a'..'f' -> c - 'a' + 10
                in 'A'..'F' -> c - 'A' + 10
                else -> syntax(path, "malformed \\u escape")
            }
            v = v * 16 + d
        }
        i += 4
        return v
    }

    private fun string(path: String): String {
        val open = i
        i++
        val b = StringBuilder()
        while (true) {
            if (i >= s.length) syntax(path, "unterminated string", open)
            val c = s[i]
            when {
                c == '"' -> { i++; return b.toString() }
                c == '\\' -> {
                    i++
                    if (i >= s.length) syntax(path, "unterminated string", open)
                    when (val e = s[i++]) {
                        '"', '\\', '/' -> b.append(e)
                        'b' -> b.append('\b')
                        'f' -> b.append('\u000C')
                        'n' -> b.append('\n')
                        'r' -> b.append('\r')
                        't' -> b.append('\t')
                        'u' -> {
                            val at = i - 2
                            val u = hex4(path)
                            when {
                                u in 0xD800..0xDBFF -> {
                                    if (!s.startsWith("\\u", i)) fail("json.encoding", path, "unpaired surrogate \\u%04X".format(u), at)
                                    i += 2
                                    val low = hex4(path)
                                    if (low !in 0xDC00..0xDFFF) fail("json.encoding", path, "unpaired surrogate \\u%04X".format(u), at)
                                    b.append(u.toChar()).append(low.toChar())
                                }
                                u in 0xDC00..0xDFFF -> fail("json.encoding", path, "unpaired surrogate \\u%04X".format(u), at)
                                else -> b.append(u.toChar())
                            }
                        }
                        else -> syntax(path, "malformed escape \\$e", i - 2)
                    }
                }
                c.code < 0x20 -> syntax(path, "raw control character U+%04X in a string (escape it)".format(c.code))
                else -> { b.append(c); i++ }
            }
        }
    }

    private fun array(path: String): List<Any?> {
        i++
        val out = ArrayList<Any?>()
        skipSpace()
        if (i < s.length && s[i] == ']') { i++; return out }
        while (true) {
            out.add(value("$path[${out.size}]"))
            skipSpace()
            if (i >= s.length) syntax(path, "unexpected end of input, expected ',' or ']'")
            when (s[i]) {
                ',' -> {
                    i++
                    skipSpace()
                    if (i < s.length && s[i] == ']') syntax(path, "trailing comma before ']'")
                }
                ']' -> { i++; return out }
                else -> syntax(path, "unexpected ${describe(i)}, expected ',' or ']'")
            }
        }
    }

    private fun obj(path: String): Map<String, Any?> {
        i++
        val out = LinkedHashMap<String, Any?>()
        skipSpace()
        if (i < s.length && s[i] == '}') { i++; return out }
        while (true) {
            skipSpace()
            if (i >= s.length) syntax(path, "unexpected end of input, expected a key")
            if (s[i] != '"') syntax(path, if (s[i] == '}') "trailing comma before '}'" else "unexpected ${describe(i)}, expected a key in quotes")
            val keyAt = i
            val key = string(path)
            val child = if (path.isEmpty()) key else "$path.$key"
            if (key in out) fail("json.duplicate-key", child, "duplicate key \"$key\"", keyAt)
            skipSpace()
            if (i >= s.length || s[i] != ':') syntax(child, "expected ':' after the key")
            i++
            out[key] = value(child)
            skipSpace()
            if (i >= s.length) syntax(path, "unexpected end of input, expected ',' or '}'")
            when (s[i]) {
                ',' -> i++
                '}' -> { i++; return out }
                else -> syntax(path, "unexpected ${describe(i)}, expected ',' or '}'")
            }
        }
    }

    companion object {
        /** Decodes [bytes] as UTF-8, refusing malformed sequences and a byte order mark. */
        fun decode(bytes: ByteArray): String {
            if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
                throw JsonError("json.encoding", "", "byte order mark at the start (write UTF-8 without one)", 1, 1)
            }
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            val input = ByteBuffer.wrap(bytes)
            val out = CharBuffer.allocate(bytes.size)
            val result = decoder.decode(input, out, true)
            if (result.isError) throw JsonError("json.encoding", "", "invalid UTF-8 at byte offset ${input.position()}", 0, 0)
            decoder.flush(out)
            out.flip()
            return out.toString()
        }

        /** Rejects a string holding an unpaired surrogate (it cannot be encoded as UTF-8). */
        fun checkSurrogates(text: String) {
            var k = 0
            while (k < text.length) {
                val c = text[k]
                if (Character.isHighSurrogate(c) && k + 1 < text.length && Character.isLowSurrogate(text[k + 1])) k += 2
                else if (Character.isSurrogate(c)) throw JsonError("json.encoding", "", "unpaired surrogate U+%04X".format(c.code), 0, 0)
                else k++
            }
        }

        /** The line and column (1-based; columns in code points) of the character at [offset] in [text]. */
        fun lineColumn(text: String, offset: Int): Pair<Int, Int> {
            val at = minOf(offset, text.length)
            var line = 1
            var start = 0
            for (k in 0 until at) if (text[k] == '\n') { line++; start = k + 1 }
            return line to text.codePointCount(start, at) + 1
        }

        /** The value in [text], with the offsets of its values by path. Throws [JsonError]. */
        fun read(text: String, maxNesting: Int): Pair<Any?, Map<String, Int>> {
            val p = StrictJson(text, maxNesting)
            val v = p.value("")
            p.skipSpace()
            if (p.i != text.length) p.syntax("", "unexpected ${p.describe(p.i)} after the value")
            return v to p.offsets
        }

        /** Appends [v] (a value as [read] returns it, or a [Number]) as compact JSON, numbers without a needless `.0`. */
        fun write(out: StringBuilder, v: Any?) {
            when (v) {
                null -> out.append("null")
                is Boolean -> out.append(v)
                is String -> writeString(out, v)
                is Number -> writeNumber(out, v.toDouble())
                is Map<*, *> -> {
                    out.append('{')
                    var first = true
                    for ((k, x) in v) {
                        if (!first) out.append(',')
                        first = false
                        writeString(out, k as String)
                        out.append(':')
                        write(out, x)
                    }
                    out.append('}')
                }
                is List<*> -> {
                    out.append('[')
                    v.forEachIndexed { n, x -> if (n > 0) out.append(','); write(out, x) }
                    out.append(']')
                }
                else -> throw IllegalArgumentException("not a JSON value: ${v::class.java.name}")
            }
        }

        fun writeNumber(out: StringBuilder, d: Double) {
            require(!d.isNaN() && !d.isInfinite()) { "JSON has no NaN or infinity" }
            if (d == Math.rint(d) && Math.abs(d) < 9.007199254740992E15) out.append(d.toLong()) else out.append(d.toString())
        }

        fun writeString(out: StringBuilder, s: String) {
            out.append('"')
            for (c in s) {
                when {
                    c == '"' -> out.append("\\\"")
                    c == '\\' -> out.append("\\\\")
                    c == '\n' -> out.append("\\n")
                    c == '\r' -> out.append("\\r")
                    c == '\t' -> out.append("\\t")
                    c.code < 0x20 || c.code == 0x7F -> out.append("\\u%04x".format(c.code))
                    else -> out.append(c)
                }
            }
            out.append('"')
        }
    }
}
