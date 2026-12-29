// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.input.FarPointer
import com.datamesh.xr.toolkit.input.FarPointerResult
import com.datamesh.xr.toolkit.input.FarTarget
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
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [InputArbiter] between a [FarPointer] over a panel and an [ObjectManipulator] behind it, both on the same right-hand
 * ray, wired as docs/far-interaction.md describes: candidates from geometry, the owner kept while it presses, holds or
 * the hand pinches, the other engine fed the frame without the hand.
 */
class ArbitrationTest {
    private val handAt = Vec3(0.2f, 1.3f, -0.3f)
    private val ray = HandRay.compute(testHand(HandSide.RIGHT, handAt, false), HeadPose.DEFAULT)!!
    private val button = PokeButton(RectM(-0.1f, -0.1f, 0.1f, 0.1f))
    private val bounds = RectM(-0.2f, -0.15f, 0.2f, 0.15f)
    private val panel = FarTarget(Pose3(ray.at(0.8f)), listOf(button), bounds)

    /**
     * One run, frame by frame with the right hand's [pinches], the panel pointer seeing [targets] (by frame index).
     * With an [arbiter], each frame's candidates come from geometry on the whole frame (so an engine that does not see
     * the hand can still win it), "engaged" from the previous frame's results and the hand's pinch. Returns the panel's clicks and the
     * object's phases.
     */
    private fun run(
        arbiter: InputArbiter?,
        pinches: List<Boolean> = listOf(false, false, true, true, false, false),
        objectAtM: Float = 1.5f,
        panelPriority: Int = 0,
        targets: (Int) -> List<FarTarget>,
    ): Pair<Int, List<ManipulationPhase>> {
        val pointer = FarPointer()
        val pinch = PinchRecognizer()
        val obj = ObjectManipulator(ManipulationTransform(Pose3(ray.at(objectAtM))), Vec3(0.1f, 0.1f, 0.1f))
        var last: FarPointerResult? = null
        var lastObj: ManipulationState? = null
        var clicks = 0
        val phases = mutableListOf<ManipulationPhase>()
        for ((i, pinching) in pinches.withIndex()) {
            val frame = HandsFrame(right = testHand(HandSide.RIGHT, handAt, pinching), head = HeadPose.DEFAULT, timeMs = 100L * (i + 1))
            val list = targets(i)
            var forPointer = frame
            var forObject = frame
            if (arbiter != null) {
                val handRay = HandRay.compute(frame.right, frame.head)
                val handPinching = pinch.update(frame.right)
                val panelHit = handRay?.let { FarPointer.hitTest(it, list) }
                val objectM = handRay?.let { obj.rayHit(it) }
                // Just off the object while the fingers close (its far-grab grace): keep claiming, so it still sees the pinch.
                val objectGrace = objectM == null && handRay != null && obj.farGrabGrace(HandSide.RIGHT, handRay, frame.timeMs)
                val pressing = last?.targets?.any { r -> r.visuals.any { it.phase == PressPhase.PRESSED } } == true
                val holding = lastObj?.grabbing?.contains(HandSide.RIGHT) == true
                val owner = arbiter.owner(HandSide.RIGHT)
                // The owner keeps the hand while it presses, holds or the hand pinches, so a new owner never gets a
                // pinch it did not see start.
                fun pointerTurn() {
                    val engaged = pressing || (owner == pointer && handPinching)
                    if (panelHit != null || engaged) arbiter.claim(HandSide.RIGHT, pointer, panelPriority, panelHit?.distanceM ?: 0f, engaged)
                    else arbiter.release(HandSide.RIGHT, pointer)
                }
                fun objectTurn() {
                    val engaged = holding || (owner == obj && handPinching)
                    if (objectM != null || objectGrace || engaged) arbiter.claim(HandSide.RIGHT, obj, 0, objectM ?: 0f, engaged)
                    else arbiter.release(HandSide.RIGHT, obj)
                }
                // The current owner first, so its engaged state is up to date before the others claim.
                if (owner == obj) { objectTurn(); pointerTurn() } else { pointerTurn(); objectTurn() }
                forPointer = arbiter.frameFor(pointer, frame)
                forObject = arbiter.frameFor(obj, frame)
            }
            val r = pointer.update(forPointer.right, forPointer.head, list, frame.timeMs)
            val s = obj.update(forObject)
            if (r.clicked != null) clicks++
            phases += s.phase
            last = r
            lastObj = s
        }
        return clicks to phases
    }

    @Test fun withoutTheArbiterOnePinchActivatesBoth() {
        val (clicks, phases) = run(arbiter = null) { listOf(panel) }
        assertEquals(1, clicks)
        assertTrue("the object is grabbed through the panel", ManipulationPhase.FAR in phases)
    }

    @Test fun thePanelInFrontOwnsTheHandAndTheObjectStaysPut() {
        val arbiter = InputArbiter()
        val (clicks, phases) = run(arbiter) { listOf(panel) }
        assertEquals(1, clicks)
        assertEquals(List(phases.size) { ManipulationPhase.IDLE }, phases)
        // After the release the pointer still hovers the panel, so it keeps the hand.
        assertTrue(arbiter.owner(HandSide.RIGHT) is FarPointer)
    }

    @Test fun anObjectInFrontOfAPanelWinsAtTheSamePriority() {
        // The object 0.5 m along the ray, the panel behind it at 0.8 m: with equal priorities the nearer hit wins.
        val (clicks, phases) = run(InputArbiter(), objectAtM = 0.5f) { listOf(panel) }
        assertEquals(0, clicks)
        assertTrue(ManipulationPhase.FAR in phases)
    }

    @Test fun aHigherPriorityPanelBehindAnObjectStillWins() {
        // Priority beats distance: a panel given a higher priority takes the hand through the object in front of it.
        // Keep higher priorities for UI that floats in front of everything (a hand menu, a dialog).
        val (clicks, phases) = run(InputArbiter(), objectAtM = 0.5f, panelPriority = 10) { listOf(panel) }
        assertEquals(1, clicks)
        assertEquals(List(phases.size) { ManipulationPhase.IDLE }, phases)
    }

    @Test fun aPanelThatAppearsInFrontOfAHoveredObjectTakesTheHand() {
        val arbiter = InputArbiter()
        // The object alone is hovered for two frames and owns the hand; then the panel appears in front; then a pinch.
        val (clicks, phases) = run(arbiter, listOf(false, false, false, false, true, true, false, false)) { i ->
            if (i < 2) emptyList() else listOf(panel)
        }
        assertEquals(1, clicks)
        assertEquals(List(phases.size) { ManipulationPhase.IDLE }, phases)
    }

    @Test fun aHeldObjectKeepsTheHandWhenAPanelAppearsInFront() {
        val arbiter = InputArbiter()
        // The object is grabbed with no panel around; the panel then appears in front while the pinch is held.
        val (clicks, phases) = run(arbiter, listOf(false, true, true, true, false, false)) { i ->
            if (i < 2) emptyList() else listOf(panel)
        }
        assertEquals("the panel never sees the held pinch", 0, clicks)
        assertEquals(listOf(ManipulationPhase.IDLE, ManipulationPhase.FAR, ManipulationPhase.FAR, ManipulationPhase.FAR), phases.take(4))
    }

    @Test fun aPinchHeldWhileOwnershipWouldChangeNeverReachesTheNewOwner() {
        val arbiter = InputArbiter()
        // A pinch starts on the panel between its buttons (no press), then the panel goes away while the pinch is
        // held: the object behind must not be grabbed by a pinch it did not see start.
        val blank = FarTarget(panel.pose, listOf(PokeButton(RectM(0.15f, 0.1f, 0.19f, 0.14f))), bounds)
        val (_, phases) = run(arbiter, listOf(false, true, true, true, false, false)) { i -> if (i < 2) listOf(blank) else emptyList() }
        assertEquals(List(phases.size) { ManipulationPhase.IDLE }, phases)
    }

    @Test fun aSystemPanelStandInOccludesTargetsAndTheObjectBehind() {
        // The system panel as an occluder: a FarTarget with no buttons and bounds, in front of an app target.
        val occluder = FarTarget(Pose3(ray.at(0.6f)), emptyList(), bounds)
        val appTarget = FarTarget(Pose3(ray.at(1.0f)), listOf(button), bounds)
        val hit = FarPointer().update(ray, false, listOf(appTarget, occluder), 0L).hit!!
        assertEquals(1, hit.target)
        assertNull(hit.button)
        val (clicks, phases) = run(InputArbiter()) { listOf(appTarget, occluder) }
        assertEquals("the ray stops at the system panel", 0, clicks)
        assertEquals(List(phases.size) { ManipulationPhase.IDLE }, phases)
    }
}
