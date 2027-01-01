// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.HighlightFrame
import com.datamesh.xr.toolkit.solvers.EntityHighlight
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import com.datamesh.xr.toolkit.ui.xrHighlightPanel
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.render.XrUiPlacement
import com.datamesh.xr.toolkit.render.XrUiProbe
import com.datamesh.xr.toolkit.render.XrUiProbeConfig
import com.datamesh.xr.toolkit.render.XrUiProbeScene
import com.datamesh.xr.toolkit.spec.XrUiSeverity
import com.datamesh.xr.toolkit.render.XrUiPlacementConfig
import com.datamesh.xr.toolkit.render.XrUiPlacementReference
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiHighlight
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PumpLayoutTest {
    /** A wearer at 1.6 m, turned 30 degrees left and looking a little down. */
    private val eye = Pose3(Vec3(0.4f, 1.6f, -0.2f), Quat.axisAngle(Vec3.UP, 0.52f) * Quat.axisAngle(Vec3.RIGHT, -0.2f))
    private val heading = atan2(-eye.forward.x, -eye.forward.z)

    /** The angle of [p] from the eye, left-right (positive: right) and up-down (positive: up), in degrees. */
    private fun angles(p: Vec3): Pair<Double, Double> {
        val d = p - eye.position
        val yaw = Math.toDegrees((heading - atan2(-d.x, -d.z)).toDouble())
        val pitch = Math.toDegrees(atan2(d.y, hypot(d.x, d.z)).toDouble())
        return yaw to pitch
    }

    /** The corners of a pump's box at [pose], in ActivitySpace. */
    private fun corners(pose: Pose3): List<Vec3> {
        val fix = PumpLayout.fix(pose, 0L)
        val h = fix.extentM!! * 0.5f
        return listOf(-1f, 1f).flatMap { x -> listOf(-1f, 1f).flatMap { y -> listOf(-1f, 1f).map { z ->
            fix.pose!!.position + fix.pose!!.rotation.rotate(Vec3(h.x * x, h.y * y, h.z * z))
        } } }
    }

    @Test fun aLevelRowAtFullSizeOnTheHeading() {
        val poses = PumpLayout.poses(eye)
        assertEquals(3, poses.size)
        val middle = poses[1].position - eye.position
        assertEquals(PumpLayout.DistanceM, hypot(middle.x, middle.z), 1e-4f)
        assertEquals(-PumpLayout.BelowEyeM, middle.y, 1e-4f)
        assertEquals(0.0, angles(poses[1].position).first, 1e-3)
        for (p in poses) assertEquals(poses[0].position.y, p.position.y, 1e-5f)
        assertEquals(PumpLayout.SpacingM, (poses[2].position - poses[1].position).length, 1e-4f)
        assertEquals(1f, PumpLayout.Scale)
        // On its pad on the floor, for a standing wearer.
        assertEquals(PumpLayout.EyeHeightM, PumpLayout.BelowEyeM + PumpLayout.PadHeightM, 1e-4f)
    }

    @Test fun pumpsDoNotOverlapAndFaceTheWearer() {
        val poses = PumpLayout.poses(eye)
        // The turned footprint across the row is narrower than the spacing.
        val yaw = Math.toRadians(PumpLayout.YawDeg.toDouble())
        val across = PumpLayout.Extent.x * abs(kotlin.math.cos(yaw)) + PumpLayout.Extent.z * abs(kotlin.math.sin(yaw))
        assertTrue("$across", across < PumpLayout.SpacingM)
        for (p in poses) {
            // The nameplate side (+Z) is turned towards the wearer.
            val towards = p.rotation.rotate(Vec3(0f, 0f, 1f))
            val back = Vec3(eye.position.x - p.position.x, 0f, eye.position.z - p.position.z).normalized()
            assertTrue("${towards.dot(back)}", towards.dot(back) > 0.5f)   // within 60 degrees
        }
    }

    @Test fun theRowFitsTheAurasViewBudget() {
        val budget = BuiltInDeviceProfiles.XrealAura.comfort.viewBudgetHDeg!!.value
        val all = PumpLayout.poses(eye).flatMap { corners(it) }.map { angles(it) }
        val width = all.maxOf { it.first } - all.minOf { it.first }
        assertTrue("row spans $width degrees", width < budget)
    }

    @Test fun everyViewsCardsGoBelowPumpBAndInTheBudget() {
        // The renderer's slot poses, from the same eye and the pumps' fixes: the row is centred on the line of sight
        // to pump B, below it, clear of the keep-out and within the Aura's view budget.
        val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
        val poses = PumpLayout.poses(eye)
        val fixes = Pump.entries.mapIndexed { i, p -> p.id to PumpLayout.fix(poses[i], 0L) }.toMap() +
            (PumpLayout.SensorEntity to PumpLayout.sensorFix(poses[1], 0L))
        for (view in PumpViews.all) {
            val doc = XrUiDoc.parse(File("src/main/assets/$view").readText()).orThrow()
            val placement = XrUiPlacement.place(doc, limits, eye, { a -> fixes[a.entityId] }, XrUiPlacementConfig.DEFAULT, emptyList(), PumpActions.registry())
            assertTrue("$view in budget", placement.inBudget)
            assertTrue("$view clear of the keep-out", placement.clearOfKeepOut)
            if (doc.anchors.isNotEmpty()) assertEquals(view, XrUiPlacementReference.ANCHORED_ENTITY, placement.reference)
        }
        // The overview's row is below pump B: every card's top under pump B's lowest corner, seen from the eye.
        val doc = XrUiDoc.parse(File("src/main/assets/${PumpViews.Overview}").readText()).orThrow()
        val placement = XrUiPlacement.place(doc, limits, eye, { a -> fixes[a.entityId] }, XrUiPlacementConfig.DEFAULT, emptyList(), PumpActions.registry())
        val head = placement.head
        fun pitchDeg(p: Vec3): Double {
            val l = head.rotation.inverse().rotate(p - head.position)
            return Math.toDegrees(atan2(l.y, hypot(l.x, l.z)).toDouble())
        }
        val pumpBottom = corners(poses[1]).minOf { pitchDeg(it) }
        for (card in placement.cards) assertTrue("card top ${card.topDeg} vs pump $pumpBottom", card.topDeg < pumpBottom)
        // The status strip goes beside the rightmost card, level with it, at its distance: never behind the pumps.
        val card = placement.cards.maxByOrNull { it.rightDeg }!!
        val mpd = PumpLayout.statusMetresPerDp(placement)!!
        assertEquals(card.metresPerDp * PumpLayout.StatusTextScale, mpd, 1e-6f)
        val strip = PumpLayout.statusPose(placement, mpd * StripWidthDp)!!
        fun yawDeg(p: Vec3): Double {
            val l = head.rotation.inverse().rotate(p - head.position)
            return Math.toDegrees(atan2(l.x, -l.z).toDouble())
        }
        assertTrue(yawDeg(strip.position) > card.rightDeg)
        assertEquals((card.topDeg + card.bottomDeg) / 2, pitchDeg(strip.position), 1.5)   // level with it, seen a little from the side
        val stripDistance = (strip.position - head.position).length
        assertTrue("strip at $stripDistance m, card at ${card.distanceM} m", stripDistance < card.distanceM * 1.2f)
        assertTrue(stripDistance < (poses[2].position - head.position).length)
        // It faces the eye with no roll: its +X is level and its +Z points back at the eye.
        assertEquals(0f, strip.rotation.rotate(Vec3(1f, 0f, 0f)).y, 1e-5f)
        assertTrue(strip.rotation.rotate(Vec3(0f, 0f, 1f)).dot((head.position - strip.position).normalized()) > 0.9999f)
    }

    @Test fun noViewsCardCoversAPump() {
        // Every view, its cards sized as the industrial kit draws them, from the test's eye and from a level eye (as on
        // the emulator, which looks straight ahead over the pumps): every card's top is under every pump's lowest
        // corner as seen from the eye, and so is the status strip's. A view without an anchor would put its row below
        // the gaze, over the pumps from a level eye; the views anchor to pump B so their row goes below it.
        val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
        val kits = listOf(com.datamesh.xr.toolkit.kit.industrial.IndustrialKit())
        val level = Pose3(Vec3(0f, 1.6f, 0f), Quat.IDENTITY)
        for (from in listOf(eye, level)) {
            val poses = PumpLayout.poses(from)
            val fixes = Pump.entries.mapIndexed { i, p -> p.id to PumpLayout.fix(poses[i], 0L) }.toMap() +
                (PumpLayout.SensorEntity to PumpLayout.sensorFix(poses[1], 0L))
            for (view in PumpViews.all) {
                val doc = XrUiDoc.parse(File("src/main/assets/$view").readText()).orThrow()
                assertTrue("$view is anchored", doc.anchors.isNotEmpty())
                val placement = XrUiPlacement.place(doc, limits, from, { a -> fixes[a.entityId] }, XrUiPlacementConfig.DEFAULT, kits, PumpActions.registry())
                val head = placement.head
                fun pitchDeg(p: Vec3): Double {
                    val l = head.rotation.inverse().rotate(p - head.position)
                    return Math.toDegrees(atan2(l.y, hypot(l.x, l.z)).toDouble())
                }
                val pumpsBottom = poses.flatMap { corners(it) }.minOf { pitchDeg(it) }
                for (card in placement.cards) {
                    assertTrue("$view from $from: card top ${card.topDeg} over the pumps ($pumpsBottom)", card.topDeg < pumpsBottom)
                }
                val mpd = PumpLayout.statusMetresPerDp(placement) ?: continue
                val strip = PumpLayout.statusPose(placement, mpd * StripWidthDp)!!
                val stripTop = pitchDeg(strip.position) + Math.toDegrees(atan2(mpd * StripHeightDp / 2.0, (strip.position - head.position).length.toDouble()))
                assertTrue("$view: the status strip's top $stripTop over the pumps ($pumpsBottom)", stripTop < pumpsBottom)
            }
        }
    }

    @Test fun theCoverCheckPassesAt5mAndReportsAMadeUp3mLayout() {
        // The toolkit's rough cover check (XrUiPlacement.covers), from a level eye. The example always puts the pumps
        // 5 m ahead, where every view's cards clear them. In a made-up layout 3 m ahead, which the example never
        // uses, the overview's row is over pump B's lower part: the check reports it (probe.cover, a warning). The
        // cards are placed once from the head pose taken, so a wearer standing that near when it is taken would see this.
        val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
        val kits = listOf(com.datamesh.xr.toolkit.kit.industrial.IndustrialKit())
        val level = Pose3(Vec3(0f, 1.6f, 0f), Quat.IDENTITY)
        fun fixes(nearerM: Float) = PumpLayout.poses(level).mapIndexed { i, p ->
            Pump.entries[i].id to PumpLayout.fix(Pose3(p.position + Vec3(0f, 0f, nearerM), p.rotation), 0L)
        }.toMap()
        fun covers(view: String, nearerM: Float): List<String> {
            val f = fixes(nearerM)
            val doc = XrUiDoc.parse(File("src/main/assets/$view").readText()).orThrow()
            val placement = XrUiPlacement.place(doc, limits, level, { a -> f[a.entityId] }, XrUiPlacementConfig.DEFAULT, kits, PumpActions.registry())
            return placement.covers(f).covers.map { it.entityId }
        }
        for (view in PumpViews.all) assertTrue("$view at 5 m", covers(view, 0f).isEmpty())
        assertTrue(covers("views/pump-overview.json", 2f).contains(Pump.B.id))
        // The probe, given that scene, reports it as a warning: the view is still shown.
        val near = XrUiProbeScene(level, fixes(2f))
        val report = XrUiProbe(limits, XrUiProbeConfig(scene = { near }))
            .probe(XrUiDoc.parse(File("src/main/assets/${PumpViews.Overview}").readText()).orThrow(), PumpActions.registry(), kits = kits)
        val cover = report.issues.filter { it.code == "probe.cover" }
        assertTrue("$report", cover.isNotEmpty() && cover.all { it.severity == XrUiSeverity.WARNING } && report.ok)
        val far = XrUiProbeScene(level, fixes(0f))
        val clear = XrUiProbe(limits, XrUiProbeConfig(scene = { far }))
            .probe(XrUiDoc.parse(File("src/main/assets/${PumpViews.Overview}").readText()).orThrow(), PumpActions.registry(), kits = kits)
        assertTrue("$clear", clear.issues.none { it.code == "probe.cover" } && clear.notes.isEmpty())
    }

    /**
     * The corners of a [w] x [h] rectangle at [pose], seen from [from] and projected along the lines of sight onto the
     * plane of [onto] (a panel, facing the eye), in that panel's own axes: x right, y up, metres.
     */
    private fun projected(pose: Pose3, w: Float, h: Float, from: Vec3, onto: Pose3): List<Pair<Float, Float>> {
        val normal = onto.rotation.rotate(Vec3(0f, 0f, 1f))
        val inv = onto.rotation.inverse()
        return listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).map { (sx, sy) ->
            val c = pose.position + pose.rotation.rotate(Vec3(sx * w / 2, sy * h / 2, 0f))
            val dir = c - from
            val t = (onto.position - from).dot(normal) / dir.dot(normal)
            val local = inv.rotate(from + dir * t - onto.position)
            local.x to local.y
        }
    }

    @Test fun noLabelTouchesItsPumpsHighlight() {
        // Each pump's label, seen from the eye, is clear of its pump's highlight as drawn (the outline frame and the
        // widest glow round it): projected onto the highlight's panel along the lines of sight, the label is above the
        // panel's top edge by about LabelGapDeg, from several eyes and distances, and does not intersect it.
        val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
        val level = Pose3(Vec3(0f, 1.6f, 0f), Quat.IDENTITY)
        val up = Pose3(Vec3(0f, 1.6f, 0f), Quat.axisAngle(Vec3.RIGHT, 0.25f))
        for (from in listOf(eye, level, up)) for (nearer in listOf(0f, 1f, 2f)) {
            val ahead = (PumpLayout.poses(from)[1].position - from.position).let { Vec3(it.x, 0f, it.z).normalized() }
            for ((i, p0) in PumpLayout.poses(from).withIndex()) {
                val pose = Pose3(p0.position - ahead * nearer, p0.rotation)
                val fix = PumpLayout.fix(pose, 0L)
                val frame = HighlightFrame.of(from.position, fix)!!
                val drawn = xrHighlightPanel(frame, EntityHighlight.of(HighlightStyle.GLOW, fix))
                val l = PumpLayout.label(pose, from, limits.minTextArcmin)
                val corners = projected(l.pose, l.widthM, l.heightM, from.position, drawn.pose)
                val bottom = corners.minOf { it.second }
                val what = "pump $i from $from, ${5f - nearer} m"
                // Side by side with the frame across, so above it, not beside it.
                assertTrue(what, corners.minOf { it.first } < drawn.widthM / 2 && corners.maxOf { it.first } > -drawn.widthM / 2)
                val gapDeg = Math.toDegrees(atan2((bottom - drawn.heightM / 2).toDouble(), frame.distanceM.toDouble()))
                assertTrue("$what: label bottom $gapDeg deg above the highlight's top", gapDeg >= PumpLayout.LabelGapDeg * 0.8)
                assertTrue("$what: not far above, $gapDeg deg", gapDeg <= PumpLayout.LabelGapDeg * 2)
            }
        }
    }

    @Test fun theLiveCoverWatchSeesAWearerWhoMovedAndTheDriftPlacesTheCardsAgain() {
        // The device case: the pumps and cards placed from an eye at y 0.68 (as logged on the glasses), the wearer's
        // eye later 0.3 m lower. From the latched eye the overview is clear of the pumps (so the pre-display check,
        // which looks from there, says nothing); from the live eye a card is over pump B, which the app's live cover
        // watch reports. Placed again from the live eye (XrUiHeadDrift), about the same pumps, the row is clear again.
        val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
        val kits = listOf(com.datamesh.xr.toolkit.kit.industrial.IndustrialKit())
        val latched = Pose3(Vec3(-0.02f, 0.68f, 1.79f), Quat.axisAngle(Vec3.RIGHT, -0.1f))
        val poses = PumpLayout.poses(latched)
        val fixes = Pump.entries.mapIndexed { i, p -> p.id to PumpLayout.fix(poses[i], 0L) }.toMap() +
            (PumpLayout.SensorEntity to PumpLayout.sensorFix(poses[1], 0L))
        val doc = XrUiDoc.parse(File("src/main/assets/${PumpViews.Overview}").readText()).orThrow()
        fun place(from: Pose3) = XrUiPlacement.place(doc, limits, from, { a -> fixes[a.entityId] }, XrUiPlacementConfig.DEFAULT, kits, PumpActions.registry())
        val p = place(latched)
        assertTrue(p.covers(fixes).covers.isEmpty())
        val live = Pose3(latched.position + Vec3(0f, -0.3f, 0f), latched.rotation)
        val seen = p.covers(fixes, com.datamesh.xr.toolkit.render.XrUiCoverConfig.DEFAULT, live.position)
        assertTrue("$seen", seen.covers.any { it.entityId == Pump.B.id })
        val drift = com.datamesh.xr.toolkit.render.XrUiHeadDrift()
        assertEquals(null, drift.update(latched, live, true, 0L, busy = false))
        val again = drift.update(latched, live, true, 2_000L, busy = false)!!
        assertTrue(place(again).covers(fixes, com.datamesh.xr.toolkit.render.XrUiCoverConfig.DEFAULT, live.position).covers.isEmpty())
    }

    @Test fun pumpBIsOutlinedFromItsFix() {
        val b = PumpLayout.fix(PumpLayout.poses(eye)[1], 0L)
        assertEquals(FixConfidence.LOCKED, b.confidence)
        val frame = HighlightFrame.of(eye.position, b)!!
        // The frame is in front of the pump, nearer the eye than the box's centre, and wider than it is tall.
        assertTrue((frame.pose.position - eye.position).length < (b.pose!!.position - eye.position).length)
        assertTrue(frame.widthM > frame.heightM)
        assertEquals(HighlightStyle.OUTLINE, highlightStyle(XrUiHighlight.OUTLINE))
        assertEquals(HighlightStyle.NONE, highlightStyle(XrUiHighlight.NONE))
    }

    @Test fun theEmulatorEyeIsInFrontOfThePanel() {
        val panel = Pose3(Vec3(0f, 1.5f, -1.5f), Quat.IDENTITY)
        val e = PumpLayout.eyeFromPanel(panel, 2f)
        assertEquals(1.1f, e.position.z - panel.position.z, 1e-4f)
        assertTrue(e.forward.z < -0.99f)
    }
}
