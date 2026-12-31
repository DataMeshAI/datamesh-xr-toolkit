// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.game

import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.PinchDragStick
import com.datamesh.xr.toolkit.input.PinchDragStickConfig
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.testing.Allocations
import com.datamesh.xr.toolkit.testing.Recordings
import kotlin.math.PI
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StickShapingTest {
    private val eps = 1e-5f
    private val plain = AxisShape()

    @Test fun defaultShapesEqualTheSticksOwnAxes() {
        val config = PinchDragStickConfig(crossConeX = 0.45f, crossConeY = 0.3f)
        val turned = Pose3(rotation = Quat.axisAngle(Vec3.UP, 0.4f))
        val stick = PinchDragStick(config)
        val x = AxisShape(crossCone = 0.45f); val y = AxisShape(crossCone = 0.3f)
        var t = 0L
        stick.update(hand(Vec3(0f, 1f, -0.3f), 0.005f), t, turned)
        for (k in 1..30) {
            t += 33
            val s = stick.update(hand(Vec3(0.002f * k, 1f + 0.0015f * k, -0.3f + 0.0005f * k), 0.005f), t, turned)
            val shaped = StickShaping.shape(s.offset, turned.rotation, x, y, plain)
            assertEquals("x at $k", s.axes.x, shaped.x, eps)
            assertEquals("y at $k", s.axes.y, shaped.y, eps)
            assertEquals("z at $k", s.axes.z, shaped.z, eps)
        }
    }

    @Test fun eachAxisHasItsOwnTravelAndDeadZone() {
        val yaw = AxisShape(travelM = 0.07f, deadZoneM = 0.015f)
        val a = StickShaping.shape(Vec3(0.014f, 0.014f, 0f), Quat.IDENTITY, yaw, plain, plain)
        assertEquals("inside the 15 mm dead zone", 0f, a.x, 0f)
        assertEquals((0.014f - 0.008f) / 0.052f, a.y, eps)
        assertEquals("full at 7 cm", 1f, StickShaping.shape(Vec3(0.07f, 0f, 0f), Quat.IDENTITY, yaw, plain, plain).x, eps)
        assertTrue(StickShaping.shape(Vec3(0.06f, 0f, 0f), Quat.IDENTITY, yaw, plain, plain).x < 1f)
    }

    @Test fun expoStartsGentlyAndKeepsFullDeflection() {
        val e = AxisShape(expo = 0.5f)
        val half = StickShaping.axis(0.008f + 0.026f, 0f, e)
        assertEquals(0.5f * (0.5f + 0.5f * 0.25f), half, eps)
        assertEquals(1f, StickShaping.axis(0.1f, 0f, e), eps)
        assertEquals(-1f, StickShaping.axis(-0.1f, 0f, e), eps)
        assertEquals(0f, StickShaping.axis(0.005f, 0f, e), 0f)
    }

    @Test fun conesCompareTheOtherAxis() {
        val x = AxisShape(crossCone = 0.45f); val z = AxisShape(crossCone = 0.5f)
        // 20 degrees off vertical: x stays 0.
        val up = StickShaping.shape(Vec3(0.022f, 0.06f, 0f), Quat.IDENTITY, x, plain, plain)
        assertEquals(0f, up.x, 0f)
        assertTrue(up.y > 0.9f)
        // z compares the larger of |x| and |y|; x and y ignore z.
        val s = StickShaping.shape(Vec3(0.02f, 0f, 0.03f), Quat.IDENTITY, x, plain, z)
        assertTrue(s.x > 0f)
        assertTrue(s.z > 0f)
        assertEquals(0f, StickShaping.shape(Vec3(0.02f, 0f, 0.009f), Quat.IDENTITY, plain, plain, z).z, 0f)
    }

    @Test fun theFrameTurnsTheAxes() {
        // A frame turned 90 degrees to the left: the frame's right is world -z.
        val left = Quat.axisAngle(Vec3.UP, (PI / 2).toFloat())
        val s = StickShaping.shape(Vec3(0f, 0f, -0.06f), left, plain, plain, plain)
        assertEquals(1f, s.x, eps)
        assertEquals(0f, s.z, eps)
    }

    @Test fun radialKeepsTheDirectionAndShapesTheLength() {
        val r = StickShaping.radial(Vec3(0.03f, 0.05f, 0.03f), Quat.IDENTITY, plain)
        val length = sqrt(0.03f * 0.03f * 2)
        val amount = (length - 0.008f) / 0.052f
        assertEquals(amount / sqrt(2f), r.x, eps)
        assertEquals("y dropped", 0f, r.y, 0f)
        assertEquals(r.x, r.z, eps)
        // Diagonal drift: each component is past 8 mm / sqrt 2 but the length is inside the dead zone.
        val drift = StickShaping.radial(Vec3(0.005f, 0f, -0.005f), Quat.IDENTITY, plain)
        assertEquals(0f, drift.x, 0f)
        assertEquals(0f, drift.z, 0f)
        val full = StickShaping.radial(Vec3(0.2f, 0f, 0.2f), Quat.IDENTITY, AxisShape(expo = 0.5f))
        assertEquals(1f, sqrt(full.x * full.x + full.z * full.z), eps)
        assertEquals(Vec3.ZERO, StickShaping.radial(Vec3.ZERO, Quat.IDENTITY, plain))
    }

    @Test fun lostHandGivesZeroAtOnceAndAShortLossCarriesOn() {
        val sticks = FlightSticks()
        var t = 0L
        fun step(p: Vec3?): FlightAxes { t += 33; return sticks.update(HandsFrame(left = p?.let { hand(it, 0.005f, HandSide.LEFT) }, timeMs = t)) }
        val start = Vec3(-0.2f, 1f, -0.4f)
        step(start)
        var a = FlightAxes.NONE
        for (k in 1..30) a = step(start + Vec3(0f, 0.06f, 0f))
        assertTrue("climbs", a.throttle > 0.8f && a.leftActive)
        val lost = step(null)
        assertTrue("still placed", lost.leftActive)
        assertEquals("zero at once", 0f, lost.throttle, 0f)
        a = step(start + Vec3(0f, 0.06f, 0f))
        assertTrue("carries on after a short loss", a.throttle > 0.8f)
        repeat(12) { step(null) }
        assertFalse("released after the grace", step(null).leftActive)
        repeat(5) { a = step(start + Vec3(0f, 0.06f, 0f)) }
        assertFalse("a still-pinching hand needs a new pinch", a.leftActive)
    }

    @Test fun mode2HandsIsTheDefault() {
        val c = FlightSticks.Mode2Hands
        assertEquals(0.07f, c.yaw.travelM, 0f); assertEquals(0.015f, c.yaw.deadZoneM, 0f)
        assertEquals(0.45f, c.yaw.crossCone, 0f); assertEquals(0.5f, c.yaw.expo, 0f)
        assertEquals(0.3f, c.throttle.crossCone, 0f)
        assertEquals(3f, c.left.smoothingHz, 0f); assertEquals(6f, c.right.smoothingHz, 0f)
        assertTrue(c.rightRadial != null)
        assertEquals("the toolkit's pinch default", 0.02f, c.left.pinch.pinchM, 0f)
    }

    @Test fun shapingAllocatesNothing() {
        val offsets = List(90) { k -> Vec3(0.001f * (k - 45), 0.0007f * k, -0.0004f * k) }
        val frame = Quat.axisAngle(Vec3.UP, 0.3f)
        val c = FlightSticks.Mode2Hands
        val out = FloatArray(3)
        var sink = 0f
        Allocations.assertAtMost("StickShaping.shapeInto", Allocations.perFrame(offsets) { o ->
            StickShaping.shapeInto(o, frame, c.yaw, c.throttle, c.pitch, out); sink += out[0]
        }, 0.0)
        Allocations.assertAtMost("StickShaping.radialInto", Allocations.perFrame(offsets) { o ->
            StickShaping.radialInto(o, frame, c.rightRadial!!, out); sink += out[2]
        }, 0.0)
        Allocations.assertAtMost("StickShaping.axis", Allocations.perFrame(offsets) { o -> sink += StickShaping.axis(o.x, o.y, c.yaw) }, 0.0)
        assertTrue(sink.isFinite())
    }

    @Test fun flightSticksUpdateBudget() {
        // Only the FlightAxes, on frames where a stick is held: measured plus 10 %. updateInto allocates nothing (FlightStickTest).
        var sink: Any? = null
        val step = { f: FlightSticks, h: HandsFrame -> sink = f.update(h) }
        val m = Allocations.perFrame(Recordings.frames("flight-two-hands"), { FlightSticks() }, step = step)
        Allocations.assertAtMost("FlightSticks.update", m, 24.0)
        Allocations.assertAtMost("FlightSticks.update, no hand", Allocations.perFrame(List(90) { HandsFrame(timeMs = it * 33L) }, { FlightSticks() }, step = step), 0.0)
        // updateInto after update, on the same warmed-up paths, so the two times compare.
        val out = FloatArray(4)
        val level = Pose3()
        Allocations.assertAtMost("FlightSticks.updateInto, after update", Allocations.perFrame(Recordings.frames("flight-two-hands"), { FlightSticks() },
            step = { f: FlightSticks, h: HandsFrame -> f.updateInto(h, level, level, out); Unit }), 0.0)
        assertTrue(sink != null)
    }

    /** A hand with only the two tips, [gap] apart along y around [point]. */
    private fun hand(point: Vec3, gap: Float, side: HandSide = HandSide.RIGHT) = HandFrame(side, true, mapOf(
        HandJoint.THUMB_TIP to Pose3(point - Vec3(0f, gap / 2, 0f)),
        HandJoint.INDEX_TIP to Pose3(point + Vec3(0f, gap / 2, 0f)),
    ))
}
