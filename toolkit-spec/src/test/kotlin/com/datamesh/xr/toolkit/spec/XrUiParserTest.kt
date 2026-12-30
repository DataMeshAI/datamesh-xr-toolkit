// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XrUiParserTest {
    private fun doc(card: String, extra: String = "") =
        """{"schema":"datamesh-xr-ui/1.0","id":"t"$extra,"root":{"type":"card","children":[$card]}}"""

    private fun only(json: String): XrUiNode {
        val r = XrUiDoc.parse(json)
        assertTrue(r.toString(), r.ok && r.issues.isEmpty())
        return r.doc!!.root.children.single()
    }

    private fun codes(json: String): List<String> = XrUiDoc.parse(json).issues.map { "${it.code} ${it.path}" }

    // Every core node.

    @Test fun card() {
        val r = XrUiDoc.parse(
            """{"schema":"datamesh-xr-ui/1.0","id":"t","anchors":[{"id":"a1","entity":"entity:e"}],
               "root":{"type":"card","slot":"beside-anchor","anchor":"a1","children":[{"type":"divider"}]}}""",
        ).orThrow()
        val card = r.root as XrUiCard
        assertEquals(XrUiSlot.BESIDE_ANCHOR, card.slot)
        assertEquals("a1", card.anchorId)
        assertEquals("card", card.type)
        assertEquals(1, card.children.size)
        val plain = XrUiDoc.parse(doc("""{"type":"divider"}""")).orThrow().root as XrUiCard
        assertNull(plain.slot)
        assertNull(plain.anchorId)
    }

    @Test fun rowAndColumn() {
        val row = only(doc("""{"type":"row","children":[{"type":"divider"},{"type":"column","children":[{"type":"divider"}]}]}""")) as XrUiRow
        assertEquals(listOf("divider", "column"), row.children.map { it.type })
        assertTrue(row.children[1] is XrUiColumn)
    }

    @Test fun text() {
        val t = only(doc("""{"type":"text","role":"title","text":"At {data:p.t} now"}""")) as XrUiText
        assertEquals(XrUiTextRole.TITLE, t.role)
        assertEquals("At {data:p.t} now", t.text)
        assertEquals(XrUiTextRole.BODY, (only(doc("""{"type":"text","text":"x"}""")) as XrUiText).role)
    }

    @Test fun value() {
        val v = only(doc("""{"type":"value","label":"Flow","bind":"data:line.flow","unit":"m³/h"}""")) as XrUiValue
        assertEquals("Flow", v.label)
        assertEquals("line.flow", v.dataId)
        assertEquals("m³/h", v.unit)
        assertNull((only(doc("""{"type":"value","label":"Mode","bind":"data:m"}""")) as XrUiValue).unit)
    }

    @Test fun status() {
        for (level in XrUiLevel.values()) {
            val s = only(doc("""{"type":"status","level":"${level.json}","text":"x"}""")) as XrUiStatus
            assertEquals(level, s.level)
        }
    }

    @Test fun icon() {
        for (name in XrUiIcons.names) assertEquals(name, (only(doc("""{"type":"icon","name":"$name"}""")) as XrUiIcon).name)
        assertEquals(40, XrUiIcons.names.size)
        assertEquals(40, XrUiIcons.names.toSet().size)
        assertEquals("Info", (only(doc("""{"type":"icon","name":"info","label":"Info"}""")) as XrUiIcon).label)
    }

    @Test fun button() {
        val b = only(doc("""{"type":"button","label":"Stop","action":"line.stop","confirm":"hold","icon":"stop"}""")) as XrUiButton
        assertEquals("Stop", b.label)
        assertEquals("line.stop", b.actionId)
        assertEquals(XrUiConfirm.HOLD, b.confirm)
        assertEquals("stop", b.icon)
        val plain = only(doc("""{"type":"button","label":"Go","action":"go"}""")) as XrUiButton
        assertNull(plain.confirm)
        assertNull(plain.icon)
    }

    @Test fun toggle() {
        val t = only(doc("""{"type":"toggle","label":"Lights","action":"lights.set","bind":"data:lights.on"}""")) as XrUiToggle
        assertEquals("lights.set", t.actionId)
        assertEquals("lights.on", t.dataId)
        assertNull((only(doc("""{"type":"toggle","label":"Fan","action":"fan.set"}""")) as XrUiToggle).dataId)
    }

    @Test fun list() {
        val l = only(
            doc("""{"type":"list","children":[{"type":"text","text":"a"},{"type":"value","label":"b","bind":"data:b"},{"type":"button","label":"c","action":"c"}]}"""),
        ) as XrUiList
        assertEquals(listOf("text", "value", "button"), l.children.map { it.type })
        assertEquals(listOf("node.placement root.children[0].children[0].type"), codes(doc("""{"type":"list","children":[{"type":"row","children":[{"type":"divider"}]}]}""")))
    }

    @Test fun hintAndDivider() {
        assertEquals("Say \"Next\"", (only(doc("""{"type":"hint","text":"Say \"Next\""}""")) as XrUiHint).text)
        assertTrue(only(doc("""{"type":"divider"}""")) is XrUiDivider)
    }

    @Test fun kitNode() {
        val r = XrUiDoc.parse(
            doc("""{"type":"demo.gauge","bind":"data:g","action":"g.open","max":120,"fallback":{"type":"text","text":"Gauge"}}""", ""","kits":["demo/1.0"]"""),
        ).orThrow()
        val k = r.root.children.single() as XrUiKitNode
        assertEquals("demo", k.kit)
        assertEquals(120.0, k.properties["max"])
        assertEquals(setOf("bind", "action", "max"), k.properties.keys)
        assertEquals("Gauge", (k.fallback as XrUiText).text)
        assertEquals(listOf("g"), r.dataIds())
        assertEquals(listOf("g.open"), r.actionIds())
        assertTrue(r.toJson().contains("\"max\":120,"))
    }

    @Test fun anchorsAndVoice() {
        val d = XrUiDoc.parse(
            """{"schema":"datamesh-xr-ui/1.0","id":"t","anchors":[{"id":"a","entity":"entity:p/part:s","highlight":"glow","offscreen":"arrow"}],
               "root":{"type":"card","children":[{"type":"button","label":"Next","action":"go"}]},"voice":[{"phrase":"Onward","action":"go"}]}""",
        ).orThrow()
        val a = d.anchors.single()
        assertEquals("p/part:s", a.entityId)
        assertEquals(XrUiHighlight.GLOW, a.highlight)
        assertEquals(XrUiOffscreen.ARROW, a.offscreen)
        assertEquals("Onward", d.voice.single().phrase)
        assertEquals(listOf("go"), d.actionIds())
        assertEquals(XrUiVersion(1, 0), d.version)
        assertEquals(emptyList<XrUiKit>(), d.kits)
    }

    @Test fun dataIdsCoverPlaceholdersBindingsAndFallbacks() {
        val d = XrUiDoc.parse(
            doc(
                """{"type":"text","text":"{data:a} and {data:b}"},{"type":"value","label":"x","bind":"data:c"},
                   {"type":"status","level":"normal","text":"{data:a}"},{"type":"toggle","label":"t","action":"t","bind":"data:d"},
                   {"type":"demo.x","fallback":{"type":"hint","text":"{data:e}"}}""",
                ""","kits":["demo/1.0"]""",
            ),
        ).orThrow()
        assertEquals(listOf("a", "b", "c", "d", "e"), d.dataIds())
    }

    // Error classes not covered by the fixtures' list below, and positions.

    @Test fun issuesCarryLineAndColumn() {
        val r = XrUiDoc.parse("{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"t\",\n\"root\":{\"type\":\"card\",\n  \"children\":[{\"type\":\"text\",\"text\":\"\"}]}}")
        val i = r.errors.single()
        assertEquals("value.empty", i.code)
        assertEquals("root.children[0].text", i.path)
        assertEquals(3, i.line)
        assertEquals(37, i.column)
        assertTrue(i.toString(), i.toString().startsWith("error value.empty at root.children[0].text (3:37)"))
        val syntax = XrUiDoc.parse("{\"schema\":\n  \"x\",}").errors.single()
        assertEquals("json.syntax", syntax.code)
        assertEquals(2, syntax.line)
        assertEquals(7, syntax.column)
    }

    @Test fun issuesAreSortedErrorsFirst() {
        val r = XrUiDoc.parse(
            """{"schema":"datamesh-xr-ui/1.2","id":"t","zz":1,"root":{"type":"card","children":[{"type":"text","text":"{x}"}]},"aa":2}""",
        )
        assertEquals(
            listOf("ERROR value.placeholder root.children[0].text", "WARNING field.unknown aa", "WARNING schema.minor schema", "WARNING field.unknown zz"),
            r.issues.map { "${it.severity} ${it.code} ${it.path}" },
        )
        assertFalse(r.ok)
        assertEquals(1, r.errors.size)
        assertEquals(3, r.warnings.size)
    }

    @Test fun limitsAreExact() {
        val max = "x".repeat(XrUiFormat.MAX_TEXT)
        assertTrue(XrUiDoc.parse(doc("""{"type":"text","text":"$max"}""")).ok)
        assertEquals(listOf("limit.text root.children[0].text"), codes(doc("""{"type":"text","text":"${max}y"}""")))
        // 63 dividers and the card: 64 nodes.
        assertTrue(XrUiDoc.parse(doc(List(63) { """{"type":"divider"}""" }.joinToString(","))).ok)
        assertEquals(listOf("limit.nodes root"), codes(doc(List(64) { """{"type":"divider"}""" }.joinToString(","))))
        // Depth 8: the card and seven levels below it.
        var deep = """{"type":"divider"}"""
        repeat(6) { deep = """{"type":"row","children":[$deep]}""" }
        assertTrue(XrUiDoc.parse(doc(deep)).ok)
        assertEquals("limit.depth", XrUiDoc.parse(doc("""{"type":"row","children":[$deep]}""")).errors.single().code)
        // Size: exactly MAX_BYTES is read, one more byte is not.
        val base = doc("""{"type":"divider"}""")
        val fits = base.replace("\"id\"", " ".repeat(XrUiFormat.MAX_BYTES - base.length) + "\"id\"")
        assertEquals(XrUiFormat.MAX_BYTES, fits.toByteArray().size)
        assertTrue(XrUiDoc.parse(fits).ok)
        assertTrue(XrUiDoc.parse(fits.toByteArray()).ok)
        assertEquals("limit.size", XrUiDoc.parse(" $fits").errors.single().code)
        assertEquals("limit.size", XrUiDoc.parse(" $fits".toByteArray()).errors.single().code)
    }

    @Test fun sizeCountsUtf8Bytes() {
        // "é" is two bytes and "🚀" four: the limit is on bytes, not on characters.
        val base = doc("{\"type\":\"text\",\"text\":\"\u00e9\uD83D\uDE80\"}")
        val bytes = base.toByteArray().size
        assertEquals(base.length + 3, bytes)
        val fits = base.replace("\"id\"", " ".repeat(XrUiFormat.MAX_BYTES - bytes) + "\"id\"")
        assertTrue(XrUiDoc.parse(fits).ok)
        val over = " $fits"
        assertTrue(over.length < XrUiFormat.MAX_BYTES)
        assertEquals("limit.size", XrUiDoc.parse(over).errors.single().code)
    }

    @Test fun unpairedSurrogatesInAStringAreRefused() {
        assertEquals("json.encoding", XrUiDoc.parse(doc("{\"type\":\"text\",\"text\":\"a\uD800\"}")).errors.single().code)
        assertEquals("json.encoding", XrUiDoc.parse(doc("""{"type":"text","text":"\udc00"}""")).errors.single().code)
        assertTrue(XrUiDoc.parse(doc("{\"type\":\"text\",\"text\":\"🚀\"}")).ok)
    }

    @Test fun deepNestingIsRefusedWithoutOverflow() {
        val deep = "[".repeat(60_000)
        assertEquals("limit.depth", XrUiDoc.parse(deep).errors.single().code)
        val objects = "{\"a\":".repeat(12_000)
        assertEquals("limit.depth", XrUiDoc.parse(objects).errors.single().code)
    }

    @Test fun numbersFollowTheJsonGrammar() {
        for (bad in listOf("01", "1.", ".5", "+1", "1e", "-", "0x10", "1e400", "NaN", "Infinity")) {
            val r = XrUiDoc.parse(doc("""{"type":"demo.n","v":$bad}""", ""","kits":["demo/1.0"]"""))
            assertEquals(bad, "json.syntax", r.errors.single().code)
        }
        for (good in listOf("0", "-0", "1.5", "-2.5e-3", "1E+2", "123456789")) {
            assertTrue(good, XrUiDoc.parse(doc("""{"type":"demo.n","v":$good}""", ""","kits":["demo/1.0"]""")).ok)
        }
    }

    @Test fun syntaxMessagesNameWholeCodePoints() {
        val emoji = XrUiDoc.parse("{\"schema\":\"x\"\uD83D\uDE80}").errors.single()
        assertEquals("unexpected '\uD83D\uDE80' (U+1F680), expected ',' or '}'", emoji.message)
        assertEquals(1 to 14, emoji.line to emoji.column)
        // The message is whole code points, so a strict UTF-8 encoder takes it.
        Charsets.UTF_8.newEncoder().encode(java.nio.CharBuffer.wrap(emoji.toString()))
        assertEquals("unexpected 'x' (U+0078), expected a key in quotes", XrUiDoc.parse("{x}").errors.single().message)
        assertEquals("unexpected character U+00A0 after the value", XrUiDoc.parse("{}\u00a0").errors.single().message)
        assertEquals("unexpected character U+0085, expected a value", XrUiDoc.parse("\u0085").errors.single().message)
    }

    @Test fun anErrorStopsTheDescription() {
        val r = XrUiDoc.parse(doc("""{"type":"text","text":"ok"},{"type":"text"}"""))
        assertNull(r.doc)
        assertEquals(listOf("field.missing root.children[1].text"), r.issues.map { "${it.code} ${it.path}" })
        assertTrue(runCatching { r.orThrow() }.exceptionOrNull() is XrUiException)
    }

    @Test fun aFallbackOnACoreNodeIsAnUnknownField() {
        assertEquals(listOf("field.unknown root.children[0].fallback"), codes(doc("""{"type":"divider","fallback":{"type":"divider"}}""")))
    }

    @Test fun kitNodesCannotBeTheRootOrAListItem() {
        val kits = ""","kits":["demo/1.0"]"""
        assertEquals(
            listOf("node.placement root.type"),
            codes("""{"schema":"datamesh-xr-ui/1.0","kits":["demo/1.0"],"id":"t","root":{"type":"demo.x","fallback":{"type":"card","children":[{"type":"divider"}]}}}"""),
        )
        // Its fallback is checked in the same place: a divider is no list item either.
        assertEquals(
            listOf("node.placement root.children[0].children[0].fallback.type", "node.placement root.children[0].children[0].type"),
            codes(doc("""{"type":"list","children":[{"type":"demo.x","fallback":{"type":"divider"}}]}""", kits)),
        )
    }

    @Test fun kitBindAndActionAreChecked() {
        val kits = ""","kits":["demo/1.0"]"""
        assertEquals(listOf("value.id root.children[0].bind"), codes(doc("""{"type":"demo.x","bind":"x"}""", kits)))
        assertEquals(listOf("field.type root.children[0].action"), codes(doc("""{"type":"demo.x","action":3}""", kits)))
    }

    /** Every error and warning code is produced by at least one ui-parse fixture. */
    @Test fun everyIssueCodeHasAFixture() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "conformance/ui").isDirectory }
        val seen = File(root, "conformance/ui").listFiles { f -> f.name.endsWith(".expected.jsonl") }!!
            .filter { f -> "\"subject\":\"ui-parse\"" in f.readLines().first() }
            .flatMap { f -> f.readLines().drop(2).filter { it.isNotBlank() }.map { (StrictJson.read(it, 4).first as Map<*, *>)["code"] as String } }
            .toSet()
        assertEquals(CODES, seen)
    }

    companion object {
        /** The issue codes of docs/spec/ui.md, "Issue codes". */
        val CODES = setOf(
            "json.encoding", "json.syntax", "json.duplicate-key",
            "limit.size", "limit.depth", "limit.nodes", "limit.text",
            "schema.name", "schema.major", "schema.minor",
            "field.missing", "field.type", "field.unknown",
            "value.enum", "value.id", "value.version", "value.placeholder", "value.empty", "value.control", "value.duplicate",
            "node.unknown", "node.placement", "node.fallback",
            "kit.undeclared", "ref.anchor",
        )
    }
}
