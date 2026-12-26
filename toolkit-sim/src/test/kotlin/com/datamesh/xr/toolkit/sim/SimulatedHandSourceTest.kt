// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sim

import com.datamesh.xr.toolkit.input.HandAvailability
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.input.PalmUpRecognizer
import com.datamesh.xr.toolkit.input.PanelMapping
import com.datamesh.xr.toolkit.input.PinchRecognizer
import com.datamesh.xr.toolkit.input.PokeStateMachine
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SimulatedHandSourceTest {
    // A head turned 40° to the left and raised, to show the hands follow it.
    private val head = Pose3(Vec3(0.3f, 1.7f, -0.2f), Quat.axisAngle(Vec3.UP, Math.toRadians(40.0).toFloat()))

    private fun assertNear(expected: Vec3, actual: Vec3, eps: Float = 1e-4f) =
        assertTrue("expected $expected, was $actual", expected.distanceTo(actual) < eps)

    private fun instant(head: Pose3? = this.head) = SimulatedHandSource({ head }, SimHandConfig(animationMs = 0), clock = { 0L })

    /** Feeds the frames the started source emits, every tick, for [ms]. */
    private fun TestScope.feed(source: SimulatedHandSource, ms: Long, sink: (HandsFrame) -> Unit) {
        var t = 0L
        while (t < ms) { advanceTimeBy(10); runCurrent(); t += 10; sink(source.frames.value) }
    }

    @Test fun has26JointsAndFollowsTheHead() {
        val s = instant()
        s.palmUp(HandSide.LEFT)
        val f = s.frames.value
        assertEquals(26, f.left!!.joints.size); assertTrue(f.left!!.tracked); assertFalse(f.right!!.tracked)
        assertEquals(head, f.head)
        val palmInHead = HeadPose.toHead(head, f.left!![HandJoint.PALM]!!.position)
        assertNear(Vec3(-0.10f, -0.15f, -0.35f), palmInHead)
    }

    @Test fun palmUpPassesAndPalmAwayFails() = runTest {
        val s = SimulatedHandSource({ head }, clock = { testScheduler.currentTime })
        s.start(backgroundScope)
        assertEquals(HandAvailability.RUNNING, s.availability.value)
        s.palmUp(HandSide.RIGHT)
        val r = PalmUpRecognizer()
        var shownAt = -1L
        // Only the frames the source emitted: the dwell must complete on its own ticks, after the 250 ms move ends.
        feed(s, 1000) { f -> if (r.update(f).shown && shownAt < 0) shownAt = f.timeMs }
        assertTrue("palm-up shown, at $shownAt", shownAt in 300..700)
        assertEquals(HandSide.RIGHT, r.state.side)
        // The palm faces the eye squarely, fingers open.
        val palm = s.frames.value.right!![HandJoint.PALM]!!
        assertEquals(0f, PalmUpRecognizer.palmFacingAngleDeg(palm, head.position), 1f)

        s.palmAway(HandSide.RIGHT)
        feed(s, 1500) { r.update(it) }
        assertFalse(r.state.shown)
        assertEquals(180f, PalmUpRecognizer.palmFacingAngleDeg(s.frames.value.right!![HandJoint.PALM]!!, head.position), 1f)
        s.stop()
        assertEquals(HandAvailability.OFF, s.availability.value)
    }

    @Test fun hidingTheOnlyHandHidesTheMenuAfterGrace() = runTest {
        val s = SimulatedHandSource({ head }, clock = { testScheduler.currentTime })
        s.start(backgroundScope)
        s.palmUp(HandSide.LEFT)
        val r = PalmUpRecognizer()
        feed(s, 800) { r.update(it) }
        assertTrue(r.state.shown)
        s.hide(HandSide.LEFT) // no hand shown any more: the ticker must keep going for the grace period to run out
        feed(s, 1000) { r.update(it) }
        assertFalse(r.state.shown)
        s.stop()
    }

    @Test fun leftHandToo() {
        val s = instant()
        s.palmUp(HandSide.LEFT)
        val r = PalmUpRecognizer()
        r.update(s.frames.value.copy(timeMs = 0))
        assertEquals(HandSide.LEFT, r.update(s.frames.value.copy(timeMs = 300)).side)
        // Mirror image: the left thumb is on the user's left of the palm when it faces them.
        val f = s.frames.value.left!!
        val thumbX = HeadPose.toHead(head, f[HandJoint.THUMB_TIP]!!.position).x
        val palmX = HeadPose.toHead(head, f[HandJoint.PALM]!!.position).x
        assertTrue(thumbX < palmX)
    }

    @Test fun jointRotationsAreUnitAndFingersPointAlongMinusZ() {
        val s = instant(); s.palmAway(HandSide.LEFT); s.pointer(HandSide.RIGHT)
        for (hand in listOf(s.frames.value.left!!, s.frames.value.right!!)) {
            for ((_, p) in hand.joints) {
                val q = p.rotation
                assertEquals(1f, q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w, 1e-3f)
            }
            // The index distal joint's −Z points at the tip.
            val d = hand[HandJoint.INDEX_DISTAL]!!; val tip = hand[HandJoint.INDEX_TIP]!!
            assertNear((tip.position - d.position).normalized(), d.forward, 1e-3f)
        }
    }

    @Test fun pointerAtPutsTheIndexTipOnThePoint() {
        val s = instant()
        val p = Vec3(0.1f, 1.5f, -0.6f)
        s.pointerAt(HandSide.RIGHT, p)
        val hand = s.frames.value.right!!
        assertNear(p, hand[HandJoint.INDEX_TIP]!!.position)
        // Pointing: the index straight out, the middle finger curled in.
        val palm = hand[HandJoint.PALM]!!.position
        assertTrue(hand[HandJoint.INDEX_TIP]!!.position.distanceTo(palm) > 0.1f)
        assertTrue(hand[HandJoint.MIDDLE_TIP]!!.position.distanceTo(palm) < 0.06f)
        assertFalse(PinchRecognizer().update(hand))
    }

    @Test fun pokeToAnimatesThenLandsAndNudgeMovesInHeadFrame() {
        var now = 0L
        val s = SimulatedHandSource({ head }, clock = { now })
        val a = Vec3(0.2f, 1.5f, -0.6f); val b = Vec3(0.25f, 1.55f, -0.62f)
        s.pointerAt(HandSide.RIGHT, a) // from hidden: snaps
        assertNear(a, s.frames.value.right!![HandJoint.INDEX_TIP]!!.position)
        s.pokeTo(HandSide.RIGHT, b, 400)
        now = 200; s.tick()
        val mid = s.frames.value.right!![HandJoint.INDEX_TIP]!!.position
        assertTrue(mid.distanceTo(a) > 0.005f && mid.distanceTo(b) > 0.005f)
        now = 400; s.tick()
        assertNear(b, s.frames.value.right!![HandJoint.INDEX_TIP]!!.position)
        s.nudge(HandSide.RIGHT, 0f, 0f, -0.01f)
        now = 1000; s.tick()
        assertNear(b + head.rotation.rotate(Vec3(0f, 0f, -0.01f)), s.frames.value.right!![HandJoint.INDEX_TIP]!!.position)
    }

    @Test fun pressClicksAMenuButton() {
        var now = 0L
        val s = SimulatedHandSource({ head }, clock = { now })
        // A hand-menu panel 0.4 m ahead of the head, facing it (+Z toward the eye).
        val panel = head.compose(Pose3(Vec3(0f, -0.1f, -0.4f)))
        val frame = PanelMapping(HandMenuLayout.width(4), HandMenuLayout.height(4), 0.0005f)
        val rects = HandMenuLayout.buttons(4)
        val buttons = frame.buttons(rects)
        val c = rects[2]
        val target = panel.transformPoint(frame.toLocal(c.centerX, c.centerY))
        s.press(HandSide.RIGHT, target, panel.rotation.rotate(Vec3(0f, 0f, 1f)), durationMs = 900)
        val m = PokeStateMachine()
        val clicks = mutableListOf<Int>()
        while (now <= 1000) {
            s.tick()
            val tip = s.frames.value.right!![HandJoint.INDEX_TIP]!!.position
            m.update(panel.inverseTransformPoint(tip), buttons, now).clicked?.let(clicks::add)
            now += 20
        }
        assertEquals(listOf(2), clicks)
        // And the overlay's projection puts the tip back on that button (round trip).
        val projected = projectToPanel(s.frames.value.right!!.joints, panel, 0.0005f).getValue(HandJoint.INDEX_TIP)
        assertEquals(c.centerX, projected.x + frame.widthDp / 2, 0.5f)
        assertEquals(c.centerY, projected.y + frame.heightDp / 2, 0.5f)
    }

    @Test fun hideAndFallbackHead() {
        val s = instant(head = null)
        s.palmUp(HandSide.LEFT); s.pointer(HandSide.RIGHT)
        assertEquals(HeadPose.DEFAULT, s.frames.value.head)
        assertNotNull(s.frames.value.left!![HandJoint.PALM])
        s.hide(HandSide.LEFT)
        assertFalse(s.frames.value.left!!.tracked); assertTrue(s.frames.value.right!!.tracked)
        s.hideAll()
        assertFalse(s.frames.value.anyTracked)
        assertEquals(SimulatedHandSource.Gesture.HIDDEN, s.gesture(HandSide.RIGHT))
    }
}
