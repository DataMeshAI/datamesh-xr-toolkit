// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.RenderedPanel
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The emulator run with `--ez sim true`: `palm_up:left` then `pointer:right`, with the simulated head the app gives
 * the hands on an XR device ([SceneLayout.simulatedHead] of the main panel as first drawn). The hand menu and the
 * fingertips must be in front of that panel and within its outline, and well inside the view of a camera in front of
 * it, and Confirm must still click.
 *
 * Wherever the system puts the panel in ActivitySpace: the toolkit's fixed default head (1.6 m up at the origin)
 * fails this for a panel low and near, as on the first emulator run where the menu showed high above the card. And
 * wherever the camera is, from 1.3 m to 1.75 m out: a head at the eye's distance (1.75 m) put the menu at the
 * camera on the emulator (about 1.5 m out), cut off at the bottom of the view.
 */
class SimInViewTest {
    /** Main panels like the Android XR emulator's (1.28 m reported, drawn 1.75 times that), placed in different ways. */
    private val homes = listOf(
        "low and near" to Pose3(Vec3(0f, 0.35f, -0.6f), Quat.IDENTITY),
        "ahead and higher" to Pose3(Vec3(0.2f, 0.9f, -1.4f), Quat.IDENTITY),
        "off to the side, turned" to Pose3(Vec3(1.0f, 1.2f, -1.0f), Quat.axisAngle(Vec3.UP, 0.7f)),
    ).map { (name, pose) -> name to RenderedPanel(pose, 2.24f, 1.4f, 1.75f) }

    private fun assertInView(home: RenderedPanel, what: String, p: Vec3) {
        val q = SceneLayout.upright(home.pose).inverseTransformPoint(p)
        assertTrue("$what is in front of the panel ($q)", q.z > 0.1f && q.z < SceneLayout.DefaultEyeM - 0.2f)
        assertTrue("$what is within the panel's width ($q)", abs(q.x) < home.widthM / 2)
        assertTrue("$what is within the panel's height ($q)", abs(q.y) < home.heightM / 2)
    }

    @Test fun palmUpAndPointerAreInFrontOfTheMainPanel() {
        for ((name, home) in homes) palmUpAndPointer(name, home)
    }

    /** The main panel as the emulator logged it (logcat-3): at the origin, facing +Z, drawn 2.24 m x 1.40 m. */
    private val emulatorHome = RenderedPanel(Pose3(Vec3.ZERO, Quat.IDENTITY), 2.235738f, 1.3973364f, 1.7466704f)

    @Test fun theMenuAndFingertipsAreWellInsideTheCamerasView() {
        val sim = SimHands(buttonCount = 3, head = SceneLayout.simulatedHead(emulatorHome))
        assertTrue(sim.command("palm_up:left")); sim.step(1_000)
        assertTrue(sim.command("pointer:right")); sim.step(500)
        val menu = sim.menu.pose!!.position
        val tips = fingertips(sim.hands.frames.value).filterNotNull()
        // Cameras the system could look at the panel from: straight out, the panel 5 degrees below the eye. The
        // emulator's, from its screenshots, is about 1.48 m out.
        for (distance in listOf(1.3f, 1.48f, 1.75f)) {
            val camera = SceneLayout.eye(emulatorHome, distanceM = distance)
            fun assertWellInView(what: String, p: Vec3) {
                val q = camera.inverseTransformPoint(p)
                val ahead = -q.z
                val off = Math.toDegrees(kotlin.math.atan2(kotlin.math.hypot(q.x, q.y).toDouble(), ahead.toDouble()))
                assertTrue("$what is in front of a camera $distance m out ($q)", ahead > 0.25f)
                assertTrue("$what is ${off.toInt()} degrees off the view's centre, camera $distance m out", off < 35.0)
            }
            assertWellInView("the hand menu", menu)
            tips.forEachIndexed { i, tip -> assertWellInView("fingertip $i", tip) }
        }
    }

    private fun palmUpAndPointer(name: String, home: RenderedPanel) {
        fun assertInView(what: String, p: Vec3) = assertInView(home, "$name: $what", p)
        var confirmed = 0
        val sim = SimHands(buttonCount = 3, onClick = { if (it == 0) confirmed++ }, head = SceneLayout.simulatedHead(home))
        assertTrue(sim.command("palm_up:left"))
        sim.step(1_000)
        assertTrue("the palm-up menu is shown", sim.menu.shown)
        assertInView("the hand menu", sim.menu.pose!!.position)

        assertTrue(sim.command("pointer:right"))
        sim.step(500)
        val tips = fingertips(sim.hands.frames.value).filterNotNull()
        assertEquals("both hands' thumb and index tips", FingertipSlots, tips.size)
        tips.forEachIndexed { i, tip -> assertInView("fingertip $i", tip) }

        assertTrue(sim.command("poke_button:right:0"))
        sim.step(1_500)
        assertEquals("$name: Confirm clicked once", 1, confirmed)
    }
}
