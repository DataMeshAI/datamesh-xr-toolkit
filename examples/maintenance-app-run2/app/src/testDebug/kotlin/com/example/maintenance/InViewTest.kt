// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.RenderedPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Simulated hands on Android XR, as the debug build runs them on the emulator: posed from an eye estimated from the
 * main panel ([ViewEstimate]), so the hands, the hand menu at the palm and the vice all land in view, in front of the
 * panel. Also the `--ez sim true` choice and the fingertip markers.
 */
class InViewTest {
    /** The main panel as Full Space draws it on the emulator: about 1.75 times the 1.6 m it reports, 1.5 m ahead. */
    private val panel = RenderedPanel(Pose3(Vec3(0.1f, 1.35f, -1.5f), Quat.axisAngle(Vec3.UP, 0.2f)), 2.8f, 1.75f, 1.75f)
    private val eye = ViewEstimate.eye(panel)
    private val vice = ViceManipulation()
    private val sim = SimHands(buttonCount = 3, vice = vice, head = eye)

    init {
        vice.place(Assembly.Bounds.transformOf(Assembly.pose(eye), 1f), Assembly.Bounds)
    }

    /**
     * In view of [camera]: ahead of it within [halfFovDeg], and between it and the panel. 30° for what the wearer looks
     * at (the menu, the vice), 40° for the hands at the edge of the view; a headset's view is wider than either.
     */
    private fun assertInView(what: String, point: Vec3, camera: Pose3 = eye, halfFovDeg: Float = LookDeg) {
        val angle = ViewEstimate.angleDeg(camera.forward, point - camera.position)
        assertTrue("$what is ${"%.0f".format(angle)}° off the view", angle < halfFovDeg)
        val panelNormal = panel.pose.rotation.rotate(Vec3(0f, 0f, 1f))
        val inFront = (point - panel.pose.position).dot(panelNormal)
        assertTrue("$what is ${"%.2f".format(inFront)} m in front of the panel", inFront > 0.1f)
        val depth = (point - camera.position).dot(camera.forward)
        assertTrue("$what is ${"%.2f".format(depth)} m ahead of the camera", depth > 0.2f)
    }

    @Test fun theEyeLooksAtThePanelFromInFront() {
        val toPanel = panel.pose.position - eye.position
        assertTrue(ViewEstimate.angleDeg(eye.forward, toPanel) < 15f)
        assertEquals(2.8f * ViewEstimate.EyeDistancePerWidth, toPanel.length, 0.05f)
        assertEquals("upright", 1f, eye.up.y, 1e-3f)
    }

    @Test fun theHandMenuAtThePalmIsInView() {
        assertTrue(sim.command("palm_up:left"))
        sim.step(1_000)
        assertTrue(sim.menu.shown)
        assertInView("the hand menu", sim.menu.pose!!.position)
        val facing = sim.menu.pose!!.rotation.rotate(Vec3(0f, 0f, 1f))
        assertTrue("the menu faces the viewer", facing.dot(eye.position - sim.menu.pose!!.position) > 0f)
    }

    @Test fun theViceIsInViewAndWithinReachOfTheHands() {
        val centre = vice.box!!.centre
        assertInView("the vice", centre)
        assertEquals("about arm's reach", Assembly.DistanceM, centre.distanceTo(eye.position), 0.08f)
        assertTrue(sim.command("vice_aim:right"))
        sim.step(600)
        assertInView("the right index tip aiming at the vice", tip(HandSide.RIGHT, HandJoint.INDEX_TIP), halfFovDeg = HandsDeg)
    }

    @Test fun theFingertipsAreInView() {
        assertTrue(sim.command("palm_up:left"))
        assertTrue(sim.command("pointer:right"))
        sim.step(1_000)
        for (side in HandSide.entries) for (joint in Tips) assertInView("$side $joint", tip(side, joint), halfFovDeg = HandsDeg)
    }

    @Test fun aCameraFartherThanTheEstimateStillSeesEverything() {
        val far = Pose3(eye.position + eye.forward * -0.6f, eye.rotation) // 0.6 m farther from the panel
        assertTrue(sim.command("palm_up:left"))
        sim.step(1_000)
        assertInView("the hand menu", sim.menu.pose!!.position, far)
        assertInView("the vice", vice.box!!.centre, far)
    }

    @Test fun aDeviceHeadIsTrustedOnlyWhenItLooksAtThePanel() {
        assertTrue("a headset's head", ViewEstimate.plausible(eye, panel))
        val turnedAway = Pose3(eye.position, eye.rotation * Quat.axisAngle(Vec3.UP, 1.2f))
        assertFalse("looking away", ViewEstimate.plausible(turnedAway, panel))
        val emulator = Pose3(Vec3(0f, 0f, 3.5f)) // fixed, far below and behind
        assertFalse("the emulator's fixed head", ViewEstimate.plausible(emulator, panel))
    }

    @Test fun debugBuildsUseTheDevicesHandsUnlessAskedForSimulatedOnes() {
        assertFalse(useSimulatedHands(askedForSim = false, deviceHandsAvailable = true))
        assertTrue(useSimulatedHands(askedForSim = true, deviceHandsAvailable = true))
        assertTrue("no device hands: simulated", useSimulatedHands(askedForSim = false, deviceHandsAvailable = false))
    }

    @Test fun markersSitOnTheTipsFacingTheEyeAndShowThePinch() {
        assertNull("no hand, no marker", markerPose(sim.hands.frames.value, HandSide.RIGHT, HandJoint.INDEX_TIP))
        assertTrue(sim.command("pointer:right"))
        sim.step(600)
        val frame = sim.hands.frames.value
        val pose = assertNotNull(markerPose(frame, HandSide.RIGHT, HandJoint.INDEX_TIP))
        assertEquals(0f, pose.position.distanceTo(tip(HandSide.RIGHT, HandJoint.INDEX_TIP)), 1e-5f)
        val face = pose.rotation.rotate(Vec3(0f, 0f, 1f))
        assertTrue("faces the eye", ViewEstimate.angleDeg(face, eye.position - pose.position) < 1f)
        assertFalse(isPinching(frame, HandSide.RIGHT))
        assertTrue(sim.command("pinch:right"))
        sim.step(600)
        assertTrue(isPinching(sim.hands.frames.value, HandSide.RIGHT))
    }

    private companion object {
        const val LookDeg = 30f
        const val HandsDeg = 40f
    }

    private fun tip(side: HandSide, joint: HandJoint) = sim.hands.frames.value.hand(side)!![joint]!!.position

    private fun <T : Any> assertNotNull(value: T?): T {
        assertNotNull(null as String?, value)
        return value!!
    }
}
