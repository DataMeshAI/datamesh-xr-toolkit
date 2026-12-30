// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.RenderedPanel
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The device pages' secondary panels sit beside the main panel, never in front of it, wherever the main panel is. */
class SidePanelsTest {
    private fun rad(deg: Float) = Math.toRadians(deg.toDouble()).toFloat()

    /** Main panels the system or the wearer might leave: straight ahead, turned, tilted back, off to one side. */
    private val mains = listOf(
        RenderedPanel(Pose3(Vec3(0f, 1.4f, -1.5f)), 1.6f, 1.0f),
        RenderedPanel(Pose3(Vec3(0.5f, 1.3f, -1.2f), Quat.axisAngle(Vec3.UP, rad(35f))), 1.6f, 1.0f),
        RenderedPanel(Pose3(Vec3(0f, 1.2f, -1.8f), Quat.axisAngle(Vec3.RIGHT, rad(-15f))), 1.28f, 0.8f),
        RenderedPanel(Pose3(Vec3(-1f, 1.5f, -0.6f), Quat.axisAngle(Vec3.UP, rad(-70f))), 1.6f, 1.0f),
    )

    /** Eyes in front of each main panel: centred, off to either side, higher. */
    private fun eyes(m: RenderedPanel): List<Vec3> = listOf(Vec3(0f, 0f, 1.5f), Vec3(-0.4f, 0f, 1.2f), Vec3(0.4f, 0.2f, 1.0f), Vec3(0f, 0.1f, 2.5f))
        .map { SidePanels.upright(m.pose).transformPoint(it) }

    private fun corners(p: Pose3, w: Float, h: Float) =
        listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f, 0f to 0f).map { (u, v) -> p.transformPoint(Vec3(u * w / 2, v * h / 2, 0f)) }

    /** No corner (or the centre) of the panel at [p] is seen over the main panel from [eye]. */
    private fun assertBeside(m: RenderedPanel, eye: Vec3, p: Pose3, w: Float, h: Float, what: String) {
        // Seen from the eye, the panel's corners land outside the main panel's rectangle, all on one side of it.
        val xs = corners(p, w, h).map { c ->
            val hit = SidePanels.projectOnto(m, eye, c) ?: return@map null
            assertTrue("$what corner over the main panel: $hit", abs(hit.first) > m.widthM / 2 || abs(hit.second) > m.heightM / 2)
            hit.first
        }.filterNotNull()
        assertTrue("$what straddles the main panel", xs.all { it > 0 } || xs.all { it < 0 })
    }

    @Test fun panelsInTheSlotsAreBesideTheMainPanel() {
        for (m in mains) for (eye in eyes(m)) for (side in Side.entries) {
            val w = 0.53f; val h = 0.32f
            assertBeside(m, eye, SidePanels.pose(m, side, w, h), w, h, "readout $side")
            assertBeside(m, eye, SidePanels.below(m, side, w, h, aboveM = 0.3f), w, h, "stacked $side")
            // The far-pinch target, the near menu in its slot, the grab card.
            assertBeside(m, eye, SidePanels.pose(m, side, 0.42f, 0.14f), 0.42f, 0.14f, "far target $side")
            assertBeside(m, eye, SidePanels.pose(m, side, 0.33f, 0.4f), 0.33f, 0.4f, "near menu $side")
            // The grab card at arm's reach, seen from this eye.
            assertBeside(m, eye, SidePanels.near(m, eye, side, 0.19f, 0.13f, 0.6f)!!, 0.19f, 0.13f, "card $side")
        }
    }

    @Test fun slotsTurnTowardTheViewerAndTopAlign() {
        val m = mains[0]
        val right = SidePanels.pose(m, Side.RIGHT, 0.5f, 0.3f)
        val left = SidePanels.pose(m, Side.LEFT, 0.5f, 0.3f)
        assertTrue(right.position.x > 0.8f && left.position.x < -0.8f)
        // Faces lean toward the main panel's centre line, and the tops line up with the main panel's top.
        assertTrue(right.rotation.rotate(Vec3(0f, 0f, 1f)).x < 0f)
        assertTrue(left.rotation.rotate(Vec3(0f, 0f, 1f)).x > 0f)
        assertEquals(1.4f + 0.5f - 0.15f, right.position.y, 1e-4f)
    }

    @Test fun nearPanelsAreAtArmsReachFacingTheEyeOrNullForAnImplausibleHead() {
        val m = mains[0]
        val eye = Vec3(0f, 1.5f, 0f)
        val p = SidePanels.near(m, eye, Side.RIGHT, 0.2f, 0.1f, 0.6f)!!
        assertEquals(0.6f, p.position.distanceTo(eye), 1e-4f)
        val face = p.rotation.rotate(Vec3(0f, 0f, 1f))
        val toEye = (eye - p.position).let { Vec3(it.x, 0f, it.z).normalized() }
        assertEquals(1f, face.x * toEye.x + face.z * toEye.z, 1e-3f)
        // An emulator-style head beside the panel's plane, not in front of it.
        assertEquals(null, SidePanels.near(m, Vec3(0f, 3f, -1.5f), Side.RIGHT, 0.2f, 0.1f, 0.6f))
    }

    /** An XREAL Aura's main panel as drawn: about 1.5 m x 0.93 m, 1.75 m ahead of an eye 1.4 m up. */
    private val aura = RenderedPanel(Pose3(Vec3(0f, 1.4f, -1.75f)), 1.49f, 0.93f)

    private fun deg(r: Float) = Math.toDegrees(r.toDouble()).toFloat()

    /** The Full Space scales the main panel is drawn at: the Aura's and the emulator's. */
    private val auraScale = 1.785f
    private val emulatorScale = 1.7467f

    /**
     * Main panels as SceneCore reports them before the layout, with their Full Space scale: the Aura's after
     * DeviceXr makes it 0.85 m x 0.53 m (straight ahead, and left turned and off to one side), and the emulator's.
     */
    private val homes = listOf(
        Triple(Pose3(Vec3(0f, 1.4f, -1.75f)), 0.85f to 0.53f, auraScale),
        Triple(Pose3(Vec3(0.3f, 1.3f, -1.6f), Quat.axisAngle(Vec3.UP, rad(-10f))), 0.85f to 0.53f, auraScale),
        Triple(Pose3(Vec3(0f, 0f, 0f)), 1.28f to 0.8f, emulatorScale),
    )

    /** As DeviceXr lays it out: the panel as drawn, the layout, and the main panel as drawn once the size is set. */
    private fun layOut(home: Triple<Pose3, Pair<Float, Float>, Float>, head: Vec3?): Triple<RenderedPanel, RenderedPanel, Vec3> {
        val (pose, size, k) = home
        val start = RenderedPanel.of(pose, k, size.first, size.second)
        val eye = SidePanels.eye(start, head)
        val laid = SidePanels.sessionLayout(start, eye, minWidthM = DeviceXr.landscapeWidth(0f, size.second) * k) {
            deviceTabColumns(it, eye).values.toList()
        }
        // The size DeviceXr sets, and so the width as drawn: never narrower than landscape.
        val set = DeviceXr.landscapeWidth(laid.widthM / k, size.second)
        return Triple(start, laid.copy(widthM = set * k), eye)
    }

    private fun headIn(start: RenderedPanel) = SidePanels.upright(start.pose).transformPoint(Vec3(0f, 0f, 1.75f))

    @Test fun everyTabShowsTheSameMainPanelAndItsColumnFitsTheView() {
        // With no head pose (or one not in front of the panel), and with a head 1.75 m in front of it.
        for (home in homes) for (withHead in listOf(false, true)) {
            val head = if (withHead) headIn(RenderedPanel.of(home.first, home.third, home.second.first, home.second.second)) else null
            val (start, main, eye) = layOut(home, head)
            // One layout per session: every tab gets this main panel, whatever its column.
            val tabs = deviceTabColumns(main, eye)
            for ((tab, sizes) in tabs + ("gallery (no column)" to emptyList())) {
                val poses = SidePanels.column(main, sizes)
                // The heading is measured from where the main panel's centre was: the wearer's view at the start.
                val (lo, hi) = SidePanels.span(start.copy(widthM = 0f, heightM = 0f), eye, listOf(main.pose) + poses,
                    listOf(main.widthM to main.heightM) + sizes)
                println("$tab: main ${main.widthM} m as drawn, turned ${deg(2 * kotlin.math.asin(main.pose.rotation.y))}, span ${deg(hi - lo)} degrees")
                for (i in poses.indices) assertBeside(main, eye, poses[i], sizes[i].first, sizes[i].second, "$tab panel $i")
                // The budget is the glasses' view. The emulator's panel is drawn 2.2 m wide at 1.75 m, wider than that
                // on its own, and is only kept at its least landscape width.
                if (home.third == emulatorScale) continue
                assertTrue("$tab spans ${deg(hi - lo)} degrees", deg(hi - lo) <= SidePanels.ViewBudgetDeg + 0.5f)
                assertTrue("$tab stays in view of the start: ${deg(lo)}..${deg(hi)}", deg(lo) >= -SidePanels.ViewBudgetDeg / 2 - 0.5f && deg(hi) <= SidePanels.ViewBudgetDeg / 2 + 0.5f)
            }
            if (home.third == emulatorScale) assertEquals("the emulator's at its least landscape width", main.heightM * DeviceXr.MinAspect, main.widthM, 1e-3f)
            assertEquals("keeps the main panel's height", start.heightM, main.heightM, 1e-6f)
            assertEquals("keeps its distance", start.pose.position.distanceTo(eye), main.pose.position.distanceTo(eye), 1e-3f)
            assertTrue("landscape: ${main.widthM} x ${main.heightM}", main.widthM >= main.heightM * DeviceXr.MinAspect - 1e-4f)
            assertTrue("never wider than it was", main.widthM <= start.widthM + 1e-4f)
        }
    }

    @Test fun theLayoutIsTheSameEachTimeAndTheWidestColumnSetsIt() {
        val home = homes[0]
        val a = layOut(home, null).second; val b = layOut(home, null).second
        assertEquals(a, b)
        // The widest column alone sets the same layout as all of them together.
        val (pose, size, k) = home
        val start = RenderedPanel.of(pose, k, size.first, size.second)
        val eye = SidePanels.eye(start, null)
        val least = DeviceXr.landscapeWidth(0f, size.second) * k
        val widths = deviceTabColumns(start, eye).mapValues { (tab, _) ->
            SidePanels.sessionLayout(start, eye, least) { listOf(deviceTabColumns(it, eye).getValue(tab)) }.widthM
        }
        val all = SidePanels.sessionLayout(start, eye, least) { deviceTabColumns(it, eye).values.toList() }
        println("width each tab alone would need: $widths; all: ${all.widthM}")
        assertEquals(widths.values.min(), all.widthM, 1e-3f)
    }

    @Test fun theCardAtArmsReachIsInsideItsPlace() {
        val (start, main, eye) = layOut(homes[0], null)
        val sizes = listOf(cardSlot(main, eye), HudSize)
        val w = ObjWidthDp * ObjMetresPerDp; val h = ObjHeightDp * ObjMetresPerDp
        val card = SidePanels.near(main, eye, Side.RIGHT, w, cardSlot(main, eye).second / (cardSlot(main, eye).first / w), ObjDistanceM)!!
        val all = SidePanels.span(start.copy(widthM = 0f, heightM = 0f), eye, listOf(main.pose, card) + SidePanels.column(main, sizes),
            listOf(main.widthM to main.heightM, w to h) + sizes)
        assertTrue("card and panels span ${deg(all.second - all.first)} degrees", deg(all.second - all.first) <= SidePanels.ViewBudgetDeg + 0.5f)
        assertBeside(main, eye, card, w, h, "card")
    }

    @Test fun theModelAndItsHandlesAtArmsReachAreInView() {
        // The model where the manipulation page starts it, and every handle of its bounds (all twenty, any axis), from
        // eyes in front of the Aura's main panel: at arm's reach, beside the laid-out main panel, all in the view budget.
        val half = SampleModel.Bounds.halfExtents
        val (start, main, usual) = layOut(homes[0], null)
        for (eye in listOf(usual, usual + Vec3(-0.2f, 0.05f, 0.1f), usual + Vec3(0.15f, -0.1f, -0.1f))) {
            val sizes = listOf(modelSlot(main, half), HudSize)
            val model = modelStart(main, Pose3(eye), half)
            assertEquals("starts at scale 1 near the eye", 1f, model.scale, 0f)
            assertEquals("at arm's reach", ObjDistanceM, model.pose.position.distanceTo(eye), 0.08f)
            val box = SampleModel.Bounds.box(model)
            val handles = com.datamesh.xr.toolkit.solvers.manipulation.BoundsControl().handles(box, modelConstraints(false, true, 1f))
            assertEquals(20, handles.size)
            val points = handles.map { Pose3(it.position) }
            val (lo, hi) = SidePanels.span(start.copy(widthM = 0f, heightM = 0f), eye, listOf(main.pose) + points + SidePanels.column(main, sizes),
                listOf(main.widthM to main.heightM) + points.map { 0f to 0f } + sizes)
            // The main panel and the column are laid out once, from the usual eye, not the head (so they do not change
            // as the head moves): from the usual eye they keep the budget; from an eye 10 cm closer and off to one side
            // everything looks wider, by up to 3.5 degrees.
            val slack = if (eye == usual) 0.5f else 3.5f
            assertTrue("model, handles and panels span ${deg(hi - lo)} degrees from $eye", deg(hi - lo) <= SidePanels.ViewBudgetDeg + slack)
            for (h in handles) assertBeside(main, eye, Pose3(h.position), 0f, 0f, "handle ${h.index}")
        }
    }

    @Test fun withAnEmulatorsHeadTheModelIsAtArmsReachOfTheUsualEye() {
        // An emulator's head is not in front of the main panel: the model is laid out for an eye 1.75 m out from the
        // main panel's centre, where the emulator's camera is, the same way.
        val half = SampleModel.Bounds.halfExtents
        val start = modelStart(aura, Pose3(Vec3(0f, 3f, -1.5f)), half)
        val eye = SidePanels.eye(aura, null)
        assertEquals(1f, start.scale, 0f)
        assertEquals(ObjDistanceM, start.pose.position.distanceTo(eye), 0.08f)
        assertEquals(armsReachSlot(aura, eye, 2 * half.x, 2 * half.y), modelSlot(aura, half))
    }

    @Test fun withoutColumnsTheMainPanelIsKept() {
        assertEquals(aura, SidePanels.sessionLayout(aura, Vec3(0f, 1.4f, 0f)) { emptyList() })
        assertEquals(aura, SidePanels.sessionLayout(aura, Vec3(0f, 1.4f, 0f)) { listOf(emptyList()) })
        assertEquals(0.9f, DeviceXr.landscapeWidth(0.9f, 0.53f), 0f)
    }
}
