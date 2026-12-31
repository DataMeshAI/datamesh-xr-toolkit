// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The agent tool export (docs/spec/agent-tools.md). The published JSON Schema and the example export are generated:
 * `./gradlew :toolkit-spec:test --tests '*XrToolSchemaTest*' -Pconformance.write=true` rewrites both. The example
 * export is checked against every example and fixture of the format by `scripts/check-ui-schema.py`.
 */
class XrToolSchemaTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "docs/spec/ui.md").isFile }
    private val write = System.getProperty("conformance.write") == "true"

    /** The pump example's actions (examples/pump-alarm): views by tap, the record held to confirm. */
    private val pumpActions = listOf(
        XrToolAction("view.overview", XrUiConfirm.NONE, "Shows the overview of the pump in alarm"),
        XrToolAction("view.details", XrUiConfirm.NONE, "Shows the pump's value and its trend"),
        XrToolAction("view.sensor", XrUiConfirm.NONE, "Shows where the temperature sensor is"),
        XrToolAction("view.record", XrUiConfirm.NONE, "Shows the record card for the gauge reading"),
        XrToolAction("view.note", XrUiConfirm.NONE, "Shows the card for a spoken observation"),
        XrToolAction("record.submit", XrUiConfirm.HOLD, "Submits the record; refuses an empty one", "Submit record"),
    )

    private val auraLimits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()

    @Suppress("UNCHECKED_CAST")
    private fun parse(json: String): Map<String, Any?> = StrictJson.read(json, 64).first as Map<String, Any?>

    @Suppress("UNCHECKED_CAST")
    private fun Any?.map(key: String): Map<String, Any?> = (this as Map<String, Any?>)[key] as Map<String, Any?>

    @Suppress("UNCHECKED_CAST")
    private fun Any?.list(key: String): List<Any?> = (this as Map<String, Any?>)[key] as List<Any?>

    private fun pinned(file: File, text: String) {
        if (write) file.writeText(text)
        assertEquals("${file.name} is generated: rerun with -Pconformance.write=true", file.readText(), text)
    }

    @Test fun thePublishedSchemaIsGeneratedFromTheFormat() {
        pinned(File(root, "docs/spec/ui.schema.json"), PrettyJson.write(XrUiJsonSchema.build(null, null)))
    }

    @Test fun theExampleExportIsPinned() {
        pinned(File(root, "docs/spec/agent-tools.example.json"), XrToolSchema.export(pumpActions, XrNodeCatalog.core, auraLimits))
    }

    @Test fun theOnlyToolIsValidateUiAndNoActionIsCallable() {
        val doc = parse(XrToolSchema.export(pumpActions, XrNodeCatalog.core, auraLimits))
        val tools = doc.list("tools")
        assertEquals(listOf(XrToolSchema.VALIDATE_UI), tools.map { (it as Map<*, *>)["name"] })
        // The held action is in the catalog and may be put in a view ...
        val held = doc.list("actions").map { it as Map<*, *> }.single { it["id"] == "record.submit" }
        assertEquals("hold", held["confirmation"])
        val action = tools[0].map("inputSchema").map("\$defs").map("action")
        assertEquals(pumpActions.map { it.id }, action["enum"])
        // ... but no tool takes an action ID as an argument or is named after one.
        val input = tools[0].map("inputSchema")
        assertEquals(listOf("view"), input.map("properties").keys.toList())
        for (t in tools) assertFalse(pumpActions.any { (t as Map<*, *>)["name"].toString().contains(it.id) })
    }

    @Test fun aConfirmActionIsHeldUnderIndustrialGlasses() {
        val actions = listOf(XrToolAction("line.stop", XrUiConfirm.CONFIRM, "Stops the line"))
        val industrial = parse(XrToolSchema.export(actions, XrNodeCatalog.core, auraLimits)).list("actions")[0] as Map<*, *>
        assertEquals("confirm", industrial["registered"])
        assertEquals("hold", industrial["confirmation"])
        val vr = LayoutLimits.of(RuleProfiles.ImmersiveVR, null).orThrow()
        assertEquals("confirm", (parse(XrToolSchema.export(actions, XrNodeCatalog.core, vr)).list("actions")[0] as Map<*, *>)["confirmation"])
    }

    @Test fun theLimitsAreTheEffectiveOnes() {
        val limits = parse(XrToolSchema.export(pumpActions, XrNodeCatalog.core, auraLimits)).map("limits")
        assertEquals("IndustrialGlasses@1", limits["rule"])
        assertEquals(BuiltInDeviceProfiles.XrealAura.id, limits["device"])
        assertEquals(2.0, limits["maxCards"])
        assertEquals(listOf(auraLimits.belowBandDeg.start, auraLimits.belowBandDeg.endInclusive), limits["belowBandDeg"])
        assertFalse("world" in (limits["slots"] as List<*>))
        assertEquals("off", parse(XrToolSchema.export(pumpActions, XrNodeCatalog.core, LayoutLimits.of(RuleProfiles.ImmersiveVR, null).orThrow()))
            .map("limits").map("rules")["V-LAYOUT-002"])
    }

    @Test fun theExportIsDeterministic() {
        assertEquals(
            XrToolSchema.export(pumpActions, XrNodeCatalog.core, auraLimits),
            XrToolSchema.export(pumpActions.toList(), XrNodeCatalog.core, LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()),
        )
    }

    @Test fun aKitInTheCatalogDescribesItsNodes() {
        val kit = XrToolKit(
            "industrial/1.0",
            listOf(XrToolKitNode("industrial.trend", "A trend line of a time series", """{"properties":{"window":{"type":"string"}},"required":["window"]}""")),
        )
        val catalog = XrNodeCatalog.core.plus(kit)
        assertEquals(listOf("industrial/1.0"), catalog.kitIds)
        val doc = parse(XrToolSchema.export(pumpActions, catalog, auraLimits))
        assertEquals(listOf("industrial/1.0"), doc["kits"])
        assertTrue(doc.list("nodes").any { (it as Map<*, *>)["type"] == "industrial.trend" && it["kit"] == "industrial/1.0" })
        val defs = doc.list("tools")[0].map("inputSchema").map("\$defs")
        assertNotNull(defs["kit:industrial.trend"])
        assertNotNull(defs["rootKit:industrial.trend"])
        assertEquals(listOf("fallback"), defs.map("otherKitNode").list("allOf").let { (it[1] as Map<*, *>)["required"] })
        assertThrows(IllegalArgumentException::class.java) { catalog.plus(XrToolKit("industrial/2.0", emptyList())) }
    }

    @Test fun badKitEntriesAndActionsAreRefused() {
        assertThrows(IllegalArgumentException::class.java) { XrToolKitNode("trend", "no kit name") }
        assertThrows(IllegalArgumentException::class.java) { XrToolKitNode("industrial.trend", "not JSON", "{") }
        assertThrows(IllegalArgumentException::class.java) { XrToolKitNode("industrial.trend", "an array", "[]") }
        assertThrows(IllegalArgumentException::class.java) { XrToolKitNode("industrial.trend", "a ref", """{"${'$'}ref":"#/x"}""") }
        assertThrows(IllegalArgumentException::class.java) { XrToolKit("industrial/1.0", listOf(XrToolKitNode("game.wheel", "another kit's node"))) }
        assertThrows(IllegalArgumentException::class.java) { XrToolAction("has space", XrUiConfirm.NONE, "not an ID") }
        assertThrows(IllegalArgumentException::class.java) { XrToolAction("a", XrUiConfirm.NONE, " ") }
        val twice = listOf(XrToolAction("a", XrUiConfirm.NONE, "one"), XrToolAction("a", XrUiConfirm.HOLD, "two"))
        assertThrows(IllegalArgumentException::class.java) { XrToolSchema.export(twice, XrNodeCatalog.core, auraLimits) }
    }

    private val validator = XrUiValidator(
        auraLimits,
        actions = pumpActions.associate { it.id to it.consequence },
        names = pumpActions.mapNotNull { a -> a.name?.let { a.id to it } }.toMap(),
        data = { true },
        audit = true,
    )

    @Test fun validateUiReturnsTheValidatorsFindings() {
        val overview = File(root, "conformance/ui/pump-overview.json").readText()
        val ok = parse(XrToolSchema.validateUi(validator, """{"view":$overview}"""))
        assertEquals(true, ok["ok"])
        assertEquals(validator.validate(StringBuilder().also { StrictJson.write(it, StrictJson.read(overview, 32).first) }.toString()).hash, ok["hash"])

        val tall = File(root, "conformance/ui/pump-overview-tall.json").readText()
        val refused = parse(XrToolSchema.validateUi(validator, """{"view":$tall}"""))
        assertEquals(false, refused["ok"])
        val report = validator.validate(tall)
        assertEquals(report.findings.map { listOf(it.rule, it.severity.name.lowercase(), it.path) },
            refused.list("findings").map { val f = it as Map<*, *>; listOf(f["rule"], f["severity"], f["path"]) })
        assertTrue(report.findings.any { it.rule == XrUiRules.LAYOUT_002 })

        // The view as a JSON string gives the same verdict, and result() is what validateUi returns.
        val quoted = StringBuilder().also { StrictJson.writeString(it, tall) }.toString()
        assertEquals(XrToolSchema.result(report), XrToolSchema.validateUi(validator, """{"view":$quoted}"""))
    }

    @Test fun validateUiRefusesBadArgumentsWithAFinding() {
        for (args in listOf("", "[]", "{}", """{"view":1}""", """{"view":{},"x":1}""", """{"view":{}""")) {
            val r = parse(XrToolSchema.validateUi(validator, args))
            assertEquals(args, false, r["ok"])
            val f = r.list("findings").map { it as Map<*, *> }
            assertTrue(args, f.isNotEmpty() && f.all { it["severity"] == "error" })
        }
        val unregistered = """{"view":{"schema":"datamesh-xr-ui/1.0","id":"v","root":{"type":"card","children":[{"type":"button","label":"Go","action":"line.stop"}]}}}"""
        val r = parse(XrToolSchema.validateUi(validator, unregistered))
        assertEquals(false, r["ok"])
        assertTrue(r.list("findings").any { (it as Map<*, *>)["rule"] == XrUiRules.ACT_001 })
    }
}
