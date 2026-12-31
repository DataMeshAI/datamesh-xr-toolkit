// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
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
import com.datamesh.xr.toolkit.spec.XrUiSeverity
import com.datamesh.xr.toolkit.spec.XrUiSlot
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The `ui-probe` conformance cases in conformance/ui (conformance/README.md, "UI probe cases"): each
 * `<input>.probe-<suffix>.expected.jsonl` holds a scenario (the input, the rule profile, a built-in or inline device,
 * the `below` row's top, the reference and the entities' fixes), a summary line and one line per geometry issue of
 * [XrUiProbe] (`probe.fov`, `probe.keep-out`). The Godot plugin's C# port of the geometry checks reads the same files.
 * The probe's checks of each control and its engine runs are not part of these cases.
 *
 * From the repository root,
 * `./gradlew :toolkit-render:testDebugUnitTest --tests '*UiProbeConformanceTest*' -Pconformance.write=true` rewrites
 * them; without the property the test verifies them.
 */
class UiProbeConformanceTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile && File(it, "conformance").isDirectory }
    private val dir = File(root, "conformance/ui")
    private val write = System.getProperty("conformance.write") == "true"

    private val ind = "IndustrialGlasses@1"
    private val vr = "ImmersiveVR@1"
    private val aura = "\"${BuiltInDeviceProfiles.XREAL_AURA_ID}\""
    private val quest = "\"${BuiltInDeviceProfiles.META_QUEST_3_ID}\""
    // Glasses with a view budget and no field of view: the budget stands in.
    private val glasses = """{"id":"glasses-stub","kind":"optical-see-through","viewBudgetHDeg":55,"viewBudgetVDeg":30,""" +
        """"minTargetDeg":2,"fontScale":1.3,"fullSpaceScale":1.75}"""
    // The same with a slim horizontal budget.
    private val slim = """{"id":"slim-stub","kind":"optical-see-through","viewBudgetHDeg":25,"viewBudgetVDeg":30,""" +
        """"minTargetDeg":2,"fontScale":1.3,"fullSpaceScale":1.75}"""
    // A headset with a narrow but tall field of view: the band is not clamped, and wide cards reach past it.
    private val narrow = """{"id":"narrow-stub","kind":"video-passthrough","fovHDeg":30,"fovVDeg":100}"""

    private class Case(
        val input: String,
        val suffix: String,
        val rules: String,
        val device: String?,
        val belowTopDeg: Double? = null,
        val reference: XrUiPlacementReference = XrUiPlacementReference.ANCHORED_ENTITY,
        val entities: List<Entity> = emptyList(),
    )

    /** An entity's fix: [offset] from the eye, metres. */
    private class Entity(val id: String, val offset: Vec3, val extentM: Vec3?, val confidence: FixConfidence = FixConfidence.LOCKED)

    private val head = HeadPose.DEFAULT
    private val pumpB = Entity("pump-b", Vec3(0f, -1.2f, -5f), Vec3(0.6f, 0.8f, 0.6f))
    private val nearGauge = Entity("gauge-7", Vec3(0f, -0.5f, -1.6f), Vec3(0.5f, 0.5f, 0.5f), FixConfidence.APPROXIMATE)

    private val cases: List<Case> = listOf(
        // The field of view known: the pump views fit the Aura's.
        Case("pump-overview", "industrial-aura", ind, aura),
        Case("pump-sensor", "industrial-aura", ind, aura),
        Case("slots", "industrial-quest", ind, quest),
        // A field of view too narrow for the card.
        Case("pump-overview", "industrial-narrow", ind, narrow),
        // The row placed into the keep-out by the app; ImmersiveVR turns V-LAYOUT-002 off.
        Case("pump-overview", "industrial-aura-keep-out", ind, aura, belowTopDeg = 4.0),
        Case("pump-overview", "immersive-quest-keep-out", vr, quest, belowTopDeg = 4.0),
        // The field of view unknown: the view budget stands in, with a note.
        Case("pump-overview", "industrial-glasses", ind, glasses),
        Case("slots", "industrial-glasses", ind, glasses),
        Case("pump-sensor", "industrial-slim", ind, slim),
        Case("validate-wide", "industrial-glasses", ind, glasses),
        Case("validate-tall", "industrial-glasses", ind, glasses),
        // Taller than the vertical budget as placed: the span is refused at the root.
        Case("all-nodes", "industrial-glasses", ind, glasses),
        // About the line of sight to an anchored entity, or on the heading.
        Case("pump-overview", "industrial-aura-entity", ind, aura, entities = listOf(pumpB)),
        Case("gauge-beside", "industrial-aura-near-heading", ind, aura, reference = XrUiPlacementReference.HEADING, entities = listOf(nearGauge)),
    )

    private fun num(d: Double): String =
        if (d.isNaN()) "null" else BigDecimal(d).setScale(6, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()

    private fun num(f: Float): String = num(f.toDouble())

    private fun q(s: String) = "\"" + s + "\""

    private fun pose(p: Pose3): String = listOf(p.position.x * 1000f, p.position.y * 1000f, p.position.z * 1000f).joinToString(",", "[", ",") { num(it) } +
        listOf(p.rotation.x, p.rotation.y, p.rotation.z, p.rotation.w).joinToString(",", postfix = "]") { num(it) }

    private fun fix(e: Entity): EntityFix = EntityFix(Pose3(head.position + e.offset), e.extentM, e.confidence, 0L)

    private fun entities(c: Case): String = c.entities.joinToString(",", "{", "}") { e ->
        val f = fix(e)
        val extent = f.extentM?.let { "[${num(it.x)},${num(it.y)},${num(it.z)}]" } ?: "null"
        """${q(e.id)}:{"pose":${f.pose?.let(::pose) ?: "null"},"extentM":$extent,"confidence":${q(f.confidence.name)}}"""
    }

    private fun scenario(c: Case): String =
        """{"format":"datamesh-xr-conformance","version":1,"recording":null,"subject":"ui-probe",""" +
            """"input":"${c.input}.json","rules":${q(c.rules)},"device":${c.device ?: "null"},"head":${pose(head)},""" +
            """"belowTopDeg":${c.belowTopDeg?.let { num(it) } ?: "null"},"reference":${q(c.reference.name)},"entities":${entities(c)}}"""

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
            "fovHDeg" -> b.fovHDeg(d(k))
            "fovVDeg" -> b.fovVDeg(d(k))
            else -> throw AssertionError("unknown device key $k")
        }
        return b.build()
    }

    private fun device(json: String?): DeviceProfile? = when {
        json == null -> null
        json.startsWith("\"") -> BuiltInDeviceProfiles.byId(json.trim('"')) ?: throw AssertionError("no device $json")
        else -> inline(json)
    }

    private fun limits(c: Case): LayoutLimits {
        val rules = RuleProfiles.byName(c.rules) ?: throw AssertionError("no rule profile ${c.rules}")
        return when (val l = LayoutLimits.of(rules, device(c.device))) {
            is LimitsResult.Incompatible -> throw AssertionError("${c.input}.${c.suffix}: the profiles do not intersect")
            is LimitsResult.Ok -> l.limits
        }
    }

    /** The summary line and the issue lines of a case: what every runner computes. */
    private fun run(c: Case): List<String> {
        val limits = limits(c)
        val doc = XrUiDoc.parse(File(dir, "${c.input}.json").readBytes()).doc ?: throw AssertionError("${c.input} does not parse")
        val fixes = c.entities.associate { it.id to fix(it) }
        val config = XrUiProbeConfig(head = head, belowTopDeg = c.belowTopDeg, entityPose = { fixes[it.entityId] }, reference = c.reference)
        val report = XrUiProbe(limits, config).probe(doc, XrActionRegistry())
        guard(c, doc, limits, config)
        val geometry = report.issues.filter { it.code == "probe.fov" || it.code == "probe.keep-out" }
        val ok = geometry.none { it.severity == XrUiSeverity.ERROR }
        val lines = mutableListOf(
            """{"ok":$ok,"issues":${geometry.size},"notes":${report.notes.joinToString(",", "[", "]") { q(it) }}}""",
        )
        for (i in geometry) {
            lines += """{"severity":${q(if (i.severity == XrUiSeverity.ERROR) "error" else "warning")},"code":${q(i.code)},"path":${q(i.path)}}"""
        }
        return lines
    }

    /**
     * Refuses a case whose decisions sit within 1e-3 degrees of their thresholds (conformance/README.md, "How a
     * runner replays a case"): each card's reach past the field of view or the horizontal budget, the vertical span,
     * and a row card's nearest angle to the keep-out, computed as the probe computes them.
     */
    private fun guard(c: Case, doc: XrUiDoc, limits: LayoutLimits, config: XrUiProbeConfig) {
        val name = "${c.input}.probe-${c.suffix}"
        fun clear(value: Double, threshold: Double, what: String) =
            assertTrue("$name: $what $value is within 1e-3 of its threshold $threshold", abs(value - threshold) >= 1e-3)
        val p = XrUiPlacement.place(doc, limits, head, config.entityPose,
            XrUiPlacementConfig(rowTopDeg = c.belowTopDeg, reference = c.reference))
        val centre = if (p.reference == XrUiPlacementReference.ANCHORED_ENTITY) p.head else head
        val fovH = limits.device?.display?.fovHDeg?.value
        val fovV = limits.device?.display?.fovVDeg?.value
        var top = -Double.MAX_VALUE
        var bottom = Double.MAX_VALUE
        for (card in p.cards) {
            val pose = card.pose ?: continue
            if (!card.inView) continue
            val w = card.sizeDp.width.toFloat() * card.metresPerDp / 2
            val h = card.sizeDp.height.toFloat() * card.metresPerDp / 2
            if (fovH != null && fovV != null) {
                var yaw = 0.0
                var pitch = 0.0
                for ((x, y) in listOf(-w to -h, -w to h, w to -h, w to h)) {
                    val d = centre.rotation.inverse().rotate(pose.transformPoint(Vec3(x, y, 0f)) - centre.position).normalized()
                    yaw = max(yaw, abs(Math.toDegrees(atan2(d.x.toDouble(), -d.z.toDouble()))))
                    pitch = max(pitch, abs(Math.toDegrees(atan2(d.y.toDouble(), sqrt((d.x * d.x + d.z * d.z).toDouble())))))
                }
                clear(yaw - fovH / 2, 0.05, "card ${card.index} reach past fovH")
                clear(pitch - fovV / 2, 0.05, "card ${card.index} reach past fovV")
            } else {
                top = max(top, card.topDeg)
                bottom = min(bottom, card.bottomDeg)
                clear(max(abs(card.leftDeg), abs(card.rightDeg)) - limits.viewBudgetHDeg / 2 * (1 + SPAN_BULGE), 0.05, "card ${card.index} reach past the budget")
            }
            if (card.slot == XrUiSlot.BELOW || card.slot == XrUiSlot.DOCK || card.inRowInstead) {
                clear(nearest(centre, pose, w, h), limits.centralKeepOutDeg - 0.05, "card ${card.index} nearest angle")
            }
        }
        if ((fovH == null || fovV == null) && top > bottom) clear(top - bottom, limits.viewBudgetVDeg + 0.05, "span")
    }

    /** The probe's nearest angle from the line of sight to a face of half size [w] by [h], degrees. */
    private fun nearest(head: Pose3, panel: Pose3, w: Float, h: Float): Double {
        val forward = head.forward
        val hit = Ray3(head.position, forward).toLocal(panel)
        if (hit.direction.z < 0f) {
            val p = hit.at(-hit.origin.z / hit.direction.z)
            if (p.x in -w..w && p.y in -h..h) return 0.0
        }
        var best = 180.0
        for (i in 0..32) {
            val f = i / 32f
            val x = -w + 2 * w * f
            val y = -h + 2 * h * f
            for (pt in listOf(Vec3(x, -h, 0f), Vec3(x, h, 0f), Vec3(-w, y, 0f), Vec3(w, y, 0f))) {
                val d = (panel.transformPoint(pt) - head.position).normalized()
                best = min(best, Math.toDegrees(kotlin.math.acos((forward dot d).toDouble().coerceIn(-1.0, 1.0))))
            }
        }
        return best
    }

    @Test fun casesRegenerateOrVerify() {
        val problems = mutableListOf<String>()
        val names = HashSet<String>()
        for (c in cases) {
            val name = "${c.input}.probe-${c.suffix}.expected.jsonl"
            assertTrue("duplicate $name", names.add(name))
            val lines = listOf(scenario(c)) + run(c)
            val file = File(dir, name)
            if (write) file.writeText(lines.joinToString("\n", postfix = "\n"))
            else if (!file.isFile) problems += "missing $name: regenerate (see the KDoc)"
            else if (file.readLines() != lines) problems += "$name differs: regenerate and review the diff"
        }
        val stale = dir.listFiles { f -> f.name.contains(".probe-") && f.name.endsWith(".expected.jsonl") }!!
            .map { it.name }.filter { it !in names }
        if (stale.isNotEmpty()) problems += "not written by this test: $stale"
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    /** The cases cover both codes, both branches of the field of view and a rule turned off. */
    @Test fun theCasesCoverEachCheck() {
        val all = cases.flatMap { run(it).drop(1) }
        assertTrue(all.any { "probe.keep-out" in it })
        assertTrue(all.any { "probe.fov" in it && "\"path\":\"root\"" in it })
        assertTrue(all.any { "probe.fov" in it && "\"path\":\"root.children[" in it })
        assertTrue(cases.map { run(it).first() }.any { "fov unknown" in it })
        assertTrue(cases.map { run(it).first() }.any { "\"ok\":true" in it })
    }
}
