// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Malformed input never crashes the parser: random byte edits, truncations and splices of the fixtures, random bytes,
 * and oversized and deeply nested input all give a result, and a result is accepted exactly when it has no error.
 * Seeded, so a failure reproduces.
 */
class XrUiFuzzTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "conformance/ui").isDirectory }
    private val inputs = File(root, "conformance/ui").listFiles { f -> f.name.endsWith(".json") }!!.sortedBy { it.name }.map { it.readBytes() }

    private fun check(bytes: ByteArray) {
        val r = try { XrUiDoc.parse(bytes) } catch (t: Throwable) { throw AssertionError("parser threw on ${String(bytes).take(200)}", t) }
        assertEquals(r.ok, r.errors.isEmpty())
        r.doc?.let { doc ->
            // Whatever is accepted round-trips and stays within the limits.
            val again = XrUiDoc.parse(doc.toJson()).orThrow()
            assertEquals(doc.toJson(), again.toJson())
        }
    }

    @Test fun mutatedFixtures() {
        val rnd = Random(0x5eed)
        val tokens = listOf("{", "}", "[", "]", ",", ":", "\"", "\\", "\\u", "null", "1e999", "-", "{\"type\":\"card\"}", "\u0000", "é")
        repeat(20_000) {
            val src = inputs[rnd.nextInt(inputs.size)]
            val b = src.copyOf().toMutableList()
            repeat(1 + rnd.nextInt(4)) {
                if (b.isEmpty()) return@repeat
                when (rnd.nextInt(5)) {
                    0 -> b[rnd.nextInt(b.size)] = rnd.nextInt(256).toByte()
                    1 -> b.removeAt(rnd.nextInt(b.size))
                    2 -> b.addAll(rnd.nextInt(b.size + 1), tokens[rnd.nextInt(tokens.size)].toByteArray().toList())
                    3 -> { val cut = rnd.nextInt(b.size); while (b.size > cut) b.removeAt(b.size - 1) }
                    else -> { val from = rnd.nextInt(b.size); val n = minOf(b.size - from, rnd.nextInt(64)); b.addAll(rnd.nextInt(b.size + 1), b.subList(from, from + n).toList()) }
                }
            }
            check(b.toByteArray())
        }
    }

    @Test fun randomBytes() {
        val rnd = Random(7)
        repeat(5_000) { check(rnd.nextBytes(rnd.nextInt(200))) }
    }

    /** One line of tens of thousands of values at the size limit parses in linear time (columns are found lazily). */
    @Test fun aFullSizeSingleLineIsFast() {
        val head = "{\"schema\":\"datamesh-xr-ui/1.0\",\"kits\":[\"demo/1.0\"],\"id\":\"x\",\"root\":{\"type\":\"card\",\"children\":[{\"type\":\"demo.x\",\"note\":\"é\",\"v\":["
        val tail = "0]}]}}"
        val n = (XrUiFormat.MAX_BYTES - head.toByteArray().size - tail.length) / 2
        val text = head + "0,".repeat(n) + tail
        assertTrue(text.toByteArray().size <= XrUiFormat.MAX_BYTES)
        XrUiDoc.parse(text) // warm up
        val start = System.nanoTime()
        val r = XrUiDoc.parse(text)
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue(r.toString(), r.ok)
        assertTrue("took $ms ms", ms < 1_000)
    }

    @Test fun oversizedAndDeepInput() {
        check(ByteArray(10_000_000) { '['.code.toByte() })
        check(("{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"x\",\"root\":" + "{\"type\":\"row\",\"children\":[".repeat(5_000)).toByteArray())
        check(ByteArray(XrUiFormat.MAX_BYTES) { '['.code.toByte() })
        val wide = "{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"x\",\"root\":{\"type\":\"card\",\"children\":[" +
            List(10_000) { "{\"type\":\"divider\"}" }.joinToString(",") + "]}}"
        val r = XrUiDoc.parse(wide)
        assertTrue(r.errors.single().code == "limit.size")
    }
}
