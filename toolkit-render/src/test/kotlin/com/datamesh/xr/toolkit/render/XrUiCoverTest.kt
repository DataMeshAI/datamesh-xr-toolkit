// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiRules
import com.datamesh.xr.toolkit.spec.XrUiSeverity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cover check: [XrUiPlacement.covers], the probe's `probe.cover` with a scene, and the pre-display check's scene. */
class XrUiCoverTest {
    private val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
    private val head = HeadPose.DEFAULT

    private fun doc(name: String) = XrUiDoc.parse(Pump.json(name)).orThrow()

    /** Pump B [distanceM] ahead of [head], as in the pump example's layout. */
    private fun pumpB(distanceM: Float, confidence: FixConfidence = FixConfidence.LOCKED) = EntityFix(
        Pose3(head.position + Vec3(0f, -1.17f, -distanceM), Quat.axisAngle(Vec3.UP, Math.toRadians(-35.0).toFloat())),
        Vec3(1.3f, 0.86f, 0.75f), confidence, 0L,
    )

    @Test fun coversIsPureAndOrdered() {
        val fixes = mapOf("pump-b" to pumpB(3f), "pump-a" to pumpB(3f))
        val p = XrUiPlacement.place(doc("pump-overview"), limits, head, { fixes[it.entityId] })
        val r = p.covers(fixes)
        assertEquals(listOf("pump-a", "pump-b"), r.covers.map { it.entityId })
        assertTrue(r.covers.all { it.cardIndex == 0 && it.overlapHDeg > 0.05 && it.overlapVDeg > 0.05 })
        assertTrue(r.notes.isEmpty())
        // From 5 m the anchored row is below the pump; nothing is reported.
        val far = mapOf("pump-b" to pumpB(5f))
        assertTrue(XrUiPlacement.place(doc("pump-overview"), limits, head, { far[it.entityId] }).covers(far).covers.isEmpty())
    }

    @Test fun theMarginDependsOnTheConfidence() {
        for ((confidence, covers) in listOf(FixConfidence.LOCKED to false, FixConfidence.APPROXIMATE to true)) {
            val fixes = mapOf("pump-b" to pumpB(4.5f, confidence))
            val p = XrUiPlacement.place(doc("pump-overview"), limits, head, { fixes[it.entityId] })
            assertEquals("$confidence", covers, p.covers(fixes).covers.isNotEmpty())
        }
        // Wider margins report it too.
        val fixes = mapOf("pump-b" to pumpB(4.5f))
        val p = XrUiPlacement.place(doc("pump-overview"), limits, head, { fixes[it.entityId] })
        assertTrue(p.covers(fixes, XrUiCoverConfig(lockedMarginDeg = 2.0)).covers.isNotEmpty())
    }

    @Test fun withoutASceneNothingIsCheckedAndTheReportSaysSo() {
        val r = XrUiProbe(limits).probe(doc("pump-record-unanchored"), Pump.actions())
        assertTrue(r.issues.none { it.code == "probe.cover" })
        assertTrue("$r", "no scene: cover not checked" in r.notes)
    }

    @Test fun aSceneIsPlacedFromItsHeadAndItsFixesAreTheAnchors() {
        // The probe's own head and entityPose are left at their defaults: the scene's head and fixes are used.
        val turned = Pose3(head.position, Quat.axisAngle(Vec3.UP, Math.toRadians(90.0).toFloat()))
        val ahead = EntityFix(Pose3(turned.position + turned.rotation.rotate(Vec3(0f, -1.17f, -3f))), Vec3(1.3f, 0.86f, 0.75f), FixConfidence.LOCKED, 0L)
        val scene = XrUiProbeScene(turned, mapOf("pump-b" to ahead))
        val r = XrUiProbe(limits, XrUiProbeConfig(scene = { scene })).probe(doc("pump-overview"), Pump.actions())
        val covers = r.issues.filter { it.code == "probe.cover" }
        assertEquals("$r", 1, covers.size)
        assertEquals(XrUiSeverity.WARNING, covers[0].severity)
        assertTrue(covers[0].message, "rough check" in covers[0].message && "pump-b" in covers[0].message)
        assertTrue(r.ok)
        // The unanchored record card, from a level eye with the pumps 5 m ahead: its row is over them.
        val pumps = XrUiProbeScene(head, mapOf("pump-b" to pumpB(5f)))
        val record = XrUiProbe(limits, XrUiProbeConfig(scene = { pumps })).probe(doc("pump-record-unanchored"), Pump.actions())
        assertEquals("$record", listOf("probe.cover"), record.issues.map { it.code })
    }

    @Test fun placeUsesTheSceneAsProbeDoes() {
        val turned = Pose3(head.position, Quat.axisAngle(Vec3.UP, Math.toRadians(90.0).toFloat()))
        val scene = XrUiProbeScene(turned, emptyMap())
        val withScene = XrUiProbe(limits, XrUiProbeConfig(scene = { scene })).place(doc("pump-overview"), Pump.actions())
        val without = XrUiProbe(limits, XrUiProbeConfig(head = turned)).place(doc("pump-overview"), Pump.actions())
        assertEquals(without.map { it.centre }, withScene.map { it.centre })
    }

    @Test fun lostEntitiesAndWorldCardsAreNotes() {
        val scene = XrUiProbeScene(head, mapOf("x" to EntityFix.lost(0L)))
        val r = XrUiProbe(limits, XrUiProbeConfig(scene = { scene })).probe(doc("slots"), Pump.actions())
        assertEquals(listOf("entity x lost: not checked", "world cards: cover not checked"), r.notes)
    }

    @Test fun thePreDisplayCheckReadsTheSceneOnce() {
        val scope = CoroutineScope(Job())
        try {
            val host = XrUiHost(Pump.actions(), Pump.data(), scope, limits)
            var reads = 0
            val scene = XrUiProbeScene(head, mapOf("pump-b" to pumpB(5f)))
            val check = XrUiPreDisplayCheck(audit = true, probe = XrUiProbeConfig(scene = { reads++; scene }))
            val issues = check.check(doc("pump-record-unanchored"), host)
            assertEquals(1, reads)
            // The validator is told the scene has entities, and the probe checks the cards against them.
            assertTrue("$issues", issues.any { it.code == XrUiRules.ANCHOR_001 && it.severity == XrUiSeverity.WARNING })
            assertTrue("$issues", issues.any { it.code == "probe.cover" })
            assertTrue(check.last!!.ok)
            // A scene whose fixes are all lost has no entities to anchor to.
            val lost = XrUiPreDisplayCheck(audit = true, probe = XrUiProbeConfig(scene = { XrUiProbeScene(head, mapOf("pump-b" to EntityFix.lost(0L))) }))
            assertFalse(lost.check(doc("pump-record-unanchored"), host).any { it.code == XrUiRules.ANCHOR_001 })
            // Without a scene, as before.
            assertTrue(XrUiPreDisplayCheck(audit = true).check(doc("pump-record-unanchored"), host).none { it.code == XrUiRules.ANCHOR_001 })
        } finally {
            scope.cancel()
        }
    }
}
