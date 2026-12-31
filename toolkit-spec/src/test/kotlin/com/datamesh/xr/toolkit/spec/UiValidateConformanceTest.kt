// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The `ui-validate` conformance cases in conformance/ui (conformance/README.md, "UI validation cases"): each
 * `<input>.<suffix>.expected.jsonl` holds a scenario (the input, the rule profile, an inline device, the registries),
 * the result line and the sorted findings. The Kotlin validator writes them from [cases]; the Godot plugin's C#
 * validator reads the same files.
 *
 * From the repository root, `./gradlew :toolkit-spec:test --tests '*UiValidateConformanceTest*' -Pconformance.write=true`
 * rewrites them; without the property the test verifies them.
 */
class UiValidateConformanceTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile && File(it, "conformance").isDirectory }
    private val dir = File(root, "conformance/ui")
    private val write = System.getProperty("conformance.write") == "true"

    private val glasses = """{"id":"glasses-stub","kind":"optical-see-through","viewBudgetHDeg":55,"viewBudgetVDeg":30,""" +
        """"minTargetDeg":2,"fontScale":1.3,"fullSpaceScale":1.75}"""
    private val headset = """{"id":"headset-stub","kind":"video-passthrough","viewBudgetHDeg":80,"minTargetDeg":1.5}"""
    // The XREAL Aura's values, with the field of view derived from the press diagonal (docs/spec/device-profiles.md).
    private val aura = """{"id":"aura-stub","kind":"optical-see-through","viewBudgetHDeg":55,"viewBudgetVDeg":30,""" +
        """"minTargetDeg":2,"fontScale":1.3,"fullSpaceScale":1.75,"fovHDeg":61.4,"fovVDeg":40.7}"""
    private val pumpActions = """{"record.submit":"hold","view.details":"none","view.note":"none","view.overview":"none",""" +
        """"view.record":"none","view.sensor":"none"}"""
    // The wearer-facing names the app registered: every action that needs a confirmation has one.
    private val pumpNames = """{"record.submit":"Submit record"}"""
    private val pumpData = """["pump-b.temp","pump-b.temp.series"]"""
    private val ind = "\"IndustrialGlasses@1\""
    private val vr = "\"ImmersiveVR@1\""
    private val mr = "\"MixedRealityGame@1\""
    private val gameActions = """{"round.new":"confirm","bag.toggle":"none"}"""
    private val ballActions = pickActions("ball.red", "ball.blue", "ball.gold", "ball.green", "ball.white", "ball.black")
    private val gameData = """["score","balls"]"""
    private val gameNames = """{"round.new":"Start a new round"}"""

    /** One case: [suffix] names it after its profiles and what it checks. */
    private class Case(
        val input: String,
        val suffix: String,
        val rules: String,
        val device: String?,
        val actions: String,
        val data: String,
        val kits: String = "[]",
        val audit: Boolean = true,
        val lightFills: Boolean = false,
        /** The registered names: null for the pump example's when [actions] are its actions, "{}" for none. */
        val names: String? = null,
        /** Whether the scene has entities (`V-ANCHOR-001`); written only when true. */
        val sceneEntities: Boolean = false,
    )

    private fun namesOf(c: Case): String? = (c.names ?: if (c.actions == pumpActions) pumpNames else null)?.takeIf { it != "{}" }

    private fun pickActions(vararg ids: String) = ids.joinToString(",", "{", "}") { "\"$it\":\"none\"" }

    private val cases: List<Case> = listOf(
        // The pump example's three views.
        Case("pump-overview", "industrial-glasses", ind, glasses, pumpActions, pumpData),
        Case("pump-overview", "industrial-headset", ind, headset, pumpActions, pumpData),
        Case("pump-overview", "industrial-no-device", ind, null, pumpActions, pumpData),
        Case("pump-overview", "immersive-glasses", vr, glasses, pumpActions, pumpData),
        Case("pump-sensor", "industrial-glasses", ind, glasses, pumpActions, pumpData),
        Case("pump-sensor", "industrial-headset", ind, headset, pumpActions, pumpData),
        Case("pump-record", "industrial-glasses", ind, glasses, pumpActions, pumpData),
        Case("pump-record", "industrial-headset", ind, headset, pumpActions, pumpData),
        Case("pump-sensor", "immersive-headset", vr, headset, pumpActions, pumpData),
        Case("pump-record", "immersive-glasses", vr, glasses, pumpActions, pumpData),
        // On the glasses the views are made for: the "below" band ends inside the vertical field of view.
        Case("pump-overview", "industrial-aura", ind, aura, pumpActions, pumpData),
        Case("pump-details", "industrial-aura", ind, aura, pumpActions, pumpData),
        Case("pump-sensor", "industrial-aura", ind, aura, pumpActions, pumpData),
        Case("pump-record", "industrial-aura", ind, aura, pumpActions, pumpData),
        Case("pump-note", "industrial-aura", ind, aura, pumpActions, pumpData),
        // The earlier, taller overview (status, value, trend, buttons and a hint in one card) does not fit that band.
        Case("pump-overview-tall", "industrial-aura", ind, aura, pumpActions, pumpData),
        // A beside-anchor card goes in that band when its entity is lost, so it must fit it too: a tall one is refused,
        // the gauge card passes.
        Case("validate-beside-tall", "industrial-aura", ind, aura, pumpActions, pumpData),
        Case("gauge-beside", "industrial-aura", ind, aura, pickActions("view.overview"), """["gauge-7.pressure"]"""),
        // A vertical field of view too short for the band: an empty intersection.
        Case("pump-overview", "industrial-short-fov", ind,
            """{"id":"short-fov-stub","kind":"optical-see-through","fovVDeg":22}""", pumpActions, pumpData),
        // Structure: parse issues become V-SCHEMA-*.
        Case("json-comment", "industrial", ind, null, "{}", "[]"),
        Case("schema-major", "industrial", ind, null, "{}", "[]"),
        Case("limit-nodes", "industrial", ind, null, "{}", "[]"),
        Case("limit-text", "industrial", ind, null, "{}", "[]"),
        // References.
        Case("pump-overview", "industrial-unregistered", ind, glasses, """{"view.sensor":"none"}""", pumpData),
        Case("pump-overview", "industrial-no-data", ind, glasses, pumpActions, "[]"),
        Case("validate-placeholder", "industrial-glasses", ind, glasses, pumpActions, pumpData),
        Case("validate-kit-no-fallback", "industrial-no-kit", ind, glasses, pumpActions, pumpData),
        Case("validate-kit-no-fallback", "industrial-kit", ind, glasses, pumpActions, pumpData, kits = """["industrial/1.2"]"""),
        Case("validate-confirm-none", "industrial-glasses", ind, glasses, pumpActions, pumpData),
        Case("pump-record", "industrial-no-audit", ind, glasses, pumpActions, pumpData, audit = false),
        Case("pump-record", "immersive-no-audit", vr, headset, pumpActions, pumpData, audit = false),
        // A button whose action needs a confirmation and has no registered name: refused on glasses, a warning in VR.
        Case("pump-record", "industrial-no-name", ind, glasses, pumpActions, pumpData, names = "{}"),
        Case("pump-record", "immersive-no-name", vr, headset, pumpActions, pumpData, names = "{}"),
        // Rules.
        Case("validate-voice", "industrial-glasses", ind, glasses, pickActions("pump.stop", "pump.stop-all"), "[]"),
        Case("validate-wide", "industrial-glasses", ind, glasses, pickActions("pick.inlet-valve", "pick.outlet-valve",
            "pick.bypass-line", "pick.drain-cock", "pick.vent-stack", "pick.cooling-loop", "pick.spare-feed"), "[]"),
        Case("validate-wide", "immersive-headset", vr, headset, pickActions("pick.inlet-valve", "pick.outlet-valve",
            "pick.bypass-line", "pick.drain-cock", "pick.vent-stack", "pick.cooling-loop", "pick.spare-feed"), "[]"),
        Case("validate-tall", "industrial-glasses", ind, glasses, "{}", "[]"),
        Case("validate-tall", "immersive-glasses", vr, glasses, "{}", "[]"),
        Case("validate-world", "industrial-headset", ind, headset, pumpActions, "[]"),
        Case("validate-world", "immersive-glasses", vr, glasses, pumpActions, "[]"),
        // ImmersiveVR on optical see-through: a downgrade. The full-view panel is refused, other views still show.
        Case("validate-large-panel", "immersive-glasses", vr, glasses, pickActions("pick.pressure", "pick.flow-rate",
            "pick.vibration", "pick.noise", "pick.leakage", "pick.heat"), "[]"),
        Case("validate-large-panel", "industrial-glasses", ind, glasses, pickActions("pick.pressure", "pick.flow-rate",
            "pick.vibration", "pick.noise", "pick.leakage", "pick.heat"), "[]"),
        Case("validate-large-panel", "immersive-headset", vr, headset, pickActions("pick.pressure", "pick.flow-rate",
            "pick.vibration", "pick.noise", "pick.leakage", "pick.heat"), "[]"),
        Case("validate-cards", "industrial-glasses", ind, glasses, pumpActions, "[]"),
        Case("validate-cards", "immersive-glasses", vr, glasses, pumpActions, "[]"),
        Case("pump-overview", "industrial-small-text", ind,
            """{"id":"small-text-stub","kind":"optical-see-through","minTextArcmin":45}""", pumpActions, pumpData),
        Case("pump-details", "industrial-small-text", ind,
            """{"id":"small-text-stub","kind":"optical-see-through","minTextArcmin":45}""", pumpActions, pumpData),
        Case("pump-overview", "industrial-large-targets", ind,
            """{"id":"large-target-stub","kind":"optical-see-through","minTargetDeg":3}""", pumpActions, pumpData),
        Case("validate-list", "industrial-glasses", ind, glasses, pickActions("pick.north-pump", "pick.south-pump", "pick.spare-pump"), "[]"),
        Case("validate-list", "immersive-headset", vr, headset, pickActions("pick.north-pump", "pick.south-pump", "pick.spare-pump"), "[]"),
        Case("pump-overview", "industrial-light-glasses", ind, glasses, pumpActions, pumpData, lightFills = true),
        Case("pump-overview", "industrial-light-headset", ind, headset, pumpActions, pumpData, lightFills = true),
        Case("validate-claim", "industrial-glasses", ind, glasses, pumpActions, "[]"),
        // A custom profile: one card only, so the sensor view's fallback card counts against it.
        Case("pump-sensor", "custom-one-card", """{"schema":"datamesh-xr-rules/1.0","id":"OneCard","version":1,""" +
            """"extends":"IndustrialGlasses@1","maxCards":1}""", glasses, pumpActions, pumpData),
        Case("validate-list", "custom-gap-warning", """{"schema":"datamesh-xr-rules/1.0","id":"LooseGaps","version":1,""" +
            """"extends":"IndustrialGlasses@1","rules":{"V-TGT-002":"warning"}}""", glasses,
            pickActions("pick.north-pump", "pick.south-pump", "pick.spare-pump"), "[]"),
        // MixedRealityGame: UI in the scene, at most 4 cards, nothing over the centre of view.
        Case("game-hud", "mixed-headset", mr, headset, gameActions, gameData, names = gameNames),
        Case("game-hud", "immersive-headset", vr, headset, gameActions, gameData, names = gameNames),
        Case("game-hud", "mixed-glasses", mr, glasses, gameActions, gameData, names = gameNames),
        Case("game-hud", "mixed-no-audit", mr, headset, gameActions, gameData, audit = false, names = gameNames),
        Case("game-hud", "mixed-no-name", mr, headset, gameActions, gameData, names = "{}"),
        Case("validate-world", "mixed-headset", mr, headset, pumpActions, "[]"),
        Case("validate-four-cards", "mixed-headset", mr, headset, "{}", "[]"),
        Case("validate-five-cards", "mixed-headset", mr, headset, "{}", "[]"),
        Case("validate-five-cards", "immersive-headset", vr, headset, "{}", "[]"),
        Case("validate-tall", "mixed-headset", mr, headset, "{}", "[]"),
        Case("validate-large-panel", "mixed-headset", mr, headset, pickActions("pick.pressure", "pick.flow-rate",
            "pick.vibration", "pick.noise", "pick.leakage", "pick.heat"), "[]"),
        Case("validate-world-panel", "mixed-headset", mr, headset, ballActions, "[]"),
        Case("validate-world-panel", "immersive-headset", vr, headset, ballActions, "[]"),
        Case("validate-confirm-none", "mixed-headset", mr, headset, pumpActions, pumpData),
        Case("validate-list", "mixed-headset", mr, headset, pickActions("pick.north-pump", "pick.south-pump", "pick.spare-pump"), "[]"),
        // The scene has entities: a view without an anchor is a reminder (V-ANCHOR-001), off under MixedRealityGame.
        Case("pump-record-unanchored", "industrial-aura-scene", ind, aura, pumpActions, pumpData, sceneEntities = true),
        Case("pump-record-unanchored", "immersive-headset-scene", vr, headset, pumpActions, pumpData, sceneEntities = true),
        Case("pump-record-unanchored", "mixed-headset-scene", mr, headset, pumpActions, pumpData, sceneEntities = true),
        Case("pump-record", "industrial-aura-scene", ind, aura, pumpActions, pumpData, sceneEntities = true),
        Case("pump-record-unanchored", "industrial-aura", ind, aura, pumpActions, pumpData),
        Case("pump-record-unanchored", "custom-anchor-off-scene", """{"schema":"datamesh-xr-rules/1.0","id":"NoAnchorReminder",""" +
            """"version":1,"extends":"IndustrialGlasses@1","rules":{"V-ANCHOR-001":"off"}}""", aura, pumpActions, pumpData, sceneEntities = true),
        // An empty intersection: the distance ranges do not overlap.
        Case("pump-overview", "industrial-incompatible", ind,
            """{"id":"far-stub","kind":"optical-see-through","panelDistanceM":[3,5]}""", pumpActions, pumpData),
    )

    private fun scenario(c: Case): String =
        """{"format":"datamesh-xr-conformance","version":1,"recording":null,"subject":"ui-validate",""" +
            """"input":"${c.input}.json","rules":${c.rules},"device":${c.device ?: "null"},"actions":${c.actions},""" +
            (namesOf(c)?.let { """"names":$it,""" } ?: "") +
            """"data":${c.data},"kits":${c.kits},"audit":${c.audit},"lightFills":${c.lightFills}""" +
            (if (c.sceneEntities) ""","sceneEntities":true}""" else "}")

    private fun quote(s: String) = StringBuilder().also { StrictJson.writeString(it, s) }.toString()

    private fun device(o: Map<*, *>): DeviceProfile {
        val b = DeviceProfile.Builder(o["id"] as String)
        fun d(k: String) = (o[k] as Double?)?.let { Sourced(it, Source.ASSUMED) }
        for (key in o.keys) {
            val k = key as String
            when (k) {
                "id" -> {}
                "kind" -> b.displayKind(Sourced(DisplayKind.valueOf((o[k] as String).uppercase().replace('-', '_')), Source.ASSUMED))
                "viewBudgetHDeg" -> b.viewBudgetHDeg(d(k))
                "viewBudgetVDeg" -> b.viewBudgetVDeg(d(k))
                "minTargetDeg" -> b.minTargetDeg(d(k))
                "minTargetGapDeg" -> b.minTargetGapDeg(d(k))
                "minTextArcmin" -> b.minTextArcmin(d(k))
                "minStrokeArcmin" -> b.minStrokeArcmin(d(k))
                "nearReachM" -> b.nearReachM(d(k))
                "fontScale" -> b.fontScale(d(k))
                "fullSpaceScale" -> b.fullSpaceScale(d(k))
                "fovHDeg" -> b.fovHDeg(d(k))
                "fovVDeg" -> b.fovVDeg(d(k))
                "panelDistanceM" -> (o[k] as List<*>).let { b.panelDistanceM(Sourced((it[0] as Double)..(it[1] as Double), Source.ASSUMED)) }
                else -> throw AssertionError("unknown device key $k")
            }
        }
        return b.build()
    }

    /** The result line and the finding lines of a scenario: what every runner computes. */
    private fun run(s: Map<*, *>): List<String> {
        val rules = when (val r = s["rules"]) {
            is String -> RuleProfiles.byName(r) ?: throw AssertionError("no rule profile $r")
            else -> RuleProfile.fromJson(StringBuilder().also { StrictJson.write(it, r) }.toString())
        }
        val dev = (s["device"] as Map<*, *>?)?.let { device(it) }
        val limits = when (val l = LayoutLimits.of(rules, dev)) {
            is LimitsResult.Incompatible -> return listOf("""{"ok":false,"incompatible":true}""")
            is LimitsResult.Ok -> l.limits
        }
        val actions = (s["actions"] as Map<*, *>).entries.associate { (k, v) ->
            k as String to XrUiConfirm.entries.first { it.json == v }
        }
        val names = (s["names"] as Map<*, *>?)?.entries?.associate { (k, v) -> k as String to v as String } ?: emptyMap()
        val data = (s["data"] as List<*>).map { it as String }.toSet()
        val v = XrUiValidator(limits, actions, names, { it in data }, s["audit"] as Boolean, (s["kits"] as List<*>).map { it as String },
            s["lightFills"] as Boolean, null, s["sceneEntities"] as Boolean? ?: false)
        val report = v.validate(File(dir, s["input"] as String).readBytes())
        return listOf("""{"ok":${report.ok}}""") + report.findings.map {
            """{"severity":"${it.severity.name.lowercase()}","rule":"${it.rule}","path":${quote(it.path)}}"""
        }
    }

    private fun read(line: String) = StrictJson.read(line, 16).first

    @Test fun casesRegenerateOrVerify() {
        val problems = mutableListOf<String>()
        val names = HashSet<String>()
        for (c in cases) {
            val name = "${c.input}.${c.suffix}.expected.jsonl"
            assertTrue("duplicate $name", names.add(name))
            val s = scenario(c)
            val lines = listOf(s) + run(read(s) as Map<*, *>)
            val file = File(dir, name)
            if (write) file.writeText(lines.joinToString("\n", postfix = "\n"))
            else if (!file.isFile) problems += "missing $name: regenerate (see the KDoc)"
            else if (file.readLines() != lines) problems += "$name differs: regenerate and review the diff"
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    /** What any runner does: replay each `ui-validate` file by value; other subjects are skipped (null). */
    private fun replay(file: File): String? {
        val lines = file.readLines().filter { it.isNotBlank() }
        val s = read(lines.first()) as Map<*, *>
        if (s["subject"] != "ui-validate") return null
        assertEquals(file.name, null, s["recording"])
        val actual = run(s).map { read(it) }
        val expected = lines.drop(1).map { read(it) }
        return if (expected == actual) "passed" else "${file.name}: expected $expected, got $actual"
    }

    @Test fun everyValidateFileReplays() {
        val files = dir.listFiles { f -> f.name.endsWith(".expected.jsonl") }!!.sortedBy { it.name }
        val results = files.map { replay(it) }
        assertTrue("too few ui-validate cases", results.count { it == "passed" } >= 30)
        val failed = results.filterNotNull().filter { it != "passed" }
        assertTrue(failed.joinToString("\n"), failed.isEmpty())
    }

    @Test fun anUnknownSubjectIsSkipped() {
        val tmp = kotlin.io.path.createTempDirectory("ui-validate").toFile()
        val file = File(tmp, "future.expected.jsonl")
        file.writeText("""{"format":"datamesh-xr-conformance","version":1,"recording":null,"subject":"ui-transition","input":"x.json"}""" + "\n")
        assertEquals(null, replay(file))
        assertEquals(null, replay(File(dir, "pump-overview.expected.jsonl")))
    }

    /** Every rule fails in at least one case, and every case's input exists. */
    @Test fun everyRuleIsCovered() {
        val seen = HashSet<String>()
        var passing = 0
        for (f in dir.listFiles { f -> f.name.endsWith(".expected.jsonl") }!!) {
            val lines = f.readLines().filter { it.isNotBlank() }
            val s = read(lines.first()) as Map<*, *>
            if (s["subject"] != "ui-validate") continue
            assertTrue(f.name, File(dir, s["input"] as String).isFile)
            if ((read(lines[1]) as Map<*, *>)["ok"] == true) passing++
            for (l in lines.drop(2)) seen += (read(l) as Map<*, *>)["rule"] as String
        }
        assertEquals(XrUiRules.all.toSet(), seen)
        assertTrue(passing >= 10)
    }
}
