// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sim

import android.view.KeyEvent
import com.datamesh.xr.toolkit.input.FarPointer
import com.datamesh.xr.toolkit.input.FarTarget
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandRay
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.PinchConfig
import com.datamesh.xr.toolkit.input.PinchRecognizer
import com.datamesh.xr.toolkit.input.PokeButton
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SimAimPinchTest {
    private val head = Pose3(Vec3(0.3f, 1.7f, -0.2f), Quat.axisAngle(Vec3.UP, Math.toRadians(40.0).toFloat()))
    private var now = 0L
    private val s = SimulatedHandSource({ head }, clock = { now })

    /** Distance from [p] to the line of [ray] (in front of its origin). */
    private fun miss(ray: Ray3, p: Vec3): Float {
        val t = (p - ray.origin) dot ray.direction
        assertTrue("point is ahead of the ray", t > 0f)
        return ray.at(t).distanceTo(p)
    }

    private fun settle(ms: Long = 400) { now += ms; s.tick() }

    @Test fun aimAtPutsTheHandRayThroughThePointForEitherHand() {
        val points = listOf(Vec3(0f, 1.6f, -1.8f), Vec3(-0.8f, 1.2f, -1.5f), Vec3(-0.6f, 1.75f, -0.9f))
        for (side in HandSide.entries) for (p in points) {
            s.aimAt(side, p); settle()
            val ray = HandRay.compute(s.frames.value.hand(side), head)
            assertNotNull("$side $p: the palm must not block the ray", ray)
            assertTrue("$side $p missed by ${miss(ray!!, p)}", miss(ray, p) < 0.003f)
            assertEquals(SimulatedHandSource.Gesture.AIMING, s.gesture(side))
        }
    }

    @Test fun pinchClosesTheGapWithoutMovingTheRay() {
        val p = Vec3(0f, 1.5f, -1.8f)
        s.aimAt(HandSide.RIGHT, p); settle()
        val open = s.frames.value.right
        assertTrue("open gap ${PinchRecognizer.distance(open)}", PinchRecognizer.distance(open)!! > PinchConfig().releaseM)
        val before = HandRay.compute(open, head)!!
        s.pinch(HandSide.RIGHT, true); assertTrue(s.pinching(HandSide.RIGHT)); settle()
        val closed = s.frames.value.right
        assertTrue("closed gap ${PinchRecognizer.distance(closed)}", PinchRecognizer.distance(closed)!! < PinchConfig().pinchM)
        val after = HandRay.compute(closed, head)!!
        assertTrue(before.origin.distanceTo(after.origin) < 1e-4f && before.direction.distanceTo(after.direction) < 1e-4f)
        // Aiming elsewhere keeps the pinch (a drag); release opens it.
        s.aimAt(HandSide.RIGHT, Vec3(0.3f, 1.5f, -1.8f)); settle()
        assertTrue(PinchRecognizer.distance(s.frames.value.right)!! < PinchConfig().pinchM)
        s.pinch(HandSide.RIGHT, false); assertFalse(s.pinching(HandSide.RIGHT)); settle()
        assertTrue(PinchRecognizer.distance(s.frames.value.right)!! > PinchConfig().releaseM)
    }

    @Test fun aimPinchReleaseClicksAFarButton() {
        val panel = FarTarget(Pose3(Vec3(0f, 1.5f, -1.5f)), listOf(PokeButton(RectM(-0.05f, -0.05f, 0.05f, 0.05f))))
        val pointer = FarPointer()
        val clicks = mutableListOf<Pair<Int, Int>>()
        fun run(ms: Long) { val end = now + ms; while (now < end) { now += 16; s.tick(); val f = s.frames.value
            pointer.update(f.right, f.head, listOf(panel), f.timeMs).clicked?.let { clicks += it } } }
        s.aimAt(HandSide.RIGHT, Vec3(0f, 1.5f, -1.5f)); run(400)
        s.pinch(HandSide.RIGHT, true); run(300)
        assertTrue(clicks.isEmpty())
        s.pinch(HandSide.RIGHT, false); run(300)
        assertEquals(listOf(0 to 0), clicks)
    }

    @Test fun pinchOnAHiddenHandAimsFirst() {
        s.pinch(HandSide.LEFT, true); settle()
        assertEquals(SimulatedHandSource.Gesture.AIMING, s.gesture(HandSide.LEFT))
        assertTrue(PinchRecognizer.distance(s.frames.value.left)!! < PinchConfig().pinchM)
        assertNotNull(HandRay.compute(s.frames.value.left, head))
    }

    @Test fun commandsAndKeys() {
        assertEquals(SimCommand.Aim(HandSide.RIGHT), SimCommand.parse("aim:right"))
        assertEquals(SimCommand.Aim(HandSide.LEFT, Vec3(0f, 1.5f, -2f)), SimCommand.parse("aim:left:0,1.5,-2"))
        assertEquals(SimCommand.Pinch(HandSide.RIGHT, true), SimCommand.parse("pinch:right"))
        assertEquals(SimCommand.Pinch(HandSide.RIGHT, false), SimCommand.parse("Release:R"))
        for (bad in listOf("aim:right:1,2", "aim:right:0,0,0:5", "pinch:right:1", "release", "pinch:middle"))
            assertEquals(bad, null, SimCommand.parse(bad))

        assertTrue(SimCommand.parse("aim:right:0,1.5,-2")!!.apply(s)); settle()
        assertTrue(miss(HandRay.compute(s.frames.value.right, head)!!, Vec3(0f, 1.5f, -2f)) < 0.003f)
        assertTrue(SimCommand.parse("pinch:right")!!.apply(s)); assertTrue(s.pinching(HandSide.RIGHT))
        assertTrue(SimCommand.parse("release:right")!!.apply(s)); assertFalse(s.pinching(HandSide.RIGHT))

        val k = SimulatedHandSource({ null }, clock = { now })
        assertTrue(SimKeyboard.handle(KeyEvent.KEYCODE_F, k))
        assertEquals(SimulatedHandSource.Gesture.AIMING, k.gesture(HandSide.RIGHT))
        assertTrue(SimKeyboard.handle(KeyEvent.KEYCODE_P, k)); assertTrue(k.pinching(HandSide.RIGHT))
        SimKeyboard.handle(KeyEvent.KEYCODE_P, k); assertFalse(k.pinching(HandSide.RIGHT))
        SimKeyboard.handle(KeyEvent.KEYCODE_F, k)
        assertEquals(SimulatedHandSource.Gesture.HIDDEN, k.gesture(HandSide.RIGHT))
        assertFalse(k.frames.value.right!!.tracked)
    }

    @Test fun overlayProjectsAPoint() {
        val panel = Pose3(Vec3(0f, 1.5f, -1f))
        val o = projectToPanel(Vec3(0.01f, 1.52f, -1f), panel, 0.001f)
        assertEquals(10f, o.x, 1e-3f); assertEquals(-20f, o.y, 1e-3f)
        assertEquals(o, projectToPanel(mapOf(HandJoint.PALM to Pose3(Vec3(0.01f, 1.52f, -1f))), panel, 0.001f)[HandJoint.PALM])
    }
}
