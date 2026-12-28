// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The device pages' secondary panels sit beside the main panel, never in front of it, wherever the main panel is. */
class SidePanelsTest {
    private fun rad(deg: Float) = Math.toRadians(deg.toDouble()).toFloat()

    /** Main panels the system or the wearer might leave: straight ahead, turned, tilted back, off to one side. */
    private val mains = listOf(
        MainPanel(Pose3(Vec3(0f, 1.4f, -1.5f)), 1.6f, 1.0f),
        MainPanel(Pose3(Vec3(0.5f, 1.3f, -1.2f), Quat.axisAngle(Vec3.UP, rad(35f))), 1.6f, 1.0f),
        MainPanel(Pose3(Vec3(0f, 1.2f, -1.8f), Quat.axisAngle(Vec3.RIGHT, rad(-15f))), 1.28f, 0.8f),
        MainPanel(Pose3(Vec3(-1f, 1.5f, -0.6f), Quat.axisAngle(Vec3.UP, rad(-70f))), 1.6f, 1.0f),
    )

    /** Eyes in front of each main panel: centred, off to either side, higher. */
    private fun eyes(m: MainPanel): List<Vec3> = listOf(Vec3(0f, 0f, 1.5f), Vec3(-0.4f, 0f, 1.2f), Vec3(0.4f, 0.2f, 1.0f), Vec3(0f, 0.1f, 2.5f))
        .map { SidePanels.upright(m.pose).transformPoint(it) }

    private fun corners(p: Pose3, w: Float, h: Float) =
        listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f, 0f to 0f).map { (u, v) -> p.transformPoint(Vec3(u * w / 2, v * h / 2, 0f)) }

    /** No corner (or the centre) of the panel at [p] is seen over the main panel from [eye]. */
    private fun assertBeside(m: MainPanel, eye: Vec3, p: Pose3, w: Float, h: Float, what: String) {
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
    private val aura = MainPanel(Pose3(Vec3(0f, 1.4f, -1.75f)), 1.49f, 0.93f)

    /** Each Device tab's column right of the main panel (top first), as the pages declare it with SideColumn. */
    private fun columns(main: MainPanel, eye: Vec3): Map<String, List<Pair<Float, Float>>> = mapOf(
        "hand menu" to listOf(HudSize),
        "placement" to listOf(nearSlotSize(6), HudSize),
        "placement with the surface panel" to listOf(nearSlotSize(6), HudSize, SurfacePanelSize),
        "far pinch" to listOf(FarPanel.WidthDp * FarPanel.MetresPerDp to FarPanel.HeightDp * FarPanel.MetresPerDp, HudSize),
        "manipulation" to listOf(cardSlot(main, eye), HudSize),
        "solvers" to listOf(DwellSize),
    )

    private fun deg(r: Float) = Math.toDegrees(r.toDouble()).toFloat()

    @Test fun everyTabsPanelsFitTheView() {
        val mains = listOf(aura, aura.copy(pose = Pose3(Vec3(0.3f, 1.3f, -1.6f), Quat.axisAngle(Vec3.UP, rad(-10f)))),
            MainPanel(Pose3(Vec3(0f, 1.4f, -1.5f)), 1.28f, 0.8f))
        for (start in mains) {
            val eye = SidePanels.eye(start, Vec3(start.pose.position.x, start.pose.position.y, start.pose.position.z + 1.75f))
            for ((tab, sizes) in columns(start, eye)) {
                val fitted = SidePanels.fit(start, eye, sizes)
                val poses = SidePanels.column(fitted, sizes)
                // The heading is measured from where the main panel's centre was: the wearer's view at the start.
                val (lo, hi) = SidePanels.span(start.copy(widthM = 0f, heightM = 0f), eye, listOf(fitted.pose) + poses,
                    listOf(fitted.widthM to fitted.heightM) + sizes)
                println("$tab: main ${fitted.widthM} m as drawn, span ${deg(hi - lo)} degrees")
                assertTrue("$tab spans ${deg(hi - lo)} degrees", deg(hi - lo) <= SidePanels.ViewBudgetDeg + 0.5f)
                assertTrue("$tab is centred on the start view: ${deg(lo)}..${deg(hi)}", abs(deg(lo + hi)) < 1f)
                assertTrue("$tab main panel ${fitted.widthM} m", fitted.widthM >= SidePanels.MinMainWidthM - 1e-3f)
                assertEquals("$tab keeps the main panel's height", start.heightM, fitted.heightM, 1e-6f)
                assertEquals("$tab keeps its distance", start.pose.position.distanceTo(eye), fitted.pose.position.distanceTo(eye), 1e-3f)
                for (i in poses.indices) assertBeside(fitted, eye, poses[i], sizes[i].first, sizes[i].second, "$tab panel $i")
            }
        }
    }

    @Test fun theCardAtArmsReachIsInsideItsPlace() {
        val eye = Vec3(0f, 1.4f, 0f)
        val sizes = listOf(cardSlot(aura, eye), HudSize)
        val fitted = SidePanels.fit(aura, eye, sizes)
        val w = ObjWidthDp * ObjMetresPerDp; val h = ObjHeightDp * ObjMetresPerDp
        val card = SidePanels.near(fitted, eye, Side.RIGHT, w, cardSlot(fitted, eye).second / (cardSlot(fitted, eye).first / w), ObjDistanceM)!!
        val all = SidePanels.span(aura.copy(widthM = 0f, heightM = 0f), eye, listOf(fitted.pose, card) + SidePanels.column(fitted, sizes),
            listOf(fitted.widthM to fitted.heightM, w to h) + sizes)
        assertTrue("card and panels span ${deg(all.second - all.first)} degrees", deg(all.second - all.first) <= SidePanels.ViewBudgetDeg + 0.5f)
        assertBeside(fitted, eye, card, w, h, "card")
    }

    @Test fun aTabWithoutAColumnKeepsTheMainPanel() {
        assertEquals(aura, SidePanels.fit(aura, Vec3(0f, 1.4f, 0f), emptyList()))
    }
}
