// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.DeviceProfile
import com.datamesh.xr.toolkit.spec.DisplayKind
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.LimitsResult
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.Source
import com.datamesh.xr.toolkit.spec.Sourced
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiSlot
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.PI
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The `ui-place` conformance cases in conformance/ui (conformance/README.md, "UI placement cases"): each
 * `<input>.place-<suffix>.expected.jsonl` holds a scenario (the input, the rule profile, a built-in or inline device,
 * the head pose, the entities' fixes and the placement config), the placement's summary line and one line per card. Kotlin's
 * [XrUiPlacement] writes them; the Godot plugin's C# port reads the same files and must agree within the tolerance.
 *
 * From the repository root,
 * `./gradlew :toolkit-render:testDebugUnitTest --tests '*UiPlaceConformanceTest*' -Pconformance.write=true` rewrites
 * them; without the property the test verifies them.
 */
class UiPlaceConformanceTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile && File(it, "conformance").isDirectory }
    private val dir = File(root, "conformance/ui")
    private val write = System.getProperty("conformance.write") == "true"

    private val ind = "IndustrialGlasses@1"
    private val vr = "ImmersiveVR@1"
    private val aura = "\"${BuiltInDeviceProfiles.XREAL_AURA_ID}\""
    private val quest = "\"${BuiltInDeviceProfiles.META_QUEST_3_ID}\""
    private val galaxy = "\"${BuiltInDeviceProfiles.GALAXY_XR_ID}\""
    private val openxr = "\"${BuiltInDeviceProfiles.GENERIC_OPENXR_ID}\""
    // An inline device whose budget leaves room for a wide row; the view budget stands in for its field of view.
    private val glasses = """{"id":"glasses-stub","kind":"optical-see-through","viewBudgetHDeg":55,"viewBudgetVDeg":30,""" +
        """"minTargetDeg":2,"fontScale":1.3,"fullSpaceScale":1.75}"""

    /**
     * One case. [device] is a built-in profile's ID as a JSON string, an inline device object (as in `ui-validate`) or
     * `null`; [config] the overrides of [XrUiPlacementConfig], by property name; [entities] the fixes, by the anchors' entity ID
     * (`XrUiAnchor.entityId`, without the `entity:` prefix).
     */
    private class Case(
        val input: String,
        val suffix: String,
        val rules: String,
        val device: String?,
        val yawDeg: Float = 0f,
        val pitchDeg: Float = 0f,
        val config: String = "{}",
        val entities: List<Entity> = emptyList(),
        /** The registered actions and their levels, as in `ui-validate`, or null for none (every button disabled). */
        val actions: String? = null,
        /** The names registered for them, or null for none. */
        val names: String? = null,
    )

    // The pump example's actions and names: a button for one that needs a confirmation shows its name under it.
    private val pumpActions = """{"record.submit":"hold","view.details":"none","view.note":"none","view.overview":"none",""" +
        """"view.record":"none","view.sensor":"none"}"""
    private val pumpNames = """{"record.submit":"Submit record"}"""

    /** An entity's fix: [offset] from the eye, metres; no pose when [confidence] is LOST. */
    private class Entity(val id: String, val offset: Vec3, val extentM: Vec3?, val confidence: FixConfidence = FixConfidence.LOCKED)

    private val eye = Vec3(0f, 1.6f, 0f)

    // The pump stands on the floor about 5 m away, a little to the right; its sensor is on its side.
    private val pumpB = Entity("pump-b", Vec3(0.6f, -1.2f, -5f), Vec3(0.6f, 0.8f, 0.6f))
    private val sensor = Entity("pump-b/part:temp-sensor", Vec3(0.9f, -1.0f, -4.8f), null)
    // A gauge 2.5 m ahead, a little below the eye, 20 cm across.
    private val gauge = Entity("gauge-7", Vec3(0f, -0.4f, -2.5f), Vec3(0.2f, 0.2f, 0.2f))
    private val heading = """{"reference":"HEADING"}"""

    private val cases: List<Case> = listOf(
        // The pump views on the glasses they are made for, and on the other built-in profiles.
        Case("pump-overview", "industrial-aura", ind, aura),
        Case("pump-details", "industrial-aura", ind, aura),
        Case("pump-sensor", "industrial-aura", ind, aura),
        Case("pump-record", "industrial-aura", ind, aura, actions = pumpActions, names = pumpNames),
        Case("pump-note", "industrial-aura", ind, aura),
        Case("pump-overview", "industrial-quest", ind, quest),
        Case("pump-overview", "industrial-galaxy", ind, galaxy),
        Case("pump-overview", "industrial-openxr", ind, openxr),
        Case("pump-sensor", "immersive-quest", vr, quest),
        Case("pump-record", "industrial-no-device", ind, null, actions = pumpActions, names = pumpNames),
        // The head turned and tilted: the row follows the heading, level.
        Case("pump-overview", "industrial-aura-turned", ind, aura, yawDeg = 35f, pitchDeg = -20f),
        Case("pump-sensor", "industrial-aura-looking-down", ind, aura, yawDeg = -60f, pitchDeg = -85f),
        // The config: within reach, a row of the app's own, another distance.
        Case("pump-record", "industrial-quest-reach", ind, quest, config = """{"withinReach":true}""", actions = pumpActions,
            names = pumpNames),
        Case("pump-overview", "industrial-aura-row-top", ind, aura, config = """{"rowTopDeg":14.5}"""),
        Case("pump-overview", "industrial-quest-far", ind, quest, config = """{"distanceM":1.8}"""),
        // Every slot, every node, cards side by side, world.
        Case("slots", "industrial-glasses", ind, glasses),
        Case("all-nodes", "industrial-quest", ind, quest, actions = """{"alarm.ack":"confirm","fan.set":"none","lights.set":"none",""" +
            """"line.stop":"hold","step.open":"none","view.close":"none"}""", names = """{"alarm.ack":"Acknowledge alarm","line.stop":"Stop the line"}"""),
        Case("validate-cards", "immersive-glasses", vr, glasses),
        Case("validate-world", "immersive-quest", vr, quest, config = """{"worldDistanceM":2.2}"""),
        Case("validate-world", "industrial-quest", ind, quest),
        Case("root-column-fallbacks", "industrial-aura", ind, aura),
        // Anchored entities: the row on the line of sight to the pump (the default), or on the heading.
        Case("pump-overview", "industrial-aura-entity", ind, aura, entities = listOf(pumpB)),
        Case("pump-overview", "industrial-aura-entity-heading", ind, aura, config = heading, entities = listOf(pumpB)),
        Case("pump-sensor", "industrial-aura-entities", ind, aura, entities = listOf(pumpB, sensor)),
        Case("pump-sensor", "industrial-quest-entities-turned", ind, quest, yawDeg = 25f, entities = listOf(pumpB, sensor)),
        // Lost fixes: the row stays on the heading.
        Case("pump-sensor", "industrial-aura-lost", ind, aura, entities = listOf(
            Entity(pumpB.id, Vec3.ZERO, null, FixConfidence.LOST), Entity(sensor.id, Vec3.ZERO, null, FixConfidence.LOST))),
        // A beside-anchor card: beside its entity when it fits there, in the below row as a below card (the keep-out
        // applied, with a note) when its entity is not found or it fits on neither side.
        Case("gauge-beside", "industrial-aura-entity", ind, aura, entities = listOf(gauge)),
        Case("gauge-beside", "industrial-quest-entity-turned", ind, quest, yawDeg = 25f, entities = listOf(gauge)),
        Case("gauge-beside", "industrial-aura-no-entity", ind, aura),
        // A lost fix: the beside-anchor card goes in the row, and the row stays on the heading.
        Case("gauge-beside", "industrial-aura-lost", ind, aura, entities = listOf(Entity(gauge.id, Vec3.ZERO, null, FixConfidence.LOST))),
        // The entity far to the right: its card takes the left side, inside the view budget.
        Case("pump-details", "industrial-aura-right-edge", ind, aura, config = heading,
            entities = listOf(Entity(pumpB.id, Vec3(0.7f, -0.1f, -1.6f), Vec3(0.3f, 0.3f, 0.3f)))),
        // The gauge in the band, right where the row goes: the row moves aside.
        Case("gauge-beside", "industrial-quest-entity-in-band", ind, quest, config = heading,
            entities = listOf(Entity(gauge.id, Vec3(0.05f, -0.3f, -1.0f), Vec3(0.1f, 0.1f, 0.1f)))),
        // A wide entity near the eye: its card fits on neither side within the Aura's field of view, so it goes in the row.
        Case("gauge-beside", "industrial-aura-fits-nowhere", ind, aura, config = heading,
            entities = listOf(Entity(gauge.id, Vec3(0f, -0.2f, -1.0f), Vec3(1.2f, 0.4f, 0.4f)))),
    )

    /** A flat JSON object of strings, as the cases' `actions` and `names` are. */
    private fun read(json: String): Map<String, Any?> =
        Regex("\"([^\"]+)\":\"([^\"]*)\"").findAll(json).associate { it.groupValues[1] to it.groupValues[2] }

    private fun head(c: Case): Pose3 =
        Pose3(eye, Quat.axisAngle(Vec3.UP, rad(c.yawDeg)) * Quat.axisAngle(Vec3.RIGHT, rad(c.pitchDeg)))

    private fun rad(d: Float) = (d * PI / 180).toFloat()

    private fun num(d: Double): String =
        if (d.isNaN()) "null" else BigDecimal(d).setScale(6, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()

    private fun num(f: Float): String = num(f.toDouble())

    private fun q(s: String) = "\"" + s + "\""

    /** The head pose as the conformance files write poses: millimetres, then the rotation quaternion. */
    private fun pose(p: Pose3): String = listOf(p.position.x * 1000f, p.position.y * 1000f, p.position.z * 1000f).joinToString(",", "[", ",") { num(it) } +
        listOf(p.rotation.x, p.rotation.y, p.rotation.z, p.rotation.w).joinToString(",", postfix = "]") { num(it) }

    private fun scenario(c: Case): String =
        """{"format":"datamesh-xr-conformance","version":1,"recording":null,"subject":"ui-place",""" +
            """"input":"${c.input}.json","rules":${q(c.rules)},"device":${c.device ?: "null"},""" +
            """"head":${pose(head(c))},"entities":${entities(c)},"config":${c.config},""" +
            (c.actions?.let { """"actions":$it,""" } ?: "") + (c.names?.let { """"names":$it,""" } ?: "") + """"tolerance":0.001}"""

    private fun fix(e: Entity): EntityFix =
        if (e.confidence == FixConfidence.LOST) EntityFix.lost(0L) else EntityFix(Pose3(eye + e.offset), e.extentM, e.confidence, 0L)

    private fun entities(c: Case): String = c.entities.joinToString(",", "{", "}") { e ->
        val f = fix(e)
        val extent = f.extentM?.let { "[${num(it.x)},${num(it.y)},${num(it.z)}]" } ?: "null"
        """${q(e.id)}:{"pose":${f.pose?.let(::pose) ?: "null"},"extentM":$extent,"confidence":${q(f.confidence.name)}}"""
    }

    private fun config(json: String): XrUiPlacementConfig {
        var c = XrUiPlacementConfig.DEFAULT
        val body = json.trim().removePrefix("{").removeSuffix("}").trim()
        if (body.isEmpty()) return c
        for (pair in body.split(",")) {
            val (k, v) = pair.split(":").map { it.trim() }
            c = when (k.trim('"')) {
                "distanceM" -> c.copy(distanceM = v.toFloat())
                "worldDistanceM" -> c.copy(worldDistanceM = v.toFloat())
                "withinReach" -> c.copy(withinReach = v.toBoolean())
                "anchorGapDeg" -> c.copy(anchorGapDeg = v.toFloat())
                "rowTopDeg" -> c.copy(rowTopDeg = v.toDouble())
                "reference" -> c.copy(reference = XrUiPlacementReference.valueOf(v.trim('"')))
                else -> throw AssertionError("unknown config key $k")
            }
        }
        return c
    }

    /** The inline devices of [cases]: only the keys they use. */
    private fun inline(json: String): DeviceProfile {
        val body = json.trim().removePrefix("{").removeSuffix("}")
        val pairs = body.split(",").map { it.split(":").let { (k, v) -> k.trim('"') to v.trim('"') } }.toMap()
        val b = DeviceProfile.Builder(pairs.getValue("id"))
        fun d(k: String) = pairs[k]?.let { Sourced(it.toDouble(), Source.ASSUMED) }
        for (k in pairs.keys) when (k) {
            "id" -> {}
            "kind" -> b.displayKind(Sourced(DisplayKind.valueOf(pairs.getValue(k).uppercase().replace('-', '_')), Source.ASSUMED))
            "viewBudgetHDeg" -> b.viewBudgetHDeg(d(k))
            "viewBudgetVDeg" -> b.viewBudgetVDeg(d(k))
            "minTargetDeg" -> b.minTargetDeg(d(k))
            "fontScale" -> b.fontScale(d(k))
            "fullSpaceScale" -> b.fullSpaceScale(d(k))
            else -> throw AssertionError("unknown device key $k")
        }
        return b.build()
    }

    private fun device(json: String?): DeviceProfile? = when {
        json == null -> null
        json.startsWith("\"") -> BuiltInDeviceProfiles.byId(json.trim('"')) ?: throw AssertionError("no device $json")
        else -> inline(json)
    }

    /** The summary line and the card lines of a case: what every runner computes. */
    private fun run(c: Case): List<String> {
        val rules = RuleProfiles.byName(c.rules) ?: throw AssertionError("no rule profile ${c.rules}")
        val limits = when (val l = LayoutLimits.of(rules, device(c.device))) {
            is LimitsResult.Incompatible -> throw AssertionError("${c.input}.${c.suffix}: the profiles do not intersect")
            is LimitsResult.Ok -> l.limits
        }
        val doc = XrUiDoc.parse(File(dir, "${c.input}.json").readBytes()).doc ?: throw AssertionError("${c.input} does not parse")
        val fixes = c.entities.associate { it.id to fix(it) }
        val registry = XrActionRegistry()
        val names = c.names?.let { read(it) } ?: emptyMap<String, Any?>()
        c.actions?.let { read(it) }?.forEach { (id, level) ->
            val confirm = com.datamesh.xr.toolkit.spec.XrUiConfirm.entries.first { it.json == level }
            val name = names[id] as String?
            registry.register(if (name != null) XrAction(id, confirm, name) {} else XrAction(id, confirm) {})
        }
        val p = XrUiPlacement.place(doc, limits, head(c), { fixes[it.entityId] }, config(c.config), emptyList(), registry)
        guard(c, p, limits)
        val lines = mutableListOf(
            """{"reference":${q(p.reference.name)},"spanHDeg":${num(p.spanHDeg)},"spanVDeg":${num(p.spanVDeg)},"inBudget":${p.inBudget},""" +
                """"clearOfKeepOut":${p.clearOfKeepOut},"cards":${p.cards.size},"notes":${p.notes.size}}""",
        )
        for (card in p.cards) {
            val pose = card.pose
            val position = pose?.position?.let { "[${num(it.x)},${num(it.y)},${num(it.z)}]" } ?: "null"
            val rotation = pose?.rotation?.let { "[${num(it.x)},${num(it.y)},${num(it.z)},${num(it.w)}]" } ?: "null"
            lines += """{"i":${card.index},"slot":${q(card.slot.json)},"anchor":${card.anchorId?.let(::q) ?: "null"},""" +
                """"widthDp":${num(card.sizeDp.width)},"heightDp":${num(card.sizeDp.height)},"placed":${pose != null},""" +
                """"position":$position,"rotation":$rotation,"distanceM":${num(card.distanceM)},""" +
                """"metresPerDp":${num(card.metresPerDp)},"widthM":${num(card.widthM)},"heightM":${num(card.heightM)},""" +
                """"leftDeg":${num(card.leftDeg)},"rightDeg":${num(card.rightDeg)},"topDeg":${num(card.topDeg)},""" +
                """"bottomDeg":${num(card.bottomDeg)},"nearestToCentreDeg":${num(card.nearestToCentreDeg)},""" +
                """"clearOfKeepOut":${card.clearOfKeepOut},"inRowInstead":${card.inRowInstead}}"""
        }
        return lines
    }

    /**
     * Refuses a case whose discrete outputs sit within 1e-4 of their thresholds (conformance/README.md, "How a runner
     * replays a case"): the budget (`inBudget`, within 0.001 degrees) and the keep-out (`clearOfKeepOut`).
     */
    private fun guard(c: Case, p: XrUiPlacement, limits: LayoutLimits) {
        val name = "${c.input}.${c.suffix}"
        fun clear(value: Double, threshold: Double, what: String) =
            assertTrue("$name: $what $value is within 1e-4 of its threshold $threshold", kotlin.math.abs(value - threshold) >= 1e-4)
        clear(p.spanHDeg, limits.viewBudgetHDeg + 1e-3, "spanHDeg")
        clear(p.spanVDeg, limits.viewBudgetVDeg + 1e-3, "spanVDeg")
        for (card in p.cards) {
            if (card.pose == null || card.slot == XrUiSlot.HAND || card.slot == XrUiSlot.WORLD) continue
            if (card.slot == XrUiSlot.BESIDE_ANCHOR && !card.inRowInstead) continue
            clear(card.nearestToCentreDeg, limits.centralKeepOutDeg - 1e-3, "card ${card.index} nearestToCentreDeg")
        }
    }

    @Test fun casesRegenerateOrVerify() {
        val problems = mutableListOf<String>()
        val names = HashSet<String>()
        for (c in cases) {
            val name = "${c.input}.place-${c.suffix}.expected.jsonl"
            assertTrue("duplicate $name", names.add(name))
            val lines = listOf(scenario(c)) + run(c)
            val file = File(dir, name)
            if (write) file.writeText(lines.joinToString("\n", postfix = "\n"))
            else if (!file.isFile) problems += "missing $name: regenerate (see the KDoc)"
            else if (file.readLines() != lines) problems += "$name differs: regenerate and review the diff"
        }
        val stale = dir.listFiles { f -> f.name.contains(".place-") && f.name.endsWith(".expected.jsonl") }!!
            .map { it.name }.filter { it !in names }
        if (stale.isNotEmpty()) problems += "not written by this test: $stale"
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
