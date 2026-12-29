// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.input.FarPointer
import com.datamesh.xr.toolkit.input.FarPointerResult
import com.datamesh.xr.toolkit.input.FarTarget
import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandRay
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.input.PinchRecognizer
import com.datamesh.xr.toolkit.input.PokeButton
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.interaction.InputArbiter
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.acos

/**
 * Far grabs of a small object at a distance, with the hand ray drifting while the fingers close: the ray is on the
 * object (the cursor is drawn there) until the pinch is nearly closed, then slips off it by a few degrees on the frame
 * the pinch is recognised. The object is the sample's bench vice (17 by 12 by 9 cm) at about 1.4 m, with the sample's
 * 1.5 degrees of ray padding.
 */
class FarGrabAcquisitionTest {
    private val half = Vec3(0.085f, 0.061f, 0.043f)
    private val handAt = Vec3(0.2f, 1.3f, -0.3f)

    /** A hand like [testHand], with its thumb and index tips [gapM] apart. */
    private fun hand(at: Vec3, gapM: Float): HandFrame {
        fun p(local: Vec3) = Pose3(at + local, Quat.IDENTITY)
        return HandFrame(HandSide.RIGHT, true, mapOf(
            HandJoint.THUMB_TIP to p(Vec3(-gapM / 2, 0f, 0f)),
            HandJoint.INDEX_TIP to p(Vec3(gapM / 2, 0f, 0f)),
            HandJoint.INDEX_PROXIMAL to p(Vec3(0f, 0.02f, 0.05f)),
            HandJoint.PALM to p(Vec3(0f, 0.03f, 0.07f)),
            HandJoint.WRIST to p(Vec3(0f, 0.03f, 0.1f)),
        ))
    }

    private fun frame(t: Long, right: HandFrame?) = HandsFrame(null, right, HeadPose.DEFAULT, t)

    /**
     * The object 1.4 m along the resting hand's ray, its centre [offDeg] degrees to the right of the ray (seen from the
     * ray's origin): the ray passes inside the padded bounds near their left edge.
     */
    private fun target(offDeg: Float = 4f): ObjectManipulator {
        val ray = HandRay.compute(hand(handAt, 0.05f), HeadPose.DEFAULT)!!
        val dir = Quat.axisAngle(Vec3.UP, -deg(offDeg)).rotate(ray.direction)
        return ObjectManipulator(ManipulationTransform(Pose3(ray.origin + dir * 1.4f)), half).also { it.rayPaddingDeg = 1.5f }
    }

    /** The angle between the rays of a hand at [a] and at [b], degrees. */
    private fun rayTurnDeg(a: Vec3, b: Vec3): Float {
        val ra = HandRay.compute(hand(a, 0.05f), HeadPose.DEFAULT)!!
        val rb = HandRay.compute(hand(b, 0.05f), HeadPose.DEFAULT)!!
        return Math.toDegrees(acos((ra.direction dot rb.direction).coerceIn(-1f, 1f).toDouble())).toFloat()
    }

    /** Sideways drift of the knuckle while the pinch closes, metres: about 2.6 degrees of ray, to the left. */
    private val drift = Vec3(-0.009f, 0f, 0f)

    /**
     * Hovers for [hoverFrames] at 60 Hz with the fingers open, then closes the pinch over five frames while the hand
     * drifts by [drift] (proportionally), then holds the pinch for [holdFrames]. Returns every frame's state.
     */
    private fun hoverThenPinch(m: ObjectManipulator, drift: Vec3 = this.drift, hoverFrames: Int = 20, holdFrames: Int = 10,
                               pauseFrames: Int = 0): List<ManipulationState> {
        val out = ArrayList<ManipulationState>()
        var t = 0L
        repeat(hoverFrames) { out += m.update(frame(t, hand(handAt, 0.05f))); t += 16 }
        // The fingers close 5 cm -> 0.8 cm; the pinch (below 2 cm) is recognised on the last of these frames.
        val gaps = floatArrayOf(0.042f, 0.034f, 0.027f, 0.021f, 0.008f)
        for (k in gaps.indices) {
            val f = (k + 1).toFloat() / gaps.size
            val gap = if (k == gaps.size - 1 && pauseFrames > 0) 0.021f else gaps[k]
            out += m.update(frame(t, hand(handAt + drift * f, gap))); t += 16
        }
        // Optionally wait with the fingers almost closed before the pinch is recognised.
        repeat(pauseFrames) { out += m.update(frame(t, hand(handAt + drift, 0.021f))); t += 16 }
        if (pauseFrames > 0) { out += m.update(frame(t, hand(handAt + drift, 0.008f))); t += 16 }
        repeat(holdFrames) { out += m.update(frame(t, hand(handAt + drift, 0.008f))); t += 16 }
        return out
    }

    @Test fun theScenarioIsRealistic() {
        // The ray turns a few degrees while the fingers close...
        val turn = rayTurnDeg(handAt, handAt + drift)
        assertTrue("drift $turn deg", turn in 2f..3.5f)
        // ...and the ray is on the object (cursor drawn) while hovering, off it on the frame the pinch is recognised.
        val m = target()
        m.farGrabGraceMs = 0L
        val s = hoverThenPinch(m)
        assertTrue(HandSide.RIGHT in s[19].hovered && HandSide.RIGHT in s[19].rayHits)
        val pinchFrame = s[24]
        assertTrue(HandSide.RIGHT !in pinchFrame.rayHits)
    }

    @Test fun aPinchThatDriftsOffTheHoveredObjectStillGrabsIt() {
        val m = target()
        val s = hoverThenPinch(m)
        assertTrue(HandSide.RIGHT in s[19].rayHits)
        assertEquals(ManipulationPhase.FAR, s[24].phase)
        assertTrue(s[24].started)
        assertEquals(ManipulationPhase.FAR, s.last().phase)
    }

    @Test fun theGrabStartsFromTheRayAsItIsSoTheObjectDoesNotJump() {
        val m = target()
        val before = m.transform
        val s = hoverThenPinch(m)
        assertEquals(ManipulationPhase.FAR, s[24].phase)
        assertVec(before.pose.position, s[24].transform.pose.position, 1e-5f)
    }

    @Test fun withoutTheGraceTheDriftingPinchMisses() {
        // The behaviour before 0.9.1, and with farGrabGraceMs = 0.
        val m = target()
        m.farGrabGraceMs = 0L
        assertTrue(hoverThenPinch(m).all { it.phase == ManipulationPhase.IDLE })
    }

    @Test fun aPinchAfterTheGraceDoesNotGrab() {
        // The fingers stop just short of a pinch for 15 frames (240 ms) off the object, then close.
        val m = target()
        assertTrue(hoverThenPinch(m, pauseFrames = 15).all { it.phase == ManipulationPhase.IDLE })
    }

    @Test fun aRayFlickedAwayDoesNotGrabTheObjectItLeft() {
        // The ray turns away by almost 9 degrees while the fingers close (onto something else): beyond farGrabGraceDeg.
        val flick = Vec3(-0.05f, 0f, 0f)
        assertTrue(rayTurnDeg(handAt, handAt + flick) > 8.5f)
        val m = target()
        assertTrue(hoverThenPinch(m, drift = flick).all { it.phase == ManipulationPhase.IDLE })
        // With a wider angle it would.
        val wide = target().also { it.farGrabGraceDeg = 15f }
        assertEquals(ManipulationPhase.FAR, hoverThenPinch(wide, drift = flick)[24].phase)
    }

    @Test fun aPinchThatStartsAwayStillNeverGrabs() {
        // The ray never on the object: the pinch starts away, then the hand moves onto it.
        val m = target(offDeg = 15f)
        val s = hoverThenPinch(m)
        assertTrue(s.all { it.phase == ManipulationPhase.IDLE })
    }

    @Test fun farGrabOffDisablesTheGraceToo() {
        val m = target()
        m.config = m.config.copy(farGrab = false)
        assertTrue(hoverThenPinch(m).all { it.phase == ManipulationPhase.IDLE })
    }

    @Test fun farGrabGraceIsTheTestTheGrabUses() {
        val m = target()
        var t = 0L
        repeat(5) { m.update(frame(t, hand(handAt, 0.05f))); t += 16 }
        val off = HandRay.compute(hand(handAt + drift, 0.05f), HeadPose.DEFAULT)!!
        val on = HandRay.compute(hand(handAt, 0.05f), HeadPose.DEFAULT)!!
        // On the object: a real hit, not the grace.
        assertTrue(m.rayHit(on) != null && m.farGrabGrace(HandSide.RIGHT, on, t) == null)
        assertTrue(m.rayHit(off) == null)
        // In the grace: the object's distance along the ray, the projection of its centre.
        val d = m.farGrabGrace(HandSide.RIGHT, off, t)!!
        assertEquals((m.box.pose.position - off.origin) dot off.direction, d, 1e-5f)
        assertTrue(m.farGrabGrace(HandSide.RIGHT, off, t + 300) == null)
        assertTrue(m.farGrabGrace(HandSide.LEFT, off, t) == null)
        // No far grabs, no grace.
        m.config = m.config.copy(farGrab = false)
        assertTrue(m.farGrabGrace(HandSide.RIGHT, off, t) == null)
    }

    /**
     * The object in front of a large panel (a [FarPointer] target 2.5 m along the ray; with [nearPanel], a small panel
     * in front of the object where only the drifted ray meets it), both behind an [InputArbiter]
     * as docs/far-interaction.md wires them, the object claiming the hand also in its far-grab grace when [withGrace].
     * The fingers close as in [hoverThenPinch], then wait almost closed for three frames, the ray already off the object
     * and on the panel. Returns the object's phases and the panel's presses.
     */
    private fun arbitrated(withGrace: Boolean, nearPanel: Boolean = false): Pair<List<ManipulationPhase>, Int> {
        val arbiter = InputArbiter()
        val pinch = PinchRecognizer()
        val pointer = FarPointer()
        val restRay = HandRay.compute(hand(handAt, 0.05f), HeadPose.DEFAULT)!!
        val panel = if (!nearPanel) FarTarget(Pose3(restRay.at(2.5f)), listOf(PokeButton(RectM(-1f, -1f, 1f, 1f))), RectM(-1f, -1f, 1f, 1f))
        else {
            // A 6 cm panel 0.8 m out, 2 cm left of where the drifted ray passes: the resting ray misses it (about 6 cm
            // to its right), the drifted ray hits it.
            val drifted = HandRay.compute(hand(handAt + drift, 0.05f), HeadPose.DEFAULT)!!
            assertTrue(restRay.at(0.8f).distanceTo(drifted.at(0.8f)) > 0.035f)
            FarTarget(Pose3(drifted.at(0.8f) - Vec3(0.02f, 0f, 0f)), listOf(PokeButton(RectM(-0.03f, -0.03f, 0.03f, 0.03f))), RectM(-0.03f, -0.03f, 0.03f, 0.03f))
        }
        val m = target()
        var last: ManipulationState? = null
        var lastPanel: FarPointerResult? = null
        val phases = ArrayList<ManipulationPhase>()
        var presses = 0
        var t = 0L
        val gaps = FloatArray(20) { 0.05f } + floatArrayOf(0.042f, 0.034f, 0.027f, 0.021f, 0.021f, 0.021f, 0.021f) + FloatArray(10) { 0.008f }
        for (i in gaps.indices) {
            val f = ((i - 19).coerceIn(0, 5)) / 5f
            val frame = frame(t, hand(handAt + drift * f, gaps[i]))
            val ray = HandRay.compute(frame.right, frame.head)
            val pinching = pinch.update(frame.right)
            val panelHit = ray?.let { FarPointer.hitTest(it, listOf(panel)) }
            val objectM = ray?.let { m.rayHit(it) ?: if (withGrace) m.farGrabGrace(HandSide.RIGHT, it, frame.timeMs) else null }
            val owner = arbiter.owner(HandSide.RIGHT)
            fun panelTurn() {
                val engaged = lastPanel?.targets?.any { r -> r.visuals.any { it.phase == PressPhase.PRESSED } } == true || (owner == pointer && pinching)
                if (panelHit != null || engaged) arbiter.claim(HandSide.RIGHT, pointer, 0, panelHit?.distanceM ?: 0f, engaged)
                else arbiter.release(HandSide.RIGHT, pointer)
            }
            fun objectTurn() {
                val engaged = last?.grabbing?.contains(HandSide.RIGHT) == true || (owner == m && pinching)
                if (objectM != null || engaged) arbiter.claim(HandSide.RIGHT, m, 0, objectM ?: 0f, engaged)
                else arbiter.release(HandSide.RIGHT, m)
            }
            if (owner == m) { objectTurn(); panelTurn() } else { panelTurn(); objectTurn() }
            val r = pointer.update(arbiter.frameFor(pointer, frame).right, frame.head, listOf(panel), frame.timeMs)
            if (r.targets[0].visuals.any { it.phase == PressPhase.PRESSED } && lastPanel?.targets?.get(0)?.visuals?.any { it.phase == PressPhase.PRESSED } != true) presses++
            last = m.update(arbiter.frameFor(m, frame))
            phases += last.phase
            lastPanel = r
            t += 16
        }
        return phases to presses
    }

    @Test fun anArbitratedObjectKeepsTheHandThroughTheGrace() {
        // Claiming from the instantaneous hit alone, the panel behind takes the hand as the ray slips off the object,
        // and the pinch presses the panel instead.
        val (before, beforePresses) = arbitrated(withGrace = false)
        assertTrue(before.all { it == ManipulationPhase.IDLE })
        assertEquals(1, beforePresses)
        // Claiming through the grace too, the object keeps the hand and the pinch grabs it.
        val (after, afterPresses) = arbitrated(withGrace = true)
        assertEquals(ManipulationPhase.FAR, after.last())
        assertEquals(0, afterPresses)
    }

    @Test fun aPanelInFrontStillWinsDuringTheGrace() {
        // A small panel 0.8 m out, in front of the object at 1.4 m, which only the drifted ray meets: as the ray slips
        // onto it, the nearer panel takes the hand from the object in its grace, and the pinch presses the panel.
        val (phases, presses) = arbitrated(withGrace = true, nearPanel = true)
        assertTrue(phases.all { it == ManipulationPhase.IDLE })
        assertEquals(1, presses)
    }
}
