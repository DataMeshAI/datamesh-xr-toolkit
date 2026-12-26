// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FarPointerTest {
    private val eye = Vec3(0f, 1.6f, 0f)

    /** Two 10 cm buttons side by side on a panel 1.5 m ahead facing the user, with a 40 x 20 cm face. */
    private val buttons = listOf(PokeButton(RectM(-0.12f, -0.05f, -0.02f, 0.05f)), PokeButton(RectM(0.02f, -0.05f, 0.12f, 0.05f)))
    private val panel = FarTarget(Pose3(Vec3(0f, 1.6f, -1.5f)), buttons, RectM(-0.2f, -0.1f, 0.2f, 0.1f))

    private fun rayAt(x: Float, y: Float = 1.6f, z: Float = -1.5f) = Ray3.of(eye, Vec3(x, y, z) - eye)
    private val onA = rayAt(-0.07f)
    private val onB = rayAt(0.07f)
    private val gap = rayAt(0f)
    private val off = rayAt(1f)

    private var now = 0L
    private fun FarPointer.step(ray: Ray3?, pinch: Boolean, targets: List<FarTarget> = listOf(panel)): FarPointerResult {
        now += 16; return update(ray, pinch, targets, now)
    }

    @Test fun hoverIsNearWithFullProximity() {
        val p = FarPointer()
        val r = p.step(onB, false)
        assertEquals(listOf(PressVisual.IDLE, PressVisual(PressPhase.NEAR, 1f, 0f)), r.targets[0].visuals)
        assertEquals(1, r.hit!!.button); assertEquals(0, r.hit!!.target)
        assertEquals(1.5f, r.hit!!.distanceM, 0.01f)
        assertTrue(r.hit!!.point.distanceTo(Vec3(0.07f, 1.6f, -1.5f)) < 1e-3f)
        assertEquals(listOf(PressVisual.IDLE, PressVisual.IDLE), p.step(gap, false).targets[0].visuals)
    }

    @Test fun pinchOnAButtonPressesAndReleaseClicksOnce() {
        val p = FarPointer()
        p.step(onA, false)
        val down = p.step(onA, true)
        assertEquals(PressVisual(PressPhase.PRESSED, 1f, 1f), down.targets[0].visuals[0])
        assertNull(down.clicked)
        assertNull(p.step(onA, true).clicked)
        val up = p.step(onA, false)
        assertEquals(0 to 0, up.clicked); assertEquals(0, up.targets[0].clicked)
        assertEquals(PressPhase.NEAR, up.targets[0].visuals[0].phase)
        assertNull(p.step(onA, false).clicked)
    }

    @Test fun draggingOffCancelsAndComingBackDoesNotRearm() {
        val p = FarPointer()
        p.step(onA, false); p.step(onA, true)
        p.step(onB, true) // dragged onto the neighbour while pinched
        assertEquals(PressPhase.NEAR, p.step(onB, true).targets[0].visuals[1].phase)
        assertEquals(PressPhase.NEAR, p.step(onA, true).targets[0].visuals[0].phase) // back: still not pressed
        assertNull(p.step(onA, false).clicked)
        // Off the panel and released there: no click either.
        p.step(onA, true); p.step(off, true)
        assertNull(p.step(off, false).clicked)
    }

    @Test fun aPinchHeldBeforeTheRayArrivesDoesNothing() {
        val p = FarPointer()
        p.step(off, true)
        assertEquals(PressPhase.NEAR, p.step(onA, true).targets[0].visuals[0].phase)
        assertNull(p.step(onA, false).clicked)
        // A fresh pinch works.
        p.step(onA, true)
        assertEquals(0 to 0, p.step(onA, false).clicked)
    }

    @Test fun aPinchHeldAtTheFirstUpdateOrAcrossAResetDoesNothing() {
        val p = FarPointer()
        assertEquals(PressPhase.NEAR, p.step(onA, true).targets[0].visuals[0].phase)
        assertNull(p.step(onA, false).clicked)
        p.step(onA, true) // a fresh pinch presses
        p.reset()
        assertEquals(PressPhase.NEAR, p.step(onA, true).targets[0].visuals[0].phase)
        assertNull(p.step(onA, false).clicked)
    }

    @Test fun losingTheRayCancelsAndIsNotARelease() {
        val p = FarPointer()
        p.step(onA, false); p.step(onA, true)
        val lost = p.step(null, false)
        assertNull(lost.clicked); assertNull(lost.ray); assertNull(lost.hit)
        assertEquals(listOf(PressVisual.IDLE, PressVisual.IDLE), lost.targets[0].visuals)
        assertNull(p.step(onA, false).clicked)
        // The ray lost while pinched and found again still pinched: the held pinch does not press.
        p.step(null, true)
        p.step(onA, true)
        assertNull(p.step(onA, false).clicked)
    }

    @Test fun debounceBlocksAQuickSecondPress() {
        val p = FarPointer(FarPointerConfig(debounceMs = 250))
        p.step(onA, false); p.step(onA, true)
        assertEquals(0 to 0, p.step(onA, false).clicked)
        p.step(onA, true)
        assertNull(p.step(onA, false).clicked)
        now += 300
        p.step(onA, true)
        assertEquals(0 to 0, p.step(onA, false).clicked)
    }

    @Test fun disabledButtonsStayIdleButStopTheRay() {
        val disabled = panel.copy(buttons = listOf(buttons[0].copy(enabled = false), buttons[1]))
        val behind = FarTarget(Pose3(Vec3(0f, 1.6f, -3f)), listOf(PokeButton(RectM(-0.5f, -0.5f, 0.5f, 0.5f))))
        val p = FarPointer()
        val r = p.step(onA, false, listOf(disabled, behind))
        assertEquals(PressVisual.IDLE, r.targets[0].visuals[0]); assertEquals(PressVisual.IDLE, r.targets[1].visuals[0])
        assertEquals(0, r.hit!!.target); assertEquals(0, r.hit!!.button)
        p.step(onA, true, listOf(disabled, behind))
        assertNull(p.step(onA, false, listOf(disabled, behind)).clicked)
    }

    @Test fun nearestHitWinsAndBoundsOcclude() {
        val far = FarTarget(Pose3(Vec3(0f, 1.6f, -3f)), listOf(PokeButton(RectM(-0.5f, -0.5f, 0.5f, 0.5f))))
        val p = FarPointer()
        // Order in the list does not matter: the near panel wins on a button.
        val r = p.step(onA, false, listOf(far, panel))
        assertEquals(1, r.hit!!.target)
        assertEquals(PressVisual.IDLE, r.targets[0].visuals[0]); assertEquals(PressPhase.NEAR, r.targets[1].visuals[0].phase)
        // Between the near panel's buttons, its bounds block the far target.
        val g = p.step(gap, false, listOf(far, panel))
        assertEquals(1, g.hit!!.target); assertNull(g.hit!!.button)
        assertEquals(PressVisual.IDLE, g.targets[0].visuals[0])
        // Without bounds the ray passes between buttons to the far target.
        val open = panel.copy(bounds = null)
        val h = p.step(gap, false, listOf(far, open))
        assertEquals(0, h.hit!!.target); assertEquals(PressPhase.NEAR, h.targets[0].visuals[0].phase)
    }

    @Test fun backFacesAndFarTargetsAreIgnored() {
        val turned = panel.copy(pose = Pose3(panel.pose.position, Quat.axisAngle(Vec3.UP, Math.PI.toFloat())))
        val p = FarPointer()
        assertNull(p.step(onA, false, listOf(turned)).hit)
        val behindUser = panel.copy(pose = Pose3(Vec3(0f, 1.6f, 1.5f)))
        assertNull(p.step(onA, false, listOf(behindUser)).hit)
        assertNull(FarPointer(FarPointerConfig(maxDistanceM = 1f)).step(onA, false).hit)
    }

    @Test fun movingTargetsKeepThePressButAChangedButtonListCancelsIt() {
        val p = FarPointer()
        p.step(onA, false); p.step(onA, true)
        val moved = panel.copy(pose = Pose3(panel.pose.position + Vec3(0.005f, 0f, 0f)))
        assertEquals(PressPhase.PRESSED, p.step(onA, true, listOf(moved)).targets[0].visuals[0].phase)
        assertEquals(0 to 0, p.step(onA, false, listOf(moved)).clicked)
        now += 300
        p.step(onA, true)
        val changed = panel.copy(buttons = buttons + PokeButton(RectM(0.5f, 0.5f, 0.6f, 0.6f)))
        assertEquals(PressPhase.NEAR, p.step(onA, true, listOf(changed)).targets[0].visuals[0].phase)
        assertNull(p.step(onA, false, listOf(changed)).clicked)
    }

    @Test fun handUpdateUsesHandRayAndPinch() {
        val head = Pose3(eye)
        val config = FarPointerConfig(ray = HandRayConfig(smoothingHalfLifeMs = 0))
        val p = FarPointer(config)
        // A knuckle on the line from its own pivot to button A's centre.
        val target = Vec3(-0.07f, 1.6f, -1.5f)
        var knuckle = Vec3(0.15f, 1.35f, -0.45f)
        repeat(20) {
            val pivot = HandRay.pivot(knuckle, head, HandSide.RIGHT, config.ray)
            knuckle = pivot + (target - pivot).normalized() * 0.4f
        }
        fun hand(gap: Float) = HandFrame(HandSide.RIGHT, true, mapOf(
            HandJoint.INDEX_PROXIMAL to Pose3(knuckle), HandJoint.PALM to Pose3(knuckle + Vec3(0f, 0f, 0.03f)),
            HandJoint.INDEX_TIP to Pose3(knuckle + Vec3(0f, -0.03f, -0.05f)),
            HandJoint.THUMB_TIP to Pose3(knuckle + Vec3(gap, -0.03f, -0.05f)),
        ))
        now += 16; val hover = p.update(hand(0.06f), head, listOf(panel), now)
        assertEquals(PressPhase.NEAR, hover.targets[0].visuals[0].phase); assertTrue(!hover.pinching)
        now += 16; assertEquals(PressPhase.PRESSED, p.update(hand(0.005f), head, listOf(panel), now).targets[0].visuals[0].phase)
        now += 16; assertEquals(0 to 0, p.update(hand(0.06f), head, listOf(panel), now).clicked)
        // A lost hand while pinched cancels: no click.
        now += 300; p.update(hand(0.005f), head, listOf(panel), now)
        now += 16; assertNull(p.update(null, head, listOf(panel), now).clicked)
    }
}
