// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The `ui-parse` conformance cases in conformance/ui (conformance/README.md, "UI description cases"): each
 * `<case>.expected.jsonl` names its input (`<case>.json`, or bytes in `inputHex`) and holds the result line and the
 * sorted issues. The Kotlin parser writes them; the Godot plugin's C# parser reads the same files.
 *
 * From the repository root, `./gradlew :toolkit-spec:test --tests '*UiConformanceTest*' -Pconformance.write=true`
 * rewrites every expected file from the inputs (and from [byteCases]); without the property the test verifies them.
 */
class UiConformanceTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile && File(it, "conformance").isDirectory }
    private val dir = File(root, "conformance/ui")
    private val write = System.getProperty("conformance.write") == "true"

    /** Cases whose input is bytes that are not valid UTF-8 text, so they cannot be a `.json` file. */
    private val byteCases = mapOf(
        // "{" then a lone continuation byte.
        "bytes-invalid-utf8" to "7b80",
        // A UTF-8 byte order mark before a valid description.
        "bytes-bom" to "efbbbf" + hex("""{"schema":"datamesh-xr-ui/1.0","id":"x","root":{"type":"card","children":[{"type":"divider"}]}}"""),
        // An overlong encoding of '/' inside a string.
        "bytes-overlong" to hex("""{"schema":"datamesh-xr-ui""") + "c0af" + hex("""1.0"}"""),
        // A UTF-16 surrogate encoded as three bytes (CESU-8), which UTF-8 forbids.
        "bytes-encoded-surrogate" to hex("""{"schema":"""") + "eda080" + hex(""""}"""),
    )

    private fun hex(s: String) = s.toByteArray(Charsets.UTF_8).joinToString("") { "%02x".format(it) }

    private fun unhex(h: String) = ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun scenario(name: String): String {
        val hex = byteCases[name]
        val input = if (hex != null) "\"inputHex\":\"$hex\"" else "\"input\":\"$name.json\""
        return """{"format":"datamesh-xr-conformance","version":1,"recording":null,"subject":"ui-parse",$input}"""
    }

    /** The result line and the issue lines for [bytes]. */
    private fun run(bytes: ByteArray): List<String> {
        val r = XrUiDoc.parse(bytes)
        val head = if (r.ok) """{"ok":true,"canonical":${r.doc!!.toJson()}}""" else """{"ok":false}"""
        return listOf(head) + r.issues.map {
            """{"severity":"${it.severity.name.lowercase()}","code":"${it.code}","path":${quote(it.path)}}"""
        }
    }

    private fun quote(s: String) = StringBuilder().also { StrictJson.writeString(it, s) }.toString()

    private fun input(scenario: Map<*, *>): ByteArray =
        (scenario["inputHex"] as String?)?.let { unhex(it) } ?: File(dir, scenario["input"] as String).readBytes()

    @Test fun casesRegenerateOrVerify() {
        val names = dir.listFiles { f -> f.name.endsWith(".json") }!!.map { it.name.removeSuffix(".json") } + byteCases.keys
        val problems = mutableListOf<String>()
        for (name in names.sorted()) {
            val s = scenario(name)
            val lines = listOf(s) + run(input(StrictJson.read(s, 8).first as Map<*, *>))
            val file = File(dir, "$name.expected.jsonl")
            if (write) file.writeText(lines.joinToString("\n", postfix = "\n"))
            else if (!file.isFile) problems += "missing ${file.name}: regenerate (see the KDoc)"
            else if (file.readLines() != lines) problems += "${file.name} differs: regenerate and review the diff"
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    /** What any runner does: replay each expected file, comparing the result and the issues by value. */
    @Test fun everyExpectedFileReplays() {
        val files = dir.listFiles { f -> f.name.endsWith(".expected.jsonl") }!!.sortedBy { it.name }
        assertTrue("no ui-parse cases", files.size >= 40)
        for (file in files) {
            val lines = file.readLines().filter { it.isNotBlank() }
            val s = StrictJson.read(lines.first(), 8).first as Map<*, *>
            assertEquals(file.name, "ui-parse", s["subject"])
            assertEquals(file.name, null, s["recording"])
            val actual = run(input(s)).map { StrictJson.read(it, XrUiFormat.MAX_NESTING + 4).first }
            val expected = lines.drop(1).map { StrictJson.read(it, XrUiFormat.MAX_NESTING + 4).first }
            assertEquals(file.name, expected, actual)
        }
    }

    @Test fun everyInputHasAnExpectedFileAndBack() {
        val inputs = dir.listFiles { f -> f.name.endsWith(".json") }!!.map { it.name.removeSuffix(".json") }.toSet() + byteCases.keys
        val expected = dir.listFiles { f -> f.name.endsWith(".expected.jsonl") }!!.map { it.name.removeSuffix(".expected.jsonl") }.toSet()
        assertEquals(inputs, expected)
    }

    /** The valid cases' canonical form is a fixed point: parsing it gives the same description and the same text. */
    @Test fun canonicalFormsAreFixedPoints() {
        for (file in dir.listFiles { f -> f.name.endsWith(".json") }!!) {
            val r = XrUiDoc.parse(file.readBytes())
            val doc = r.doc ?: continue
            val again = XrUiDoc.parse(doc.toJson()).orThrow()
            assertEquals(file.name, doc, again)
            assertEquals(file.name, doc.toJson(), again.toJson())
        }
    }

    @Test fun thePumpViewsParseWithoutIssues() {
        for (name in listOf("pump-overview", "pump-sensor", "pump-record")) {
            val r = XrUiDoc.parse(File(dir, "$name.json").readBytes())
            assertTrue("$name: $r", r.ok && r.issues.isEmpty())
        }
    }
}
