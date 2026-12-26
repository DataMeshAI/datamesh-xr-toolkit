// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelFrameTest {
    private val mpd = 0.0004f
    private val w = 224f
    private val h = 224f

    @Test fun identityPanelCornersAndCentre() {
        val c = Pose3(Vec3(0f, 1f, -1f))
        val centre = PanelFrame.toPanel(c.position, c, w, h, mpd)
        assertEquals(w / 2, centre.xDp, 1e-3f); assertEquals(h / 2, centre.yDp, 1e-3f); assertEquals(0f, centre.depthM, 1e-6f)
        // Top-left corner: left (−x) and up (+y) in metres.
        val tl = PanelFrame.toPanel(c.position + Vec3(-w / 2 * mpd, h / 2 * mpd, 0f), c, w, h, mpd)
        assertEquals(0f, tl.xDp, 1e-3f); assertEquals(0f, tl.yDp, 1e-3f)
        // In front of the face (+Z, toward a viewer at +Z) is positive depth.
        assertEquals(0.01f, PanelFrame.toPanel(c.position + Vec3(0f, 0f, 0.01f), c, w, h, mpd).depthM, 1e-6f)
    }

    @Test fun roundTripsOnARotatedPanel() {
        val c = Pose3(Vec3(0.3f, 1.2f, -0.5f), Quat.axisAngle(Vec3(0.3f, 1f, 0.2f), 0.9f))
        for ((x, y, d) in listOf(Triple(0f, 0f, 0f), Triple(10f, 200f, 0.02f), Triple(w, h, -0.005f), Triple(57.5f, 13f, 0f))) {
            val p = PanelFrame.toPanel(PanelFrame.toWorld(x, y, c, w, h, mpd, d), c, w, h, mpd)
            assertEquals(x, p.xDp, 1e-2f); assertEquals(y, p.yDp, 1e-2f); assertEquals(d, p.depthM, 1e-5f)
        }
        val world = Vec3(0.31f, 1.17f, -0.52f)
        val back = PanelFrame.toWorld(PanelFrame.toPanel(world, c, w, h, mpd), c, w, h, mpd)
        assertTrue(back.distanceTo(world) < 1e-5f)
    }

    @Test fun throughTheSolverRightIsRightAndUpIsUp() {
        val eye = Vec3(0f, 1.6f, 0f)
        val palm = Pose3(Vec3(-0.15f, 1.3f, -0.35f))
        val n = 4
        val pose = HandConstraintSolver.solve(palm, HandSide.LEFT, eye, HandMenuLayout.width(n) * mpd, HandMenuLayout.height(n) * mpd)
        val wd = HandMenuLayout.width(n); val hd = HandMenuLayout.height(n)
        // A fingertip to the user's right of the menu centre (seen from the eye) maps to x > w / 2; above, to y < h / 2.
        val right = HandConstraintSolver.viewRight(pose.position - eye)
        val r = PanelFrame.toPanel(pose.position + right * 0.02f, pose, wd, hd, mpd)
        assertTrue("right → x > w/2: $r", r.xDp > wd / 2 + 40f)
        val u = PanelFrame.toPanel(pose.position + Vec3.UP * 0.02f, pose, wd, hd, mpd)
        assertTrue("up → y < h/2: $u", u.yDp < hd / 2 - 40f)
        // A fingertip between the eye and the menu is in front of the face.
        val f = PanelFrame.toPanel(pose.position + (eye - pose.position).normalized() * 0.01f, pose, wd, hd, mpd)
        assertEquals(0.01f, f.depthM, 1e-5f)
        // The top-left button's centre in the world lands on button 0.
        val b0 = HandMenuLayout.buttons(n)[0]
        val tip = PanelFrame.toWorld(b0.centerX, b0.centerY, pose, wd, hd, mpd)
        val back = PanelFrame.toPanel(tip, pose, wd, hd, mpd)
        assertEquals(0, HandMenuLayout.hit(n, back.xDp, back.yDp))
        // ...which, seen from the eye, is up and to the left of the centre.
        assertTrue(((tip - pose.position) dot right) < 0f && (tip - pose.position).y > 0f)
    }
}
