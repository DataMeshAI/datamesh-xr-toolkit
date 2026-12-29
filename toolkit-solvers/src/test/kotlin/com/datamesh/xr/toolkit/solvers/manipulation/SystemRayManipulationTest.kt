// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import androidx.xr.runtime.math.Vector3
import androidx.xr.scenecore.InputEvent
import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandRay
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.testing.Recordings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Far grabs driven by the system's pointer events ([ObjectManipulator.systemRay]): event sequences to phases. */
class SystemRayManipulationTest {
    private val eye = HeadPose.DEFAULT.position
    /** The system ray's origin: between thumb and index of a right hand held low and forward. */
    private val origin = Vec3(0.2f, 1.3f, -0.3f)
    private val centre = Vec3(0f, 1.4f, -1.5f)
    private val half = Vec3(0.085f, 0.06f, 0.045f)
    private var now = 0L

    private fun manipulator(input: SystemRayInput = SystemRayInput()) =
        ObjectManipulator(ManipulationTransform(Pose3(centre)), half).also { it.systemRay = input }

    private fun ObjectManipulator.feed(left: HandFrame? = null, right: HandFrame? = null): ManipulationState {
        now += 16
        return update(HandsFrame(left, right, HeadPose.DEFAULT, now))
    }

    private fun toward(from: Vec3, at: Vec3) = (at - from).normalized()

    private fun SystemRayInput.send(action: SystemRayAction, from: Vec3 = origin, at: Vec3 = centre, side: HandSide = HandSide.RIGHT) =
        onEvent(side, action, from, toward(from, at), now)

    @Test fun downMoveUpDragsTheObjectWithNoHandTracking() {
        val input = SystemRayInput()
        val m = manipulator(input)
        input.send(SystemRayAction.HOVER_ENTER)
        val hover = m.feed()
        assertEquals(ManipulationPhase.IDLE, hover.phase)
        assertEquals(setOf(HandSide.RIGHT), hover.hovered)
        input.send(SystemRayAction.DOWN)
        val grabbed = m.feed()
        assertEquals(ManipulationPhase.FAR, grabbed.phase)
        assertTrue(grabbed.started)
        assertEquals(setOf(HandSide.RIGHT), grabbed.grabbing)
        // The ray turns to the right: the object slides with it, at the same distance.
        val right = centre + Vec3(0.3f, 0f, 0f)
        input.send(SystemRayAction.MOVE, at = right)
        val moved = m.feed()
        assertEquals(ManipulationPhase.FAR, moved.phase)
        assertTrue("moved right: ${moved.transform.pose.position}", moved.transform.pose.position.x > 0.2f)
        assertEquals(centre.distanceTo(origin), moved.transform.pose.position.distanceTo(origin), 0.02f)
        input.send(SystemRayAction.UP, at = right)
        val released = m.feed()
        assertEquals(ManipulationPhase.IDLE, released.phase)
        assertTrue(released.ended)
        // It stays where it was let go.
        assertVec(moved.transform.pose.position, released.transform.pose.position)
    }

    @Test fun movingTheHandAwayFromTheEyePushesAndTowardItPulls() {
        val input = SystemRayInput()
        val m = manipulator(input)
        input.send(SystemRayAction.DOWN)
        m.feed()
        val start = centre.distanceTo(eye)
        val away = origin + (origin - eye).normalized() * 0.05f
        input.send(SystemRayAction.MOVE, from = away)
        val pushed = m.feed()
        assertTrue("pushed: ${pushed.transform.pose.position.distanceTo(eye)} > $start", pushed.transform.pose.position.distanceTo(eye) > start + 0.05f)
        val back = origin + (eye - origin).normalized() * 0.05f
        input.send(SystemRayAction.MOVE, from = back)
        val pulled = m.feed()
        assertTrue("pulled: ${pulled.transform.pose.position.distanceTo(eye)} < $start", pulled.transform.pose.position.distanceTo(eye) < start - 0.05f)
    }

    @Test fun theAppDrawsNoSecondCursorWhereTheSystemDrawsItsOwn() {
        val input = SystemRayInput()
        val m = manipulator(input)
        input.send(SystemRayAction.HOVER_ENTER)
        val hover = m.feed()
        assertEquals(setOf(HandSide.RIGHT), hover.hovered)
        assertTrue("the system draws its cursor on the entity", hover.rayHits.isEmpty())
        val ray = Ray3(origin, toward(origin, centre))
        assertEquals("the ray in use is the system's", ray, hover.rays[HandSide.RIGHT])
        input.send(SystemRayAction.DOWN)
        val held = m.feed()
        assertEquals(ManipulationPhase.FAR, held.phase)
        assertTrue(held.rayHits.isEmpty())
        // Asked for: where the system's ray meets the bounds.
        input.config = SystemRayConfig(drawCursor = true)
        val hit = m.feed().rayHits[HandSide.RIGHT]!!
        assertEquals("on the system's ray", 0f, (hit - ray.at((hit - origin) dot ray.direction)).length, 1e-3f)
    }

    @Test fun anActivatedInputSilencesTheToolkitsRayBeforeAnyEvent() {
        // The far-pointer recording grabs and marks its object with the toolkit's ray; activated, nothing from afar.
        val target = Vec3(0.1958f, 1.2614f, -1.5291f)
        val input = SystemRayInput().also { it.activate() }
        assertTrue(input.active)
        val m = ObjectManipulator(ManipulationTransform(Pose3(target)), Vec3(0.1f, 0.1f, 0.02f)).also { it.systemRay = input }
        val states = Recordings.frames("far-pointer").map { m.update(it) }
        assertTrue(states.none { it.phase == ManipulationPhase.FAR || it.rayHits.isNotEmpty() || it.hovered.isNotEmpty() })
    }

    @Test fun theToolkitsRayNoLongerGrabsFromAfarOnceTheSystemsPointerIsActive() {
        // The far-pointer recording grabs its panel's object with the toolkit's ray (the allocation budget's workload).
        val target = Vec3(0.1958f, 1.2614f, -1.5291f)
        fun phases(m: ObjectManipulator) = Recordings.frames("far-pointer").map { m.update(it) }
        val own = phases(ObjectManipulator(ManipulationTransform(Pose3(target)), Vec3(0.1f, 0.1f, 0.02f)))
        assertTrue(own.any { it.phase == ManipulationPhase.FAR })
        assertTrue(own.any { it.rayHits.isNotEmpty() })
        // Inactive (no event yet): the same as without.
        val waiting = ObjectManipulator(ManipulationTransform(Pose3(target)), Vec3(0.1f, 0.1f, 0.02f)).also { it.systemRay = SystemRayInput() }
        assertEquals(own.map { it.phase }, phases(waiting).map { it.phase })
        // Active (the system's ray has been elsewhere on the object and left): no far grab, no hover, no dot from the toolkit.
        val input = SystemRayInput().also { it.onEvent(HandSide.RIGHT, SystemRayAction.HOVER_EXIT, origin, Vec3.FORWARD, -10_000L) }
        val served = phases(ObjectManipulator(ManipulationTransform(Pose3(target)), Vec3(0.1f, 0.1f, 0.02f)).also { it.systemRay = input })
        assertTrue(served.none { it.phase == ManipulationPhase.FAR })
        assertTrue(served.none { it.rayHits.isNotEmpty() })
        assertTrue(served.none { it.hovered.isNotEmpty() })
    }

    /** A right hand whose toolkit `HandRay` points at [centre] from [at], pinching or not. */
    private fun aimingHand(at: Vec3, pinching: Boolean): HandFrame {
        val open = testHand(HandSide.RIGHT, at, false)
        val r = HandRay.compute(open, HeadPose.DEFAULT)!!
        return testHand(HandSide.RIGHT, at, pinching).also { require(r.direction != Vec3.ZERO) }
    }

    @Test fun aSystemPressThenTheHandsOwnPinchIsOneGrab() {
        val input = SystemRayInput()
        val m = manipulator(input)
        input.send(SystemRayAction.DOWN)
        val a = m.feed(right = aimingHand(origin, false))
        assertTrue(a.started)
        // The toolkit sees the same pinch 180 ms later, and its end: neither starts or ends anything.
        var started = 0
        var ended = 0
        repeat(10) { m.feed(right = aimingHand(origin, true)).let { if (it.started) started++; if (it.ended) ended++ } }
        repeat(5) { m.feed(right = aimingHand(origin, false)).let { if (it.started) started++; if (it.ended) ended++ } }
        assertEquals(0, started)
        assertEquals("the hand's pinch does not end the system's grab", 0, ended)
        assertEquals(ManipulationPhase.FAR, m.feed(right = aimingHand(origin, false)).phase)
        input.send(SystemRayAction.UP)
        assertTrue(m.feed(right = aimingHand(origin, false)).ended)
    }

    @Test fun aSystemPressAtTheObjectIsLeftToTheNearGrab() {
        val input = SystemRayInput()
        val m = manipulator(input)
        val at = centre + Vec3(half.x + 0.01f, 0f, 0f)
        input.send(SystemRayAction.DOWN, from = at)
        val pressed = m.feed(right = testHand(HandSide.RIGHT, at, false))
        assertEquals(ManipulationPhase.IDLE, pressed.phase)
        val near = m.feed(right = testHand(HandSide.RIGHT, at, true))
        assertEquals(ManipulationPhase.NEAR, near.phase)
        input.send(SystemRayAction.UP, from = at)
        assertEquals("the system's release does not end the near grab", ManipulationPhase.NEAR, m.feed(right = testHand(HandSide.RIGHT, at, true)).phase)
        assertEquals(ManipulationPhase.IDLE, m.feed(right = testHand(HandSide.RIGHT, at, false)).phase)
    }

    @Test fun aNearGrabFirstIgnoresTheSystemsPress() {
        val input = SystemRayInput()
        val m = manipulator(input)
        val at = centre + Vec3(half.x + 0.01f, 0f, 0f)
        m.feed(right = testHand(HandSide.RIGHT, at, false))
        assertEquals(ManipulationPhase.NEAR, m.feed(right = testHand(HandSide.RIGHT, at, true)).phase)
        input.send(SystemRayAction.DOWN, from = origin)
        val s = m.feed(right = testHand(HandSide.RIGHT, at, true))
        assertEquals(ManipulationPhase.NEAR, s.phase)
        assertFalse(s.started)
    }

    @Test fun aSystemGrabAndTheOtherHandsNearPinchScaleTogether() {
        val input = SystemRayInput()
        val m = manipulator(input)
        input.send(SystemRayAction.DOWN)
        assertEquals(ManipulationPhase.FAR, m.feed().phase)
        val leftAt = centre + Vec3(-half.x - 0.01f, 0f, 0f)
        m.feed(left = testHand(HandSide.LEFT, leftAt, false))
        val both = m.feed(left = testHand(HandSide.LEFT, leftAt, true))
        assertEquals(ManipulationPhase.TWO_HANDED, both.phase)
        assertEquals(setOf(HandSide.LEFT, HandSide.RIGHT), both.grabbing)
        // The left hand moves away from the right hand's ray origin: the object grows.
        val apart = leftAt + (leftAt - origin).normalized() * 0.3f
        val scaled = m.feed(left = testHand(HandSide.LEFT, apart, true))
        assertTrue("scaled up: ${scaled.transform.scale}", scaled.transform.scale > 1.1f)
        // The left hand lets go: the system's hand holds on alone.
        val one = m.feed(left = testHand(HandSide.LEFT, apart, false))
        assertEquals(ManipulationPhase.FAR, one.phase)
        assertEquals(scaled.transform.scale, one.transform.scale, 1e-4f)
        input.send(SystemRayAction.UP)
        assertEquals(ManipulationPhase.IDLE, m.feed().phase)
    }

    @Test fun twoSystemPointersHoldItWithTwoHands() {
        val input = SystemRayInput()
        val m = manipulator(input)
        val leftOrigin = Vec3(-0.2f, 1.3f, -0.3f)
        input.send(SystemRayAction.DOWN)
        input.send(SystemRayAction.DOWN, from = leftOrigin, side = HandSide.LEFT)
        val both = m.feed()
        assertEquals(ManipulationPhase.TWO_HANDED, both.phase)
        input.send(SystemRayAction.UP, from = leftOrigin, side = HandSide.LEFT)
        assertEquals(ManipulationPhase.FAR, m.feed().phase)
    }

    @Test fun aTapBetweenTwoFramesGrabsNothingAndSticksNot() {
        val input = SystemRayInput()
        val m = manipulator(input)
        input.send(SystemRayAction.DOWN)
        input.send(SystemRayAction.UP)
        val s = m.feed()
        assertEquals(ManipulationPhase.IDLE, s.phase)
        assertFalse(s.started)
        assertEquals(ManipulationPhase.IDLE, m.feed().phase)
    }

    @Test fun cancelReleases() {
        val input = SystemRayInput()
        val m = manipulator(input)
        input.send(SystemRayAction.DOWN)
        m.feed()
        input.send(SystemRayAction.CANCEL)
        assertTrue(m.feed().ended)
    }

    @Test fun eventsThatStopReleaseAfterThePressTimeout() {
        val input = SystemRayInput(SystemRayConfig(pressTimeoutMs = 300L))
        val m = manipulator(input)
        input.send(SystemRayAction.DOWN)
        m.feed()
        repeat(15) { assertEquals(ManipulationPhase.FAR, m.feed().phase) } // 240 ms without an event
        repeat(5) { m.feed() }
        assertEquals(ManipulationPhase.IDLE, m.feed().phase)
        // Without a timeout (the default) it holds until the release.
        val held = SystemRayInput()
        val n = manipulator(held)
        held.send(SystemRayAction.DOWN)
        repeat(100) { n.feed() }
        assertEquals(ManipulationPhase.FAR, n.feed().phase)
    }

    @Test fun theHoverHoldsThroughTheSystemsExitAndEnterFlicker() {
        val input = SystemRayInput()
        val m = manipulator(input)
        input.send(SystemRayAction.HOVER_ENTER)
        m.feed()
        // An exit, and on the Aura a new enter a millisecond later.
        input.send(SystemRayAction.HOVER_EXIT)
        assertEquals(setOf(HandSide.RIGHT), m.feed().hovered)
        input.send(SystemRayAction.HOVER_ENTER)
        assertEquals(setOf(HandSide.RIGHT), m.feed().hovered)
        // A real exit: hovered for hoverHoldMs (100), then not.
        input.send(SystemRayAction.HOVER_EXIT)
        repeat(5) { assertEquals(setOf(HandSide.RIGHT), m.feed().hovered) }
        repeat(3) { m.feed() }
        assertTrue(m.feed().hovered.isEmpty())
    }

    @Test fun aPressAfterTheExitBeforeItStillGrabs() {
        // On the Aura a hover exit came a millisecond before the press.
        val input = SystemRayInput()
        val m = manipulator(input)
        input.send(SystemRayAction.HOVER_ENTER)
        m.feed()
        input.send(SystemRayAction.HOVER_EXIT)
        input.send(SystemRayAction.DOWN)
        assertEquals(ManipulationPhase.FAR, m.feed().phase)
    }

    @Test fun releaseLetsGoOfASystemGrab() {
        val input = SystemRayInput()
        val m = manipulator(input)
        input.send(SystemRayAction.DOWN)
        m.feed()
        m.release()
        assertEquals(ManipulationPhase.IDLE, m.feed().phase)
        // The same press does not grab again.
        input.send(SystemRayAction.MOVE)
        assertEquals(ManipulationPhase.IDLE, m.feed().phase)
    }

    @Test fun clearMakesItInactive() {
        val input = SystemRayInput()
        assertFalse(input.active)
        input.send(SystemRayAction.HOVER_ENTER)
        assertTrue(input.active)
        assertTrue(input.isHovering(HandSide.RIGHT, now))
        input.clear()
        assertFalse(input.active)
        assertNull(input.ray(HandSide.RIGHT))
        assertFalse(input.isHovering(HandSide.RIGHT, now))
    }

    @Test fun sceneCoreEventsMapToHandsAndActions() {
        val input = SystemRayInput()
        fun event(pointer: InputEvent.Pointer, action: InputEvent.Action, t: Long) =
            InputEvent(InputEvent.Source.HANDS, pointer, t, Vector3(0f, 1.3f, 0f), Vector3(0f, 0f, -2f), action)
        assertTrue(input.onEvent(event(InputEvent.Pointer.LEFT, InputEvent.Action.DOWN, 5L)))
        assertTrue(input.isPressed(HandSide.LEFT, 5L))
        assertFalse(input.isPressed(HandSide.RIGHT, 5L))
        assertEquals(Ray3(Vec3(0f, 1.3f, 0f), Vec3(0f, 0f, -1f)), input.ray(HandSide.LEFT))
        // A mouse (or gaze and pinch) has no hand: it acts as the right.
        assertTrue(input.onEvent(event(InputEvent.Pointer.DEFAULT, InputEvent.Action.HOVER_MOVE, 6L)))
        assertTrue(input.isHovering(HandSide.RIGHT, 6L))
        assertTrue(input.onEvent(event(InputEvent.Pointer.LEFT, InputEvent.Action.UP, 7L)))
        assertFalse(input.isPressed(HandSide.LEFT, 7L))
    }
}
