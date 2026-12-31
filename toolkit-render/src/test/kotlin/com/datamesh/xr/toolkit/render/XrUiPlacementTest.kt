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
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfile
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiLayout
import com.datamesh.xr.toolkit.spec.XrUiSlot
import com.datamesh.xr.toolkit.spec.XrUiValidator
import kotlin.math.PI
import kotlin.math.abs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The slot poses (docs/render.md, "Slot poses"): invariants per slot and profile, not golden numbers, so they hold
 * when the layout estimate's constants change. Pure JVM.
 */
class XrUiPlacementTest {
    private val eye = Vec3(0f, 1.6f, 0f)

    /** A head at [eye], turned [yawDeg] to the left and looking [pitchDeg] up. */
    private fun head(yawDeg: Float = 0f, pitchDeg: Float = 0f): Pose3 =
        Pose3(eye, Quat.axisAngle(Vec3.UP, rad(yawDeg)) * Quat.axisAngle(Vec3.RIGHT, rad(pitchDeg)))

    private fun rad(d: Float) = (d * PI / 180).toFloat()

    private fun limits(rule: RuleProfile, device: DeviceProfile?): LayoutLimits = LayoutLimits.of(rule, device).orThrow()

    private fun doc(json: String): XrUiDoc = XrUiDoc.parse(json).doc!!

    private fun view(cards: String, anchors: String = "") = doc(
        """{"schema": "datamesh-xr-ui/1.0", "id": "t", ${if (anchors.isEmpty()) "" else "\"anchors\": [$anchors],"}
           "root": {"type": "column", "children": [$cards]}}""",
    )

    private fun card(slot: String, label: String = "Go", anchor: String? = null) =
        """{"type": "card", "slot": "$slot"${anchor?.let { ", \"anchor\": \"$it\"" } ?: ""}, "children": [
             {"type": "text", "role": "title", "text": "$slot card"},
             {"type": "button", "label": "$label", "action": "view.sensor"}]}"""

    /** A fix of an entity at [pose], [sizeM] across. */
    private fun fix(pose: Pose3, sizeM: Float) = EntityFix(pose, Vec3(sizeM, sizeM, sizeM), FixConfidence.LOCKED, 0L)

    /** The pump's entity: 1.6 m ahead of the eye and 0.5 m below it, 50 cm across. */
    private val pump = fix(Pose3(eye + Vec3(0f, -0.5f, -1.6f)), 0.5f)

    private val devices: List<DeviceProfile?> =
        listOf(BuiltInDeviceProfiles.XrealAura, BuiltInDeviceProfiles.GenericAndroidXr, BuiltInDeviceProfiles.GalaxyXr, null)

    private fun validator(limits: LayoutLimits) =
        XrUiValidator(limits, Pump.actions().ids.associateWith { Pump.actions().consequenceOf(it)!! },
            Pump.actions().ids.mapNotNull { id -> Pump.actions().nameOf(id)?.let { id to it } }.toMap(), { Pump.data().has(it) }, audit = true)

    /** The angle between the eye's lines to the points (-x, -y) and (x, y) of a card at [pose], degrees. */
    private fun subtended(pose: Pose3, x: Float, y: Float): Double {
        val a = (pose.transformPoint(Vec3(-x, -y, 0f)) - eye).normalized()
        val b = (pose.transformPoint(Vec3(x, y, 0f)) - eye).normalized()
        return Math.toDegrees(kotlin.math.acos((a dot b).toDouble().coerceIn(-1.0, 1.0)))
    }

    /** Every invariant one placement must keep. */
    private fun assertSound(p: XrUiPlacement, limits: LayoutLimits, what: String) {
        val range = limits.panelDistanceM
        val inView = p.cards.filter { it.inView }
        for (c in p.cards) {
            val pose = c.pose ?: continue
            assertTrue("$what: $c distance in ${range}", c.distanceM.toDouble() in range.start - 1e-4..range.endInclusive + 1e-4)
            assertEquals("$what: $c distance", c.distanceM, pose.position.distanceTo(eye), 1e-3f)
            // Faces the eye: its +Z points at it (a beside-anchor card turns about +Y only).
            val face = pose.rotation.rotate(Vec3(0f, 0f, 1f))
            val toEye = (eye - pose.position).let { if (c.slot == XrUiSlot.BESIDE_ANCHOR) Vec3(it.x, 0f, it.z) else it }.normalized()
            val faceIn = if (c.slot == XrUiSlot.BESIDE_ANCHOR) Vec3(face.x, 0f, face.z).normalized() else face
            assertEquals("$what: $c faces the eye", 1f, faceIn dot toEye, 1e-3f)
            // No roll: its +X stays level.
            assertEquals("$what: $c level", 0f, pose.rotation.rotate(Vec3.RIGHT).y, 1e-3f)
            // As large in view as the estimate says, and no larger.
            val estW = c.sizeDp.width * XrUiLayout.DEG_PER_DP
            val estH = c.sizeDp.height * XrUiLayout.DEG_PER_DP
            assertTrue("$what: $c no wider than its estimate", subtended(pose, c.widthM / 2, 0f) <= estW + 1e-3)
            assertTrue("$what: $c no taller than its estimate", subtended(pose, 0f, c.heightM / 2) <= estH + 1e-3)
            assertEquals("$what: $c metres per dp", c.widthM / c.sizeDp.width.toFloat(), c.metresPerDp, 1e-6f)
        }
        for (i in inView.indices) for (j in i + 1 until inView.size) {
            val a = inView[i]; val b = inView[j]
            val overlap = a.leftDeg < b.rightDeg && b.leftDeg < a.rightDeg && a.bottomDeg < b.topDeg && b.bottomDeg < a.topDeg
            assertFalse("$what: $a overlaps $b", overlap)
        }
        for (c in p.cards) if (c.slot == XrUiSlot.BELOW || c.slot == XrUiSlot.DOCK) {
            assertTrue("$what: $c out of the keep-out", c.nearestToCentreDeg >= limits.centralKeepOutDeg - 1e-3)
            // The validator's model: the top edge's middle at or under the band's top (a flat card's corners come nearer
            // the horizon).
            val top = (c.pose!!.transformPoint(Vec3(0f, c.heightM / 2, 0f)) - eye).normalized()
            val topDeg = Math.toDegrees(kotlin.math.asin(top.y.toDouble()))
            assertTrue("$what: $c top at or under the band's top ($topDeg)", topDeg <= -limits.belowBandDeg.start + 1e-2)
        }
    }

    @Test fun thePumpViewsFitUnderEveryBuiltInDevice() {
        for (device in devices) for (name in Pump.views) for (h in listOf(head(), head(70f, -20f), head(-140f, 15f))) {
            val limits = limits(RuleProfiles.IndustrialGlasses, device)
            val d = doc(Pump.json(name))
            val what = "$name on ${device?.id ?: "no device"}"
            val report = validator(limits).validate(d)
            assertTrue("$what passes the validator: ${report.errors}", report.ok)
            // The pump stands on the floor ahead of the wearer's heading, wherever the head looks.
            val heading = Pose3(eye, SlotPlacer.heading(h).rotation)
            val entity = fix(heading.compose(Pose3(Vec3(0f, -0.5f, -1.6f))), 0.25f)
            val p = XrUiPlacement.place(d, limits, h, { entity }, XrUiPlacementConfig.DEFAULT, emptyList(), Pump.actions())
            assertSound(p, limits, what)
            assertTrue("$what: in budget, $p", p.inBudget)
            assertTrue("$what: clear of the keep-out, $p", p.clearOfKeepOut)
            assertTrue("$what: every card placed", p.cards.all { it.pose != null })
            // Inside the below band, which the limits keep inside the device's field of view.
            for (c in p.cards) if (c.slot == XrUiSlot.BELOW) {
                assertTrue("$what: $c above the band's bottom (${limits.belowBandDeg})", c.bottomDeg >= -limits.belowBandDeg.endInclusive - 0.2)
            }
        }
    }

    @Test fun theSpanIsTheEstimatesSpan() {
        // The validator's model: in-view cards side by side, 24 dp apart; height of the tallest.
        val limits = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura)
        val d = view(card("below") + "," + card("dock", "Back"))
        val p = XrUiPlacement.place(d, limits, head())
        val est = (p.cards.sumOf { it.sizeDp.width } + XrUiPlacement.CARDS_GAP_DP) * XrUiLayout.DEG_PER_DP
        assertEquals("$est $p", est, p.spanHDeg, est * 0.01)
        // A flat card tilted back to face the eye bulges a little at its lower corners: within 1 %.
        assertTrue("$est $p", p.spanHDeg <= est * 1.01)
        val tallest = p.cards.maxOf { it.sizeDp.height } * XrUiLayout.DEG_PER_DP
        assertEquals("$p", tallest, p.spanVDeg, tallest * 0.03)
    }

    @Test fun belowAndDockShareOneRowInDocumentOrder() {
        val limits = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura)
        val p = XrUiPlacement.place(view(card("dock", "Back") + "," + card("below") + "," + card("dock", "Home")), limits, head())
        assertSound(p, limits, "row")
        val (a, b, c) = p.cards
        assertEquals(listOf(XrUiSlot.DOCK, XrUiSlot.BELOW, XrUiSlot.DOCK), p.cards.map { it.slot })
        assertTrue(a.rightDeg < b.leftDeg && b.rightDeg < c.leftDeg)
        // Centred on the heading, below the centre of view.
        assertEquals(0.0, (a.leftDeg + c.rightDeg) / 2, 0.05)
        assertTrue(p.cards.all { it.topDeg < 0 })
        assertEquals(1.0f, a.distanceM, 1e-4f)
    }

    @Test fun theRowFollowsTheHeadingNotThePitch() {
        val limits = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura)
        val d = doc(Pump.json("pump-overview"))
        val level = XrUiPlacement.place(d, limits, head(30f)).cards.single()
        val down = XrUiPlacement.place(d, limits, head(30f, -35f)).cards.single()
        assertEquals(level.pose!!.position.x, down.pose!!.position.x, 1e-3f)
        assertEquals(level.pose!!.position.y, down.pose!!.position.y, 1e-3f)
        // Turned 30 degrees left: the card is ahead-left of the eye.
        assertTrue(level.pose!!.position.x < eye.x)
        // Looking straight down still has a heading.
        val straightDown = XrUiPlacement.place(d, limits, head(0f, -90f)).cards.single()
        assertTrue(straightDown.pose!!.position.z < eye.z)
    }

    @Test fun belowIsLoweredOutOfTheKeepOut() {
        // Two cards side by side: their inner top corners come nearer the centre than their top edges' middles.
        val limits = limits(RuleProfiles.IndustrialGlasses, null)
        val p = XrUiPlacement.place(view(card("below", "First long label") + "," + card("below", "Second long label")), limits, head())
        assertSound(p, limits, "lowered")
        val nearest = p.cards.minOf { it.nearestToCentreDeg }
        assertEquals("as high as the keep-out allows: $p", limits.centralKeepOutDeg, nearest, 0.05)
        assertTrue(p.clearOfKeepOut)
    }

    @Test fun withinReachPutsTheRowAtArmsLength() {
        val limits = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura)
        val p = XrUiPlacement.place(doc(Pump.json("pump-record")), limits, head(), config = XrUiPlacementConfig(withinReach = true))
        // Every corner within reach, the card no nearer than it needs to be.
        val c = p.cards.single()
        var farthest = 0f
        for (x in listOf(-1f, 1f)) for (y in listOf(-1f, 1f)) {
            farthest = maxOf(farthest, c.pose!!.transformPoint(Vec3(x * c.widthM / 2, y * c.heightM / 2, 0f)).distanceTo(eye))
        }
        assertEquals(limits.nearReachM.toFloat(), farthest, 2e-3f)
        assertSound(p, limits, "within reach")
        // The same angles at any distance.
        val far = XrUiPlacement.place(doc(Pump.json("pump-record")), limits, head())
        assertEquals(far.spanHDeg, p.spanHDeg, 1e-3)
        // Distances outside the range are kept inside it.
        val near = XrUiPlacement.place(doc(Pump.json("pump-record")), limits, head(), config = XrUiPlacementConfig(distanceM = 0.2f))
        assertEquals(limits.panelDistanceM.start.toFloat(), near.cards.single().distanceM, 1e-4f)
    }

    @Test fun besideAnchorSitsBesideItsEntity() {
        // A wide field of view: on the Aura the sensor card fits beside this near pump on neither side.
        val limits = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.GalaxyXr)
        val d = doc(Pump.json("gauge-beside"))
        val p = XrUiPlacement.place(d, limits, head(), { pump })
        assertSound(p, limits, "sensor")
        val beside = p.cards.single { it.slot == XrUiSlot.BESIDE_ANCHOR }
                assertEquals("a1", beside.anchorId)
        // On the entity's right, past its extent, level with it, at its distance.
        val local = Pose3(eye, Quat.lookRotation(pump.pose!!.position - eye)).inverseTransformPoint(beside.pose!!.position)
        assertTrue(local.x > pump.extentM!!.x / 2)
        val elevation = { v: Vec3 -> (v - eye).normalized().y }
        assertEquals(elevation(pump.pose!!.position), elevation(beside.pose!!.position), 1e-3f)
        assertEquals(pump.pose!!.position.distanceTo(eye), beside.distanceM, 1e-3f)
        // The keep-out exempts it.
        assertTrue(beside.clearOfKeepOut)
        // The fallback of the cutaway is a card in the default slot, in the row.
        assertNotNull(p.cards.single { it.slot == XrUiSlot.BELOW }.pose)
    }

    /** The row on the heading even with an entity's fix: the beside-anchor tests below keep the row where it was. */
    private val heading = XrUiPlacementConfig(reference = XrUiPlacementReference.HEADING)

    /** The angular box of [fix]'s extent seen from [eye], in the level heading frame straight ahead: degrees. */
    private class Box(val left: Double, val right: Double, val top: Double, val bottom: Double)

    private fun box(fix: EntityFix): Box {
        val c = fix.pose!!.position; val e = fix.extentM!! * 0.5f
        var l = 90.0; var r = -90.0; var t = -90.0; var b = 90.0
        for (x in listOf(-1f, 1f)) for (y in listOf(-1f, 1f)) for (z in listOf(-1f, 1f)) {
            val d = (c + Vec3(x * e.x, y * e.y, z * e.z) - eye).normalized()
            val yaw = Math.toDegrees(kotlin.math.asin(d.x.toDouble())); val pitch = Math.toDegrees(kotlin.math.asin(d.y.toDouble()))
            l = minOf(l, yaw); r = maxOf(r, yaw); t = maxOf(t, pitch); b = minOf(b, pitch)
        }
        return Box(l, r, t, b)
    }

    /** A card's edges in the level heading frame straight ahead (the frame of [box]), degrees. */
    private fun levelEdges(c: XrUiCardPose): Box {
        var l = 90.0; var r = -90.0; var t = -90.0; var b = 90.0
        for (i in 0..16) for (e in 0 until 4) {
            val s = i / 16f - 0.5f
            val x = when (e) { 0 -> -c.widthM / 2; 1 -> c.widthM / 2; else -> s * c.widthM }
            val y = when (e) { 2 -> c.heightM / 2; 3 -> -c.heightM / 2; else -> s * c.heightM }
            val d = (c.pose!!.transformPoint(Vec3(x, y, 0f)) - eye).normalized()
            val yaw = Math.toDegrees(kotlin.math.asin(d.x.toDouble())); val pitch = Math.toDegrees(kotlin.math.asin(d.y.toDouble()))
            l = minOf(l, yaw); r = maxOf(r, yaw); t = maxOf(t, pitch); b = minOf(b, pitch)
        }
        return Box(l, r, t, b)
    }

    @Test fun theRowGoesBelowAFloorLevelEntity() {
        // The pump stands on the floor about 5 m ahead (its box from about -10 to -19 degrees, seen from a 1.6 m eye):
        // below the level heading the row would cover it.
        val pumpB = EntityFix(Pose3(eye + Vec3(0.6f, -1.2f, -5f)), Vec3(0.6f, 0.8f, 0.6f), FixConfidence.LOCKED, 0L)
        val e = box(pumpB)
        for (device in listOf(BuiltInDeviceProfiles.XrealAura, BuiltInDeviceProfiles.GenericAndroidXr, BuiltInDeviceProfiles.GalaxyXr)) {
            if (device === BuiltInDeviceProfiles.XrealAura) assertNotNull("the Aura's field of view is known", device.display.fovVDeg)
            val limits = limits(RuleProfiles.IndustrialGlasses, device)
            val d = doc(Pump.json("pump-overview"))
            val what = device.id
            val level = XrUiPlacement.place(d, limits, head(), { pumpB }, heading).cards.single()
            val l = levelEdges(level)
            assertTrue("$what: on the heading the card covers the pump, $level", l.top > e.bottom && l.bottom < e.top && l.left < e.right && e.left < l.right)

            val p = XrUiPlacement.place(d, limits, head(), { pumpB })
            assertEquals(XrUiPlacementReference.ANCHORED_ENTITY, p.reference)
            assertEquals("$what: the centre of view is the line of sight to the pump", 1f,
                p.head.forward dot (pumpB.pose!!.position - eye).normalized(), 1e-5f)
            assertSound(p, limits, what)
            assertTrue("$what: clear of the keep-out about that line, $p", p.clearOfKeepOut && p.inBudget)
            val c = p.cards.single()
            // Centred across on the pump, below it, clear of its box.
            assertEquals("$what: $c", 0.0, (c.leftDeg + c.rightDeg) / 2, 0.05)
            val b = levelEdges(c)
            assertTrue("$what: under the pump's box (${e.bottom}), $c", b.top < e.bottom)
            // Within the device's field of view about the line of sight to the pump (where it is not known, the view
            // budget is a span: inBudget above), and inside the below band.
            val fovH = device.display.fovHDeg?.value
            val fovV = device.display.fovVDeg?.value
            if (fovH != null && fovV != null) {
                assertTrue("$what: $c in $fovH degrees across", maxOf(-c.leftDeg, c.rightDeg) <= fovH / 2)
                assertTrue("$what: $c in $fovV degrees up and down", -c.bottomDeg <= fovV / 2)
            }
            assertTrue("$what: $c in the band ${limits.belowBandDeg}", -c.bottomDeg <= limits.belowBandDeg.endInclusive + 0.2)
        }
    }

    @Test fun thePumpViewsFitTheAuraAboutAFloorPump() {
        // IndustrialGlasses on the Aura, the pump on the floor 5 m ahead: every view passes the validator and the probe,
        // and every card is placed in its own slot, inside the field of view about the line of sight to the pump.
        val limits = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura)
        val pumpB = EntityFix(Pose3(eye + Vec3(0f, -1.2f, -5f)), Vec3(0.6f, 0.8f, 0.6f), FixConfidence.LOCKED, 0L)
        val fovH = BuiltInDeviceProfiles.XrealAura.display.fovHDeg!!.value
        val fovV = BuiltInDeviceProfiles.XrealAura.display.fovVDeg!!.value
        for (name in Pump.views) {
            val d = doc(Pump.json(name))
            assertTrue("$name: ${validator(limits).validate(d).errors}", validator(limits).validate(d).ok)
            val probe = XrUiProbe(limits, XrUiProbeConfig(head = Pose3(eye), entityPose = { pumpB })).probe(d, Pump.actions())
            assertTrue("$name: $probe", probe.ok && probe.issues.isEmpty())
            val p = XrUiPlacement.place(d, limits, Pose3(eye), { pumpB }, XrUiPlacementConfig.DEFAULT, emptyList(), Pump.actions())
            assertSound(p, limits, name)
            assertTrue("$name: $p", p.inBudget && p.clearOfKeepOut && p.notes.isEmpty())
            for (c in p.cards) {
                assertTrue("$name: $c", maxOf(-c.leftDeg, c.rightDeg) <= fovH / 2 && maxOf(c.topDeg, -c.bottomDeg) <= fovV / 2)
            }
        }
    }

    @Test fun withoutAnAnchoredFixTheRowStaysOnTheHeading() {
        val limits = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura)
        val floor = fix(Pose3(eye + Vec3(0f, -1.2f, -5f)), 0.6f)
        for (name in Pump.views) for (h in listOf(head(), head(70f, -20f))) {
            val d = doc(Pump.json(name))
            val none = XrUiPlacement.place(d, limits, h)
            assertEquals(XrUiPlacementReference.HEADING, none.reference)
            // A lost fix, the heading with a fix (for the views whose cards all stay in the row: a beside-anchor card
            // with a fix leaves it) and a view without anchors (pump-record, pump-note) place the row as before.
            val lost = XrUiPlacement.place(d, limits, h, { EntityFix.lost(0L) })
            val rowOnly = none.cards.none { it.slot == XrUiSlot.BESIDE_ANCHOR }
            val pinned = XrUiPlacement.place(d, limits, h, { floor }, heading)
            assertEquals(XrUiPlacementReference.HEADING, pinned.reference)
            for (other in if (rowOnly) listOf(pinned, lost) else listOf(lost)) {
                assertEquals(XrUiPlacementReference.HEADING, other.reference)
                assertEquals(none.head, other.head)
                for ((a, b) in none.cards.zip(other.cards)) if (a.slot == XrUiSlot.BELOW || a.slot == XrUiSlot.DOCK) {
                    assertEquals("$name: $a", a.pose, b.pose)
                }
            }
            if (d.anchors.isEmpty()) {
                val unanchored = XrUiPlacement.place(d, limits, h, { floor })
                assertEquals(XrUiPlacementReference.HEADING, unanchored.reference)
                assertEquals(none.cards.map { it.pose }, unanchored.cards.map { it.pose })
            }
        }
        // An entity nearly straight below the eye is no centre of view: the heading stands in.
        val under = fix(Pose3(eye + Vec3(0f, -1.5f, -0.1f)), 0.3f)
        assertEquals(XrUiPlacementReference.HEADING, XrUiPlacement.place(doc(Pump.json("pump-overview")), limits, head(), { under }).reference)
    }

    @Test fun aBesideCardThatFitsOnNeitherSideGoesInTheRow() {
        // On the Aura (61.4 degrees across) the sensor card is too wide for either side of a pump 1.6 m away.
        val limits = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura)
        for (reference in XrUiPlacementReference.values()) {
            val p = XrUiPlacement.place(doc(Pump.json("gauge-beside")), limits, head(), { pump }, XrUiPlacementConfig(reference = reference))
            val what = "$reference: $p"
            val beside = p.cards.single { it.slot == XrUiSlot.BESIDE_ANCHOR }
            assertTrue(what, beside.inRowInstead)
            assertEquals(what, 1, p.notes.size)
            assertTrue(what, "card 1 (beside-anchor, anchor a1) fits on neither side" in p.notes.single())
            // In the row as a below card: under the keep-out, which no longer exempts it, beside the other card.
            assertTrue(what, beside.clearOfKeepOut && beside.nearestToCentreDeg >= limits.centralKeepOutDeg - 1e-3)
            val below = p.cards.single { it.slot == XrUiSlot.BELOW }
            assertEquals(what, below.pose!!.position.y, beside.pose!!.position.y, 1e-3f)
            assertTrue(what, below.rightDeg < beside.leftDeg)
            assertSound(p, limits, what)
            assertTrue(what, p.inBudget)
            // Inside the field of view about the centre of view.
            val fovH = BuiltInDeviceProfiles.XrealAura.display.fovHDeg!!.value
            for (c in p.cards) assertTrue("$what: $c", maxOf(-c.leftDeg, c.rightDeg) <= fovH / 2)
        }
        // A card that fits keeps its side and says nothing.
        val far = fix(Pose3(eye + Vec3(0f, -0.5f, -3f)), 0.3f)
        val p = XrUiPlacement.place(doc(Pump.json("gauge-beside")), limits, head(), { far })
        assertFalse("$p", p.cards.single { it.slot == XrUiSlot.BESIDE_ANCHOR }.inRowInstead)
        assertTrue("$p", p.notes.isEmpty())
    }

    @Test fun theBesideLimitsComeFromTheFieldOfView() {
        // Half the field of view less the 1 degree margin where the device gives it, half the view budget where not.
        val aura = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).besideAnchorConfig()
        assertEquals(61.4f / 2 - 1, aura.maxYawFromGazeDeg, 1e-4f)
        assertEquals(40.7f / 2 - 1, aura.maxPitchFromGazeDeg, 1e-4f)
        val none = limits(RuleProfiles.IndustrialGlasses, null)
        assertEquals((none.viewBudgetHDeg / 2).toFloat(), none.besideAnchorConfig().maxYawFromGazeDeg, 1e-4f)
        assertEquals((none.viewBudgetVDeg / 2).toFloat(), none.besideAnchorConfig().maxPitchFromGazeDeg, 1e-4f)
    }

    @Test fun besideAnchorTakesTheLeftWhenTheRightLeavesTheBudget() {
        val limits = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura)
        // An entity to the right of the row's right edge: a card on its right would widen the view past 55 degrees.
        val right = fix(Pose3(eye + SlotPlacer.direction(27.0, 0.0) * 1.5f), 0.02f)
        val p = XrUiPlacement.place(doc(Pump.json("gauge-beside")), limits, head(), { right }, heading)
        assertFalse("$p", p.cards.single { it.slot == XrUiSlot.BESIDE_ANCHOR }.inRowInstead)
        val beside = p.cards.single { it.slot == XrUiSlot.BESIDE_ANCHOR }
        val local = Pose3(eye, Quat.lookRotation(right.pose!!.position - eye)).inverseTransformPoint(beside.pose!!.position)
        assertTrue("left of the entity: $p", local.x < 0f)
        assertSound(p, limits, "left")
        assertTrue("$p", p.inBudget)
    }

    @Test fun besideAnchorAvoidsTheRow() {
        val limits = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura)
        // An entity just left of the row's middle, at its height (12 degrees down, where its card still fits within the
        // field of view): its right side is where the row is, so the row moves aside.
        val low = fix(Pose3(eye + SlotPlacer.direction(-12.0, -12.0) * 1.0f), 0.02f)
        val p = XrUiPlacement.place(doc(Pump.json("gauge-beside")), limits, head(), { low }, heading)
        val beside = p.cards.single { it.slot == XrUiSlot.BESIDE_ANCHOR }
        val below = p.cards.single { it.slot == XrUiSlot.BELOW }
        assertFalse("$p", beside.inRowInstead)
        val alone = XrUiPlacement.place(doc(Pump.json("gauge-beside")), limits, head(), config = heading).cards.single { it.slot == XrUiSlot.BELOW }
        assertTrue("the row moved: $p", abs((below.leftDeg + below.rightDeg) / 2 - (alone.leftDeg + alone.rightDeg) / 2) > 1.0)
        assertSound(p, limits, "avoids the row")
    }

    @Test fun besideAnchorWithoutAnEntityGoesInTheRowAsABelowCard() {
        val limits = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura)
        for (fix in listOf<EntityFix?>(null, EntityFix.lost(0L))) {
            val p = XrUiPlacement.place(doc(Pump.json("gauge-beside")), limits, head(), { fix })
            val beside = p.cards.single { it.slot == XrUiSlot.BESIDE_ANCHOR }
            val below = p.cards.single { it.slot == XrUiSlot.BELOW }
            // In the band beside the row's other card (document order), level with it, the keep-out applied: as when
            // it fits beside its entity on neither side.
            assertTrue("$p", beside.inRowInstead)
            assertEquals("$p", below.pose!!.position.y, beside.pose!!.position.y, 1e-3f)
            assertTrue("$p", below.rightDeg < beside.leftDeg)
            assertTrue("$p", beside.nearestToCentreDeg >= limits.centralKeepOutDeg - 1e-3)
            assertTrue("$p", "its entity is not found" in p.notes.single())
            assertSound(p, limits, "no entity")
            assertTrue(p.inBudget)
        }
    }

    @Test fun aSingleEntityKeepsItsCardBesideIt() {
        // One gauge 2.5 m ahead, 20 cm across: on the Aura its card fits on its right, inside the field of view.
        val limits = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura)
        val gauge = fix(Pose3(eye + Vec3(0f, -0.4f, -2.5f)), 0.2f)
        val p = XrUiPlacement.place(doc(Pump.json("gauge-beside")), limits, head(), { gauge })
        val beside = p.cards.single { it.slot == XrUiSlot.BESIDE_ANCHOR }
        assertFalse("$p", beside.inRowInstead)
        assertTrue("$p", p.notes.isEmpty())
        val local = Pose3(eye, Quat.lookRotation(gauge.pose!!.position - eye)).inverseTransformPoint(beside.pose!!.position)
        assertTrue("on its right: $p", local.x > 0.1f)
        val fovH = BuiltInDeviceProfiles.XrealAura.display.fovHDeg!!.value
        for (c in p.cards) assertTrue("$p", maxOf(-c.leftDeg, c.rightDeg) <= fovH / 2)
        assertSound(p, limits, "gauge")
    }

    @Test fun besideAnchorDistanceStaysInRange() {
        val limits = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura)
        val near = fix(Pose3(eye + Vec3(0f, -0.2f, -0.3f)), 0.05f)
        val far = fix(Pose3(eye + Vec3(0f, 0f, -6f)), 0.3f)
        for (e in listOf(near, far)) {
            val p = XrUiPlacement.place(doc(Pump.json("gauge-beside")), limits, head(), { e })
            assertSound(p, limits, "entity at ${e.pose!!.position}")
        }
    }

    @Test fun handCardsFollowTheHand() {
        val limits = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura)
        val p = XrUiPlacement.place(view(card("below") + "," + card("hand", "Menu")), limits, head())
        val hand = p.cards[1]
        assertNull(hand.pose)
        assertFalse(hand.inView)
        assertTrue(hand.clearOfKeepOut)
        // Not in the span: the span is the below card's alone.
        val alone = XrUiPlacement.place(view(card("below")), limits, head())
        assertEquals(alone.spanHDeg, p.spanHDeg, 1e-6)
    }

    @Test fun worldCardsOnlyWhereAllowed() {
        val industrial = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura)
        assertNull(XrUiPlacement.place(view(card("world")), industrial, head()).cards.single().pose)
        val immersive = limits(RuleProfiles.ImmersiveVR, BuiltInDeviceProfiles.GalaxyXr)
        val p = XrUiPlacement.place(view(card("world") + "," + card("below")), immersive, head())
        assertSound(p, immersive, "world")
        val world = p.cards[0]
        assertNotNull(world.pose)
        assertFalse(world.inView)
        // Above the keep-out, ahead, at the world distance.
        assertTrue(world.bottomDeg >= immersive.centralKeepOutDeg - 0.05)
        assertEquals(1.5f, world.distanceM, 1e-4f)
        assertEquals(0.0, (world.leftDeg + world.rightDeg) / 2, 0.05)
    }

    @Test fun anOverBudgetViewIsReported() {
        val limits = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.GenericAndroidXr)
        val many = (1..4).joinToString(",") { card("below", "A long label number $it") }
        val p = XrUiPlacement.place(view(many), limits, head())
        assertFalse(p.inBudget)
        assertFalse(validator(limits).validate(view(many)).ok)
    }

    @Test fun theHeadIsTakenOnceInFullSpace() {
        val latch = XrUiHeadLatch()
        assertNull(latch.offer(head(), fullSpace = false))
        assertNull(latch.offer(null, fullSpace = true))
        val first = head(10f)
        assertSame(first, latch.offer(first, fullSpace = true))
        assertSame(first, latch.offer(head(80f), fullSpace = true))
        assertSame(first, latch.offer(null, fullSpace = false))
        latch.reset()
        assertNull(latch.head)
        val again = head(-30f)
        assertSame(again, latch.offer(again, fullSpace = true))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun theHostPlacesItsCurrentView() = runTest {
        val limits = limits(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura)
        val worker = StandardTestDispatcher(testScheduler)
        val plain = XrUiHost(Pump.actions(), Pump.data(), this, worker = worker)
        plain.submit(Pump.json("pump-overview")).join()
        assertNull("no limits", plain.placement(head()))
        val host = XrUiHost(Pump.actions(), Pump.data(), this, limits = limits, worker = worker)
        assertNull("nothing shown", host.placement(head()))
        host.submit(Pump.json("gauge-beside")).join()
        val p = host.placement(head(), { pump })!!
        assertEquals(listOf(XrUiSlot.BELOW, XrUiSlot.BESIDE_ANCHOR), p.cards.map { it.slot })
        assertTrue(abs(p.spanHDeg) > 0)
    }
}
