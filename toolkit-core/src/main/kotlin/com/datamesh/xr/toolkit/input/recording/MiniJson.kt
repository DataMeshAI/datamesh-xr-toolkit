// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input.recording

/**
 * A small JSON reader for one line of a hand recording: objects become maps, arrays lists, numbers doubles. It keeps
 * the recording code free of Android's org.json, so it runs in plain JVM unit tests.
 */
internal class MiniJson private constructor(private val s: String) {
    private var i = 0

    private fun fail(what: String): Nothing = throw IllegalArgumentException("$what at column ${i + 1}")

    private fun skipSpace() { while (i < s.length && s[i].isWhitespace()) i++ }

    private fun value(): Any? {
        skipSpace()
        if (i >= s.length) fail("unexpected end")
        return when (val c = s[i]) {
            '{' -> obj()
            '[' -> array()
            '"' -> string()
            't' -> word("true", true)
            'f' -> word("false", false)
            'n' -> word("null", null)
            else -> if (c == '-' || c.isDigit()) number() else fail("unexpected '$c'")
        }
    }

    private fun word(w: String, v: Any?): Any? {
        if (!s.startsWith(w, i)) fail("expected $w")
        i += w.length
        return v
    }

    private fun number(): Double {
        val start = i
        while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
        return s.substring(start, i).toDoubleOrNull() ?: run { i = start; fail("bad number") }
    }

    private fun string(): String {
        i++ // opening quote
        val b = StringBuilder()
        while (true) {
            if (i >= s.length) fail("unterminated string")
            val c = s[i++]
            when (c) {
                '"' -> return b.toString()
                '\\' -> {
                    if (i >= s.length) fail("unterminated string")
                    when (val e = s[i++]) {
                        '"', '\\', '/' -> b.append(e)
                        'n' -> b.append('\n')
                        't' -> b.append('\t')
                        'r' -> b.append('\r')
                        'b' -> b.append('\b')
                        'f' -> b.append('\u000C')
                        'u' -> {
                            if (i + 4 > s.length) fail("bad escape")
                            b.append(s.substring(i, i + 4).toIntOrNull(16)?.toChar() ?: fail("bad escape"))
                            i += 4
                        }
                        else -> fail("bad escape")
                    }
                }
                else -> b.append(c)
            }
        }
    }

    private fun array(): List<Any?> {
        i++
        val out = ArrayList<Any?>()
        skipSpace()
        if (i < s.length && s[i] == ']') { i++; return out }
        while (true) {
            out.add(value())
            skipSpace()
            when (s.getOrNull(i)) {
                ',' -> i++
                ']' -> { i++; return out }
                else -> fail("expected ',' or ']'")
            }
        }
    }

    private fun obj(): Map<String, Any?> {
        i++
        val out = LinkedHashMap<String, Any?>()
        skipSpace()
        if (i < s.length && s[i] == '}') { i++; return out }
        while (true) {
            skipSpace()
            if (s.getOrNull(i) != '"') fail("expected a key")
            val key = string()
            skipSpace()
            if (s.getOrNull(i) != ':') fail("expected ':'")
            i++
            out[key] = value()
            skipSpace()
            when (s.getOrNull(i)) {
                ',' -> i++
                '}' -> { i++; return out }
                else -> fail("expected ',' or '}'")
            }
        }
    }

    companion object {
        /** The JSON value in [text]; throws [IllegalArgumentException] when it does not parse or has trailing text. */
        fun parse(text: String): Any? {
            val p = MiniJson(text)
            val v = p.value()
            p.skipSpace()
            if (p.i != text.length) p.fail("trailing text")
            return v
        }
    }
}
