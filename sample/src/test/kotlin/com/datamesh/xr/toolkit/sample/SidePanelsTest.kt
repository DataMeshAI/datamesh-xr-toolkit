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
}
