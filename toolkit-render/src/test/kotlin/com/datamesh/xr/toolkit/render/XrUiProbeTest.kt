// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.DeviceProfile
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.LimitsResult
import com.datamesh.xr.toolkit.spec.RuleProfile
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.Source
import com.datamesh.xr.toolkit.spec.Sourced
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiSeverity
import com.datamesh.xr.toolkit.spec.XrUiSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XrUiProbeTest {
    private val actions = Pump.actions()
    private val allPoke = mapOf(XrUiSlot.BELOW to XrUiInput.POKE, XrUiSlot.BESIDE_ANCHOR to XrUiInput.POKE, XrUiSlot.DOCK to XrUiInput.POKE)
    private val allFar = mapOf(XrUiSlot.BELOW to XrUiInput.FAR, XrUiSlot.BESIDE_ANCHOR to XrUiInput.FAR, XrUiSlot.DOCK to XrUiInput.FAR)

    private fun limits(device: DeviceProfile?, rule: RuleProfile = RuleProfiles.IndustrialGlasses) = LayoutLimits.of(rule, device).orThrow()

    private fun doc(name: String) = XrUiDoc.parse(Pump.json(name)).orThrow()

    /** The Aura's profile without a horizontal or vertical field of view (it may gain them), for the budget fallback. */
    private val noFov = BuiltInDeviceProfiles.XrealAura.toBuilder().fovHDeg(null).fovVDeg(null).build()

    @Test fun thePumpViewsPassOnEveryDeviceWithSystemInputNotProbed() {
        for (device in BuiltInDeviceProfiles.all) for (rule in RuleProfiles.all) for (view in Pump.views) {
            val r = XrUiProbe(limits(device, rule)).probe(doc(view), actions)
            assertTrue("$view on ${device.id} under ${rule.name}: $r", r.ok && r.issues.isEmpty())
            assertTrue(r.targets.isNotEmpty())
            for (t in r.targets) {
                assertEquals(XrUiProbeOutcome.NOT_PROBED, t.outcome)
                assertEquals("system-input target: not probed", t.detail)
                assertTrue("$t", t.sizeDeg >= limits(device, rule).minTargetDeg)
            }
        }
    }

    @Test fun pokeAndFarTriggerEachPumpButtonExactlyOnceOnEveryDevice() {
        for (device in BuiltInDeviceProfiles.all) for (inputs in listOf(allPoke, allFar)) for (view in Pump.views) {
            val r = XrUiProbe(limits(device), XrUiProbeConfig(inputs = inputs)).probe(doc(view), actions)
            assertTrue("$view on ${device.id}: $r", r.ok)
            for (t in r.targets) assertEquals("$view on ${device.id}: $t", XrUiProbeOutcome.ONCE, t.outcome)
        }
    }

    @Test fun theHandMenuIsProbedByDefault() {
        val view = handView((1..3).map { "Step $it" })
        for (device in BuiltInDeviceProfiles.all) {
            val r = XrUiProbe(limits(device)).probe(view, handActions(3))
            assertTrue("${device.id}: $r", r.ok)
            assertEquals(listOf(XrUiProbeOutcome.ONCE, XrUiProbeOutcome.ONCE, XrUiProbeOutcome.ONCE), r.targets.map { it.outcome })
        }
    }

    @Test fun aHandMenuControlPastTheLastButtonIsUnreachable() {
        val r = XrUiProbe(limits(BuiltInDeviceProfiles.XrealAura)).probe(handView((1..9).map { "Step $it" }), handActions(9))
        assertEquals(XrUiProbeOutcome.UNREACHABLE, r.targets.last().outcome)
        assertTrue(r.targets.dropLast(1).all { it.outcome == XrUiProbeOutcome.ONCE })
        val issue = r.issues.single()
        assertEquals("probe.reach", issue.code)
        assertEquals("root.children[0].children[8]", issue.path)
    }

    @Test fun aPanelOutOfReachIsUnreachable() {
        val config = XrUiProbeConfig(inputs = allPoke, distanceM = 0.9)
        val r = XrUiProbe(limits(BuiltInDeviceProfiles.XrealAura), config).probe(doc("pump-overview"), actions)
        assertTrue(r.targets.all { it.outcome == XrUiProbeOutcome.UNREACHABLE })
        assertTrue(r.issues.all { it.code == "probe.reach" && it.severity == XrUiSeverity.ERROR && "and the reach is" in it.message })
    }

    @Test fun anOverlappingNeighbourIsTheWrongTarget() {
        val limits = limits(BuiltInDeviceProfiles.XrealAura)
        val panel = Pose3(Vec3(0f, 1.4f, -0.5f))
        fun target(path: String, rect: RectM) =
            XrUiPlacedTarget(path, path, "view.sensor", XrUiSlot.BELOW, XrUiInput.POKE, true, false, panel, rect, -1, false)
        val a = target("a", RectM(-0.03f, -0.02f, 0.01f, 0.02f))
        val b = target("b", RectM(-0.01f, -0.02f, 0.03f, 0.02f))   // its centre (0.01, 0) is inside a too
        val r = XrUiProbe(limits).probe("overlap", listOf(a, b))
        assertEquals(XrUiProbeOutcome.ONCE, r.targets[0].outcome)
        assertEquals(XrUiProbeOutcome.WRONG_TARGET, r.targets[1].outcome)
        assertEquals("triggered a \"a\"", r.targets[1].detail)
        assertEquals(listOf("probe.wrong-target"), r.issues.map { it.code })
    }

    @Test fun aTargetTooSmallAsPlacedIsRefused() {
        val rule = RuleProfile.fromJson("""{"schema": "datamesh-xr-rules/1.0", "id": "Big", "version": 1, "extends": "IndustrialGlasses@1", "minTargetDeg": 3.0}""")
        val r = XrUiProbe(limits(BuiltInDeviceProfiles.XrealAura, rule)).probe(doc("pump-overview"), actions)
        assertTrue(r.issues.isNotEmpty())
        for (i in r.issues) {
            assertEquals("probe.size", i.code)
            assertEquals(XrUiSeverity.ERROR, i.severity)
            assertTrue(i.message, "the smallest target is 3" in i.message)
        }
    }

    @Test fun aTargetOutsideTheFieldOfViewIsRefused() {
        // Narrow but tall: the below band is not clamped, and the overview card is wider than the view.
        val narrow = BuiltInDeviceProfiles.GalaxyXr.toBuilder()
            .fovHDeg(Sourced(30.0, Source.ASSUMED)).fovVDeg(Sourced(100.0, Source.ASSUMED)).build()
        val r = XrUiProbe(limits(narrow)).probe(doc("pump-overview"), actions)
        assertTrue("$r", r.issues.isNotEmpty() && r.issues.all { it.code == "probe.fov" && "30 x 100 degree field of view" in it.message && it.path == "root" })
        // A vertical field of view of 30 degrees leaves no room for a card below the keep-out: no limits at all.
        val short = BuiltInDeviceProfiles.GalaxyXr.toBuilder().fovVDeg(Sourced(30.0, Source.ASSUMED)).build()
        assertTrue(LayoutLimits.of(RuleProfiles.IndustrialGlasses, short) is LimitsResult.Incompatible)
        assertEquals(listOf("no scene: cover not checked"), r.notes)
        // Without a horizontal and vertical field of view the view budget stands in, and the report says so: each card
        // within half the horizontal budget, all of them within the vertical one.
        val aura = XrUiProbe(limits(noFov)).probe(doc("pump-overview"), actions)
        assertEquals(listOf("fov unknown, used view budget", "no scene: cover not checked"), aura.notes)
        assertTrue("$aura", aura.issues.isEmpty())
        val slim = noFov.toBuilder().viewBudgetHDeg(Sourced(25.0, Source.ASSUMED)).build()
        val wide = XrUiProbe(limits(slim)).probe(doc("pump-sensor"), actions)
        assertTrue("$wide", wide.issues.isNotEmpty() && wide.issues.all { it.code == "probe.fov" && "view budget" in it.message })
    }

    @Test fun withoutAFieldOfViewTheVerticalBudgetIsASpan() {
        // The below band starts under the keep-out: a card there passes although it sits more than half the vertical
        // budget below the line of sight; a stack taller than the whole budget fails.
        val limits = limits(noFov)
        val short = XrUiProbe(limits).probe(doc("pump-overview"), actions)
        assertTrue("$short", short.issues.isEmpty())
        val lines = (1..18).joinToString(", ") { """{"type": "text", "text": "Step $it"}""" }
        val tall = XrUiDoc.parse("""{"schema": "datamesh-xr-ui/1.0", "id": "tall", "root": {"type": "card", "slot": "below", "children": [$lines]}}""").orThrow()
        val r = XrUiProbe(limits).probe(tall, actions)
        val fov = r.issues.single { it.code == "probe.fov" }
        assertEquals("root", fov.path)
        assertTrue(fov.message, "span" in fov.message && "view budget is ${limits.viewBudgetVDeg.toInt()}" in fov.message)
    }

    @Test fun aPanelPlacedInTheKeepOutIsRefused() {
        val r = XrUiProbe(limits(BuiltInDeviceProfiles.XrealAura), XrUiProbeConfig(belowTopDeg = 4.0)).probe(doc("pump-overview"), actions)
        assertTrue("$r", r.issues.isNotEmpty() && r.issues.single().let { it.code == "probe.keep-out" && it.severity == XrUiSeverity.ERROR && it.path == "root" })
        // The rule's level applies: ImmersiveVR turns V-LAYOUT-002 off.
        val vr = XrUiProbe(limits(BuiltInDeviceProfiles.MetaQuest3, RuleProfiles.ImmersiveVR), XrUiProbeConfig(belowTopDeg = 4.0))
            .probe(doc("pump-overview"), actions)
        assertTrue("$vr", vr.issues.none { it.code == "probe.keep-out" })
    }

    @Test fun withAnAnchoredEntityTheProbeChecksAboutTheLineOfSightToIt() {
        // The pump on the floor about 5 m ahead: the renderer centres the row on the line of sight to it, and the probe
        // places the cards there and checks the field of view and the keep-out about that line.
        val head = XrUiProbeConfig().head
        val pumpB = EntityFix(Pose3(head.position + Vec3(0f, -1.2f, -5f)), Vec3(0.6f, 0.8f, 0.6f), FixConfidence.LOCKED, 0L)
        val limits = limits(BuiltInDeviceProfiles.XrealAura)
        val d = doc("pump-overview")
        val config = XrUiProbeConfig(entityPose = { pumpB })
        val r = XrUiProbe(limits, config).probe(d, actions)
        assertTrue("$r", r.ok && r.issues.isEmpty())
        val placement = XrUiPlacement.place(d, limits, head, { pumpB })
        assertEquals(XrUiPlacementReference.ANCHORED_ENTITY, placement.reference)
        val panel = XrUiProbe(limits, config).place(d, actions).first { it.panel != null }.panel!!
        assertEquals(placement.cards.single().pose!!.position, panel.position)
        // The card.s bottom edge is past half the Aura.s vertical field of view below the level line: about the head,
        // the probe would refuse it.
        val fovV = BuiltInDeviceProfiles.XrealAura.display.fovVDeg!!.value
        val lowest = Math.toDegrees(kotlin.math.asin(((panel.position - head.position).normalized().y).toDouble()))
        assertTrue("$lowest", -lowest > fovV / 2 - placement.cards.single().let { (it.topDeg - it.bottomDeg) / 2 })
        // The floor-level pump (the sample's stand-in and the pump example's): every pump view passes the validator and
        // the probe about it on every device. A beside-anchor card that fits on neither side of its entity within the
        // field of view is put in the row instead: the gauge card beside a near entity on the Aura.
        for (device in BuiltInDeviceProfiles.all) for (rule in RuleProfiles.all) for (view in Pump.views) {
            val s = XrUiProbe(limits(device, rule), XrUiProbeConfig(entityPose = { pumpB })).probe(doc(view), actions)
            assertTrue("$view on ${device.id} under ${rule.name}: $s", s.ok && s.issues.isEmpty())
        }
        for (view in Pump.views) {
            val placed = XrUiPlacement.place(doc(view), limits, head, { pumpB })
            assertTrue("$view: $placed", placed.notes.isEmpty() && placed.cards.none { it.inRowInstead })
        }
        val near = EntityFix(Pose3(head.position + Vec3(0f, -0.5f, -1.6f)), Vec3(0.5f, 0.5f, 0.5f), FixConfidence.APPROXIMATE, 0L)
        val sensor = XrUiPlacement.place(doc("gauge-beside"), limits, head, { near })
        assertTrue("$sensor", sensor.cards.single { it.slot == XrUiSlot.BESIDE_ANCHOR }.inRowInstead)
        // A view that fits nowhere in the field of view is refused, never shown past it: on the heading, a beside-anchor
        // card 26 by 12.7 degrees fits neither level with the near pump 17 degrees below nor in the 9.35 degree band.
        val tall = XrUiDoc.parse("""{"schema": "datamesh-xr-ui/1.0", "id": "tall", "anchors": [{"id": "a1", "entity": "entity:pump-b"}],
            "root": {"type": "card", "slot": "beside-anchor", "anchor": "a1", "children": [
              {"type": "value", "label": "Outlet temperature", "bind": "data:pump-b.temp", "unit": "°C"},
              {"type": "text", "role": "caption", "text": "Rising for the last 30 minutes"},
              {"type": "row", "children": [{"type": "button", "label": "Sensor location", "action": "view.sensor"},
                {"type": "button", "label": "Back", "action": "view.overview"}]}]}}""").orThrow()
        val heading = XrUiProbe(limits, XrUiProbeConfig(entityPose = { near }, reference = XrUiPlacementReference.HEADING))
            .probe(tall, actions)
        assertTrue("$heading", !heading.ok && heading.issues.all { it.code == "probe.fov" })
        // HEADING keeps the level row, as without an entity.
        val level = XrUiProbe(limits, XrUiProbeConfig(entityPose = { pumpB }, reference = XrUiPlacementReference.HEADING)).place(d, actions)
        assertEquals(XrUiProbe(limits).place(d, actions).map { it.panel }, level.map { it.panel })
    }

    @Test fun theHorizontalBudgetAllowsTheBulgeOfATiltedCard() {
        // The probe checks XrUiPlacement's poses: a flat card tilted back to face the eye measures up to SPAN_BULGE wider
        // than the estimate's span, so a view just inside that is in budget, and one 2 % over is not.
        val d = doc("pump-overview")
        val span = XrUiPlacement.place(d, limits(noFov), XrUiProbeConfig().head).spanHDeg
        fun budget(deg: Double) = LayoutLimits.of(RuleProfile.fromJson("""{"schema": "datamesh-xr-rules/1.0", "id": "Narrow",
            "version": 1, "extends": "IndustrialGlasses@1", "viewBudgetHDeg": $deg}"""), noFov).orThrow()
        val inside = XrUiProbe(budget(span / (1 + SPAN_BULGE) + 0.01)).probe(d, actions)
        assertTrue("$inside", inside.issues.none { it.code == "probe.fov" })
        val over = XrUiProbe(budget(span / 1.02)).probe(d, actions)
        assertTrue("$over", over.issues.any { it.code == "probe.fov" })
    }

    @Test fun nothingRunsWhileProbing() {
        val calls = mutableListOf<XrActionCall>()
        val r = XrUiProbe(limits(BuiltInDeviceProfiles.XrealAura), XrUiProbeConfig(inputs = allPoke)).probe(doc("pump-sensor"), Pump.actions(calls))
        assertTrue(r.probed.isNotEmpty())
        assertTrue(calls.isEmpty())
    }

    private fun handView(labels: List<String>): XrUiDoc {
        val buttons = labels.mapIndexed { i, l -> """{"type": "button", "label": "$l", "action": "step.$i"}""" }.joinToString(", ")
        return XrUiDoc.parse("""{"schema": "datamesh-xr-ui/1.0", "id": "steps", "root": {"type": "column", "children": [
            {"type": "card", "slot": "hand", "children": [$buttons]},
            {"type": "card", "children": [{"type": "text", "role": "body", "text": "Pick a step"}]}]}}""").orThrow()
    }

    private fun handActions(n: Int) = XrActionRegistry().apply { for (i in 0 until n) register(XrAction("step.$i", XrUiConfirm.NONE) {}) }
}
