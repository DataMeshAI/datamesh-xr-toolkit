// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.game

import com.datamesh.xr.toolkit.input.AdaptivePinchRelease
import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.PinchDragStick
import com.datamesh.xr.toolkit.input.PinchDragStickConfig
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.testing.Allocations
import com.datamesh.xr.toolkit.testing.Recordings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The scalar stick behind [FlightSticks] against core's PinchDragStick, and the allocation-free [FlightSticks.updateInto]. */
class FlightStickTest {
    private val recordings = listOf(
        "flight-climb-yaw", "flight-drift", "flight-lost-long", "flight-lost-short", "flight-release", "flight-right",
        "flight-sideways", "flight-slant-down", "flight-slant-left", "flight-slant-right", "flight-two-hands",
        "stick-drag-diagonal", "stick-drag-down", "stick-drag-left", "stick-drag-right", "stick-drag-up",
        "stick-lost-200", "stick-lost-500", "stick-open-freeze",
    )
    private val configs = listOf(
        PinchDragStickConfig(),
        PinchDragStickConfig(crossConeX = 0.45f, crossConeY = 0.3f, adaptive = AdaptivePinchRelease(), smoothingHz = 3f),
        FlightSticks.Mode2Hands.right,
    )
    private val frames = listOf(Pose3(), Pose3(rotation = Quat.axisAngle(Vec3.UP, 0.7f)))

    @Test fun sameAsPinchDragStickToTheBit() {
        var compared = 0
        for (name in recordings) for (c in configs) for (frame in frames) for (left in listOf(true, false)) {
            val core = PinchDragStick(c)
            val scalar = FlightStick(c)
            Recordings.frames(name).forEachIndexed { i, f ->
                val hand = if (left) f.left else f.right
                val want = core.update(hand, f.timeMs, frame)
                scalar.step(hand, f.timeMs, frame.rotation)
                // StickState is a data class: equal Floats are equal bits (Float.equals).
                assertEquals("$name frame $i (config $c, frame $frame, left $left)", want, scalar.state())
                compared++
            }
            core.release(); scalar.release()
            assertEquals("$name after release", core.update(null, 0, frame), scalar.state())
        }
        assertTrue(compared > 1000)
    }

    @Test fun updateIntoEqualsUpdateAndAxes() {
        val turned = Pose3(rotation = Quat.axisAngle(Vec3.UP, -0.5f))
        for (name in recordings) for (config in listOf(FlightSticks.Mode2Hands, FlightSticksConfig(rightRadial = null))) {
            val a = FlightSticks(config)
            val b = FlightSticks(config)
            val core = Pair(PinchDragStick(config.left), PinchDragStick(config.right))
            val out = FloatArray(4)
            for (f in Recordings.frames(name)) {
                val want = a.update(f, Pose3(), turned)
                val active = b.updateInto(f, Pose3(), turned, out)
                val viaAxes = FlightSticks.axes(
                    core.first.update(f.left, f.timeMs, Pose3()), tracked(f.left), Quat.IDENTITY,
                    core.second.update(f.right, f.timeMs, turned), tracked(f.right), turned.rotation, config,
                )
                assertEquals(want.active, active)
                assertEquals(want.leftActive, b.leftActive); assertEquals(want.rightActive, b.rightActive)
                val got = floatArrayOf(want.throttle, want.yaw, want.pitch, want.roll)
                for (k in 0..3) assertEquals("$name axis $k", got[k].toRawBits(), out[k].toRawBits())
                assertEquals(viaAxes.toString(), want.toString())
                assertEquals(a.left, b.left); assertEquals(a.right, b.right)
            }
        }
    }

    @Test fun updateIntoAllocatesNothing() {
        val out = FloatArray(4)
        val level = Pose3()
        val step = { f: FlightSticks, h: HandsFrame -> f.updateInto(h, level, level, out); Unit }
        Allocations.assertAtMost("FlightSticks.updateInto", Allocations.perFrame(Recordings.frames("flight-two-hands"), { FlightSticks() }, step = step), 0.0)
        Allocations.assertAtMost("FlightSticks.updateInto, right per axis",
            Allocations.perFrame(Recordings.frames("flight-right"), { FlightSticks(FlightSticksConfig(rightRadial = null)) }, step = step), 0.0)
        Allocations.assertAtMost("FlightSticks.updateInto, no hand",
            Allocations.perFrame(List(90) { HandsFrame(timeMs = it * 33L) }, { FlightSticks() }, step = step), 0.0)
    }

    private fun tracked(hand: HandFrame?): Boolean =
        hand != null && hand.tracked && hand[HandJoint.THUMB_TIP] != null &&
            hand[HandJoint.INDEX_TIP] != null
}
