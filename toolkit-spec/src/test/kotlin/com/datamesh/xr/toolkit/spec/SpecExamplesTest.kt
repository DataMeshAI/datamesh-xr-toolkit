// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The examples in docs/spec/ui.md parse, and its example issues are what the parser writes. */
class SpecExamplesTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "docs/spec/ui.md").isFile }
    private val spec = File(root, "docs/spec/ui.md").readText()

    private fun blocks(language: String): List<String> =
        Regex("```$language\\n(.*?)\\n```", RegexOption.DOT_MATCHES_ALL).findAll(spec).map { it.groupValues[1] }.toList()

    @Test fun everyJsonExampleParses() {
        val docs = blocks("json").filter { "\"datamesh-xr-ui/1.0\"" in it }
        assertTrue(docs.size >= 3)
        for (d in docs) {
            val r = XrUiDoc.parse(d)
            assertTrue("$r\n$d", r.ok && r.issues.isEmpty())
        }
    }

    @Test fun thePumpExamplesAreTheFixtures() {
        val docs = blocks("json").filter { "\"datamesh-xr-ui/1.0\"" in it }.map { XrUiDoc.parse(it).orThrow() }
        for (name in listOf("pump-overview", "pump-sensor", "pump-record", "pump-details", "pump-note")) {
            val fixture = XrUiDoc.parse(File(root, "conformance/ui/$name.json").readBytes()).orThrow()
            assertTrue(name, fixture in docs)
        }
    }

    @Test fun theExampleIssuesAreReal() {
        val shown = blocks("text").first { it.startsWith("error ") }.lines()
        val actual = XrUiDoc.parse(File(root, "conformance/ui/node-placement.json").readBytes()).issues.map { it.toString() }
        assertEquals(actual, shown)
    }

    @Test fun theIconListIsTheSpecs() {
        for (name in XrUiIcons.names) assertTrue(name, "`$name`" in spec)
    }

    @Test fun everyIssueCodeIsDocumented() {
        for (code in XrUiParserTest.CODES) assertTrue(code, "| `$code` |" in spec)
    }
}
