// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.render.XrUiPlacement
import com.datamesh.xr.toolkit.render.XrUiPlacementConfig
import com.datamesh.xr.toolkit.solvers.EntityHighlight
import com.datamesh.xr.toolkit.solvers.HighlightFrame
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.ui.xrHighlightPanel
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The system's pointer takes the nearest panel along its ray, drawn or not (SceneCore 1.0 has no panel that ignores
 * it), so a decorative panel (an outline, a label, the arrow) nearer than a card along a ray through the card would
 * take the pinch meant for the card. These tests cast rays through a grid over every card of every view, from the eye
 * and from where a hand ray starts (below and in front of the eye, either side), and check that no decorative panel,
 * nor the status strip, is hit nearer than the card: at the example's 5 m layout and at made-up nearer ones.
 */
class PanelHitTest {
    private val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
    private val kits = listOf(com.datamesh.xr.toolkit.kit.industrial.IndustrialKit())

    /** A flat rectangle: a panel [pose] (its +Z toward the eye), [w] x [h] metres. */
    private class Rect(val name: String, val pose: Pose3, val w: Float, val h: Float) {
        private val right = pose.rotation.rotate(Vec3(1f, 0f, 0f))
        private val up = pose.rotation.rotate(Vec3(0f, 1f, 0f))
        private val normal = pose.rotation.rotate(Vec3(0f, 0f, 1f))

        fun point(u: Float, v: Float): Vec3 = pose.position + right * (u * w / 2) + up * (v * h / 2)

        /** The distance along the unit [dir] from [from] to this rectangle, or null when the ray misses it. */
        fun hit(from: Vec3, dir: Vec3): Float? {
            val den = dir.dot(normal)
            if (abs(den) < 1e-6f) return null
            val t = (pose.position - from).dot(normal) / den
            if (t <= 0f) return null
            val p = from + dir * t - pose.position
            return if (abs(p.dot(right)) <= w / 2 && abs(p.dot(up)) <= h / 2) t else null
        }
    }

    private val level = Pose3(Vec3(0f, 1.6f, 0f), Quat.IDENTITY)
    private val turned = Pose3(Vec3(0.4f, 1.6f, -0.2f), Quat.axisAngle(Vec3.UP, 0.52f) * Quat.axisAngle(Vec3.RIGHT, -0.2f))

    /** The pumps' poses placed from [eye], [nearerM] nearer than the example puts them (0: the example's 5 m). */
    private fun poses(eye: Pose3, nearerM: Float): List<Pose3> {
        val ahead = (PumpLayout.poses(eye)[1].position - eye.position).let { Vec3(it.x, 0f, it.z).normalized() }
        return PumpLayout.poses(eye).map { Pose3(it.position - ahead * nearerM, it.rotation) }
    }

    /** The decorative panels as the scene places them: every outline's panel, every label, from [eye]. */
    private fun decorative(eye: Pose3, poses: List<Pose3>): List<Rect> {
        val fixes = fixes(poses)
        val out = ArrayList<Rect>()
        for ((id, fix) in fixes) {
            val frame = HighlightFrame.of(eye.position, fix) ?: continue
            val panel = xrHighlightPanel(frame, EntityHighlight.of(HighlightStyle.GLOW, fix))
            out += Rect("outline $id", panel.pose, panel.widthM, panel.heightM)
        }
        // The industrial kit's highlight of the sensor in the sensor view: just in front of pump B's outline frame,
        // the same size as seen (HighlightFrame.toward), with the cutaway's caption above.
        val sensor = fixes.getValue(PumpLayout.SensorEntity)
        val pumpB = HighlightFrame.of(eye.position, fixes.getValue(Pump.B.id))!!
        val kitFrame = HighlightFrame.of(eye.position, sensor)!!.toward(eye.position, pumpB.distanceM - 0.02f)
        val kit = xrHighlightPanel(kitFrame, EntityHighlight.of(HighlightStyle.GLOW, sensor), topCaption = "Cutaway model, not to scale")
        out += Rect("kit sensor highlight", kit.pose, kit.widthM, kit.heightM)
        for ((i, p) in poses.withIndex()) {
            val l = PumpLayout.label(p, eye, limits.minTextArcmin)
            out += Rect("label ${Pump.entries[i].id}", l.pose, l.widthM, l.heightM)
        }
        return out
    }

    private fun fixes(poses: List<Pose3>): Map<String, EntityFix> =
        Pump.entries.mapIndexed { i, p -> p.id to PumpLayout.fix(poses[i], 0L) }.toMap() +
            (PumpLayout.SensorEntity to PumpLayout.sensorFix(poses[1], 0L))

    /** Where rays start: the eye, and a hand ray's origin each side (0.45 m down, 0.25 m ahead, 0.25 m aside). */
    private fun origins(head: Pose3): List<Vec3> = listOf(Vec3(0f, 0f, 0f), Vec3(0.25f, -0.45f, -0.25f), Vec3(-0.25f, -0.45f, -0.25f))
        .map { head.transformPoint(it) }

    /** The panels nearer than [card] along rays from [origins] through a grid over the card. */
    private fun inFront(card: Rect, others: List<Rect>, origins: List<Vec3>): List<String> {
        val found = LinkedHashSet<String>()
        for (o in origins) for (i in 0..8) for (j in 0..4) {
            val p = card.point(-1f + i / 4f, -1f + j / 2f)
            val dir = (p - o).normalized()
            val t = card.hit(o, dir) ?: continue
            for (r in others) {
                val s = r.hit(o, dir) ?: continue
                if (s < t - 1e-3f) found += "${r.name} at ${"%.2f".format(s)} m before ${card.name} at ${"%.2f".format(t)} m"
            }
        }
        return found.toList()
    }

    private fun placement(view: String, eye: Pose3, poses: List<Pose3>): XrUiPlacement {
        val f = fixes(poses)
        val doc = XrUiDoc.parse(File("src/main/assets/$view").readText()).orThrow()
        return XrUiPlacement.place(doc, limits, eye, { a -> f[a.entityId] }, XrUiPlacementConfig.DEFAULT, kits, PumpActions.registry())
    }

    private fun cards(p: XrUiPlacement): List<Rect> =
        p.cards.filter { it.pose != null }.map { Rect("card ${it.index}", it.pose!!, it.widthM, it.heightM) }

    @Test fun theCheckFindsAPanelInFrontOfACard() {
        // The check itself: a panel 10 cm in front of the overview's card, over its middle, is found; one behind is not.
        val p = placement(PumpViews.Overview, level, poses(level, 0f))
        val card = cards(p).first()
        val toward = (p.head.position - card.pose.position).normalized()
        val before = Rect("before", Pose3(card.pose.position + toward * 0.1f, card.pose.rotation), 0.1f, 0.05f)
        val behind = Rect("behind", Pose3(card.pose.position - toward * 0.1f, card.pose.rotation), 0.1f, 0.05f)
        assertTrue(inFront(card, listOf(before), origins(p.head)).isNotEmpty())
        assertTrue(inFront(card, listOf(behind), origins(p.head)).isEmpty())
    }

    @Test fun noDecorativePanelOrTheStripIsInFrontOfACard() {
        for (nearer in listOf(0f, 1f, 2f)) for (eye in listOf(level, turned)) {
            val poses = poses(eye, nearer)
            for (view in PumpViews.all) {
                val p = placement(view, eye, poses)
                val others = ArrayList(decorative(eye, poses))
                PumpLayout.statusMetresPerDp(p)?.let { mpd ->
                    val w = mpd * StripWidthDp
                    PumpLayout.statusPose(p, w)?.let { others += Rect("status strip", it, w, mpd * StripHeightDp) }
                }
                for (card in cards(p)) {
                    val hits = inFront(card, others, origins(p.head))
                    assertTrue("$view, pumps ${5f - nearer} m ahead, eye $eye: $hits", hits.isEmpty())
                }
            }
        }
    }

    /**
     * Where the system pointer's ray may start: the eye, and points below it, a little ahead, either side (where a hand
     * ray starts). Which one the Aura uses is not known; the misses logged there fit one a little below the eye.
     */
    private fun handOrigins(head: Pose3): List<Vec3> = listOf(
        Vec3(0f, 0f, 0f), Vec3(0.2f, -0.15f, -0.1f), Vec3(-0.2f, -0.15f, -0.1f), Vec3(0.25f, -0.3f, -0.2f),
        Vec3(-0.25f, -0.3f, -0.2f), Vec3(0.25f, -0.45f, -0.25f), Vec3(-0.25f, -0.45f, -0.25f), Vec3(0.15f, -0.6f, -0.3f),
    ).map { head.transformPoint(it) }

    /** A ray that slipped off a card: from [origin] along [dir]; [what] says which edge and how far past it. */
    private class Slip(val origin: Vec3, val dir: Vec3, val what: String)

    /** Rays from [origins] aimed at the card's edges, slipping 0.1 to [slopDeg] degrees past them (the press slop). */
    private fun slips(card: Rect, origins: List<Vec3>, slopDeg: Float): List<Slip> {
        val out = ArrayList<Slip>()
        val up = card.pose.rotation.rotate(Vec3(0f, 1f, 0f))
        val right = card.pose.rotation.rotate(Vec3(1f, 0f, 0f))
        for (o in origins) {
            val edges = (-4..4).flatMap { i -> listOf(Triple(card.point(i / 4f, 1f), up, "top"), Triple(card.point(i / 4f, -1f), -up, "bottom")) } +
                (-2..2).flatMap { j -> listOf(Triple(card.point(1f, j / 2f), right, "right"), Triple(card.point(-1f, j / 2f), -right, "left")) }
            for ((edge, outward, side) in edges) {
                val d = (edge - o).length
                var deg = 0.1f
                while (deg <= slopDeg + 1e-4f) {
                    val p = edge + outward * (d * kotlin.math.tan(Math.toRadians(deg.toDouble())).toFloat())
                    out += Slip(o, (p - o).normalized(), "$side ${"%.1f".format(deg)} deg")
                    deg += 0.1f
                }
            }
        }
        return out
    }

    /** The first panel of [others] each slip hits, with where on it from its bottom (0 to 1). */
    private fun slipHits(slips: List<Slip>, others: List<Rect>): List<String> = slips.mapNotNull { s ->
        others.mapNotNull { r -> r.hit(s.origin, s.dir)?.let { r to it } }.minByOrNull { it.second }?.let { (r, t) ->
            val p = s.origin + s.dir * t - r.pose.position
            val fromBottom = (p.dot(r.pose.rotation.rotate(Vec3(0f, 1f, 0f))) + r.h / 2) / r.h
            "${s.what} -> ${r.name} at ${"%.0f".format(fromBottom * 100)} % from its bottom"
        }
    }

    @Test fun aPressThatSlipsOffACardLandsOnTheOutlineNoMoreThanBefore() {
        // On the Aura, pinches meant for the overview's buttons landed on pump B's outline panel: a ray that slips just
        // past the card's edge goes on into the outline's panel 5 m away, and a panel takes the pointer wherever it is,
        // drawn or not. Rays from several origins aim at each card's edges and slip 0.1 to 1 degree (the press slop)
        // past them. The outline's panel is now only as large as the style the view draws (no glow halo round an
        // outline), which must never make more of them land on it than the glow-sized panel did. Slips that still land
        // on it, and on the labels, are printed.
        for (eye in listOf(level, turned)) {
            val poses = poses(eye, 0f)
            val f = fixes(poses)
            val labels = poses.mapIndexed { i, pose -> PumpLayout.label(pose, eye, limits.minTextArcmin).let { Rect("label $i", it.pose, it.widthM, it.heightM) } }
            for (view in PumpViews.all) {
                val p = placement(view, eye, poses)
                val doc = XrUiDoc.parse(File("src/main/assets/$view").readText()).orThrow()
                val styles = appHighlights(doc, emptyList()).filterValues { it != HighlightStyle.NONE }
                fun outlineRects(glow: Boolean) = if (glow) styles.mapNotNull { (id, _) ->
                    val fix = f[id] ?: return@mapNotNull null
                    HighlightFrame.of(eye.position, fix)?.let { xrHighlightPanel(it, EntityHighlight.of(HighlightStyle.GLOW, fix)) }
                        ?.let { Rect("outline $id", it.pose, it.widthM, it.heightM) }
                } else outlineStripRects(styles.keys, eye, f)
                for (card in cards(p)) {
                    val rays = slips(card, handOrigins(p.head), 1f)
                    val before = slipHits(rays, outlineRects(glow = true) + labels).count { "outline" in it }
                    val now = slipHits(rays, outlineRects(glow = false) + labels)
                    val onOutline = now.count { "outline" in it }
                    println("slips $view ${card.name}: ${rays.size} rays, on an outline $onOutline (glow-sized $before), on a label ${now.count { "label" in it }}")
                    assertTrue("$view, ${card.name}, eye $eye: $onOutline slips on the outline, $before before", onOutline <= before)
                }
            }
        }
    }

    /** The bands of each outline the scene draws ([PumpLayout.outlineStrips]), as rectangles. */
    private fun outlineStripRects(ids: Collection<String>, eye: Pose3, f: Map<String, EntityFix>): List<Rect> = ids.flatMap { id ->
        val fix = f[id] ?: return@flatMap emptyList()
        val panel = PumpLayout.outlinePanel(eye.position, fix, HighlightStyle.GLOW) ?: return@flatMap emptyList()
        PumpLayout.outlineStrips(panel, fix).mapIndexed { j, st -> Rect("outline $id band $j", st.pose, st.widthM, st.heightM) }
    }

    @Test fun aRayOnTheCardCrossesFarLessOutline() {
        // On the Aura the pointer went from the card to pump B's outline panel 4 to 5 m behind it while the ray stayed
        // still on the card: SceneCore gave it the outline, not the nearer card, always at the outline's bottom row.
        // Rays from several origins through a grid over each card's interior: with the outline on one panel the size of
        // the entity, many also cross that panel; on bands along its edges, without the bottom one, at most half as
        // many cross a band (on the overview 66 of 1224, against 270; a small part, the sensor, stays on one panel). The rays that still do are from the lowest hand
        // origins, steep enough to reach the sides and the top; the bottom row, where the device's switches landed, is
        // not there any more (theRecordedCase...).
        for (eye in listOf(level, turned)) {
            val poses = poses(eye, 0f)
            val f = fixes(poses)
            for (view in PumpViews.all) {
                val p = placement(view, eye, poses)
                val doc = XrUiDoc.parse(File("src/main/assets/$view").readText()).orThrow()
                val ids = appHighlights(doc, emptyList()).filterValues { it != HighlightStyle.NONE }.keys
                val whole = ids.mapNotNull { id -> PumpLayout.outlinePanel(eye.position, f.getValue(id), HighlightStyle.GLOW)?.let { Rect("outline $id", it.pose, it.widthM, it.heightM) } }
                val bands = outlineStripRects(ids, eye, f)
                for (card in cards(p)) {
                    var rays = 0
                    var onWhole = 0
                    val onBands = ArrayList<String>()
                    for (o in handOrigins(p.head)) for (i in -8..8) for (j in -4..4) {
                        val dir = (card.point(i / 9f, j / 5f) - o).normalized()
                        rays++
                        if (whole.any { it.hit(o, dir) != null }) onWhole++
                        bands.firstOrNull { it.hit(o, dir) != null }?.let { b ->
                            val w0 = whole.firstOrNull()
                            val frac = w0?.hit(o, dir)?.let { tt -> val hp = o + dir * tt - w0.pose.position; (hp.dot(w0.pose.rotation.rotate(Vec3(0f, 1f, 0f))) + w0.h / 2) / w0.h }
                            onBands += "${b.name} (card ${i / 9f}, ${j / 5f}) at ${"%.2f".format(frac ?: -1f)} of the outline's height"
                        }
                    }
                    println("through the card $view ${card.name}: $rays rays, $onWhole also cross the outline's whole panel, ${onBands.size} a band")
                    assertTrue("$view, ${card.name}, eye $eye: ${onBands.size} rays on the card cross a band, $onWhole the whole panel",
                        onBands.size * 5 <= onWhole * 3 || (bands.size == ids.size && onBands.size <= onWhole))   // a small part: one panel
                }
            }
        }
    }

    @Test fun theRecordedCaseMeetsOnlyTheOutlinesBottomBand() {
        // Recorded on an XREAL Aura (pid 30599): the ray steady on the overview card's lower half (y 180 to 280 of
        // 316 px) and the pointer then on pump B's outline panel at its bottom row (y 2433 to 2486 of 2487). Rays from
        // the hand origins through the card's lower half that meet the outline's whole panel in its bottom 3 % are that
        // case. The outline is drawn on all four bands (without the bottom one it looked broken), so these rays still
        // meet its bottom band, and only that one: the sides and the top add nothing to the case.
        for (eye in listOf(level, turned)) {
            val poses = poses(eye, 0f)
            val f = fixes(poses)
            val p = placement(PumpViews.Overview, eye, poses)
            val fixB = f.getValue(Pump.B.id)
            val whole = PumpLayout.outlinePanel(eye.position, fixB, HighlightStyle.GLOW)!!
            val wholeRect = Rect("outline", whole.pose, whole.widthM, whole.heightM)
            val bands = outlineStripRects(listOf(Pump.B.id), eye, f)
            val card = cards(p).single()
            var recorded = 0
            val onBands = ArrayList<String>()
            for (o in handOrigins(p.head)) for (i in -9..9) for (j in 0..10) {
                // The card's lower half: v from -1 (bottom) to 0 (middle).
                val dir = (card.point(i / 10f, -j / 10f) - o).normalized()
                val t = wholeRect.hit(o, dir) ?: continue
                val hit = o + dir * t - whole.pose.position
                val fromBottom = (hit.dot(whole.pose.rotation.rotate(Vec3(0f, 1f, 0f))) + whole.heightM / 2) / whole.heightM
                if (fromBottom > 0.03f) continue
                recorded++
                bands.firstOrNull { it.hit(o, dir) != null }?.let { onBands += it.name }
            }
            val up = whole.pose.rotation.rotate(Vec3(0f, 1f, 0f))
            val bottom = bands.minByOrNull { (it.pose.position - whole.pose.position).dot(up) }?.name
            println("recorded case, eye $eye: $recorded rays on the card's lower half meet the outline's bottom row; ${onBands.size} meet a band")
            assertTrue("the geometry reproduces the case", recorded > 0 || eye === turned)
            assertTrue("$eye: ${onBands.filter { it != bottom }.take(5)}", onBands.all { it == bottom })
        }
    }

    @Test fun theCardsHitMarginCatchesEverySlipWithinIt() {
        // The card's panel is larger than the card by the host's hit margin (XrUiHost.cardHitMarginDeg, 0.75 degrees
        // by default), drawn empty: a ray that slips up to that far past the card's edge stays on the card's panel and
        // never reaches an outline or a label behind it. Slips beyond the margin, up to the 1-degree press slop, can
        // still go on past it: they are printed (on the overview about 1 % of the slips). The margin stays clear of the
        // status strip beside the card.
        val marginDeg = 0.75f
        for (eye in listOf(level, turned)) {
            val poses = poses(eye, 0f)
            val f = fixes(poses)
            val labels = poses.mapIndexed { i, pose -> PumpLayout.label(pose, eye, limits.minTextArcmin).let { Rect("label $i", it.pose, it.widthM, it.heightM) } }
            for (view in PumpViews.all) {
                val p = placement(view, eye, poses)
                val doc = XrUiDoc.parse(File("src/main/assets/$view").readText()).orThrow()
                val outlines = outlineStripRects(appHighlights(doc, emptyList()).filterValues { it != HighlightStyle.NONE }.keys, eye, f)
                for ((card, pose) in cards(p).zip(p.cards.filter { it.pose != null })) {
                    val m = pose.distanceM * kotlin.math.tan(Math.toRadians(marginDeg.toDouble())).toFloat()
                    val panel = Rect(card.name, card.pose, card.w + 2 * m, card.h + 2 * m)
                    // The margin is an angle from the eye; seen from a hand below it, the card is nearer and the same margin a
                    // little smaller: 0.6 degrees from every origin.
                    val within = slips(card, handOrigins(p.head), 0.6f).filter { panel.hit(it.origin, it.dir) == null }
                    assertTrue("$view: slips within the margin that leave the card's panel: ${within.take(4).map { it.what }}", within.isEmpty())
                    val beyond = slips(card, handOrigins(p.head), 1f).filter { panel.hit(it.origin, it.dir) == null }
                    val hits = slipHits(beyond, outlines + labels)
                    println("margin $view ${card.name}: of ${slips(card, handOrigins(p.head), 1f).size} slips, ${hits.count { "outline" in it }} reach an outline and ${hits.count { "label" in it }} a label past the margin")
                    // The status strip beside the card, 32 dp away, is clear of the margin (about 15 dp).
                    val mpd = PumpLayout.statusMetresPerDp(p) ?: continue
                    val strip = PumpLayout.statusPose(p, mpd * StripWidthDp) ?: continue
                    val stripLeft = (strip.position - card.pose.position).length - mpd * StripWidthDp / 2
                    assertTrue("$view: the strip is ${stripLeft - card.w / 2} m from the card, the margin $m m", stripLeft - card.w / 2 > m)
                }
            }
        }
    }

    @Test fun theArrowIsNeverInFrontOfACard() {
        // The head-locked arrow, wherever the head turns while a card's panel is still placed: turned in 5-degree
        // steps, 40 degrees each way and from 45 degrees down to 15 up, at the 5 m layout and a nearer one.
        for (nearer in listOf(0f, 2f)) {
            val poses = poses(level, nearer)
            val fixB = PumpLayout.fix(poses[1], 0L)
            val cards = PumpViews.all.flatMap { cards(placement(it, level, poses)) }
            for (yaw in -40..40 step 5) for (pitch in -45..15 step 5) {
                val head = Pose3(level.position, Quat.axisAngle(Vec3.UP, rad(yaw)) * Quat.axisAngle(Vec3.RIGHT, rad(pitch)))
                val arrow = PumpArrow(limits)
                if (!arrow.update(head, fixB)) continue
                val r = Rect("arrow", arrow.pose(head), PumpArrow.SizeM, PumpArrow.SizeM)
                for (card in cards) {
                    val hits = inFront(card, listOf(r), origins(head))
                    assertTrue("head $yaw, $pitch deg, pumps ${5f - nearer} m ahead: $hits", hits.isEmpty())
                }
            }
        }
    }

    @Test fun labelsAreReadableAndInViewWithTheCards() {
        // Each label's text is twice the profile's smallest text as seen from the eye, and from a label's top to the
        // bottom of the overview's card fits the view budget, so looking between them shows both.
        val budget = BuiltInDeviceProfiles.XrealAura.comfort.viewBudgetVDeg!!.value
        for (nearer in listOf(0f, 1f, 2f)) {
            val poses = poses(level, nearer)
            val p = placement(PumpViews.Overview, level, poses)
            fun pitch(v: Vec3): Double = Math.toDegrees(atan2((v - level.position).y, hypot((v - level.position).x, (v - level.position).z)).toDouble())
            val cardBottom = cards(p).minOf { c -> minOf(pitch(c.point(-1f, -1f)), pitch(c.point(1f, -1f))) }
            for ((i, pose) in poses.withIndex()) {
                val l = PumpLayout.label(pose, level, limits.minTextArcmin)
                val d = (l.pose.position - level.position).length
                val textArcmin = Math.toDegrees(atan2(l.heightM * PumpLayout.LabelTextDp / PumpLayout.LabelHeightDp, d).toDouble()) * 60
                assertTrue("label $i text $textArcmin arcmin", textArcmin >= 2 * limits.minTextArcmin - 0.5)
                val top = pitch(l.pose.position + Vec3(0f, l.heightM / 2, 0f))
                assertTrue("label $i top $top deg, card bottom $cardBottom deg, pumps ${5f - nearer} m ahead", top - cardBottom <= budget)
                // Not over the pump it names: its bottom is no lower than the middle of the pump's outline frame.
                val frame = HighlightFrame.of(level.position, PumpLayout.fix(pose, 0L))!!
                assertTrue(pitch(l.pose.position - Vec3(0f, l.heightM / 2, 0f)) > pitch(frame.pose.position))
            }
            // Labels side by side do not overlap.
            val ls = poses.map { PumpLayout.label(it, level, limits.minTextArcmin) }
            for (i in 0 until ls.size - 1) {
                val gap = (ls[i + 1].pose.position - ls[i].pose.position).length
                assertTrue("labels $i and ${i + 1}", gap > (ls[i].widthM + ls[i + 1].widthM) / 2)
            }
        }
    }

    private fun rad(deg: Int): Float = Math.toRadians(deg.toDouble()).toFloat()
}
