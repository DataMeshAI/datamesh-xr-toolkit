// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixedPoseLocator
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.EntityIndicator
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.LimitsResult
import com.datamesh.xr.toolkit.spec.RuleProfiles
import java.lang.management.ManagementFactory
import kotlin.math.abs
import kotlin.math.atan2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The arrow toward pump B (device check D6) on the JVM: the pumps placed from a head pose, then the head turned away
 * and back. The arrow shows only outside the Aura's indicator half angles, points back toward pump B, is head-locked
 * at the view edge, and hides in view and when the fix is lost.
 */
class PumpArrowTest {
    private val limits = (LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura) as LimitsResult.Ok).limits
    private val eye = Pose3(Vec3(0f, PumpLayout.EyeHeightM, 0f), Quat.IDENTITY)
    private val locator = FixedPoseLocator().also { l ->
        for ((i, pose) in PumpLayout.poses(eye).withIndex()) l.set(Pump.entries[i].id, PumpLayout.fix(pose, 0L))
    }
    private val pumpB get() = locator.fix(Pump.B.id)

    /** The pitch that looks at pump B's centre from the eye (it is below the gaze), degrees. */
    private val atB: Float get() = pumpB.pose!!.position.let { p ->
        val d = p - eye.position
        Math.toDegrees(atan2(d.y, kotlin.math.hypot(d.x, d.z)).toDouble()).toFloat()
    }

    /** The wearer at the eye, turned [yawDeg] (positive: left) and [pitchDeg] (positive: up; by default at pump B). */
    private fun head(yawDeg: Float, pitchDeg: Float = atB) = Pose3(
        eye.position,
        Quat.axisAngle(Vec3.UP, Math.toRadians(yawDeg.toDouble()).toFloat()) *
            Quat.axisAngle(Vec3.RIGHT, Math.toRadians(pitchDeg.toDouble()).toFloat()),
    )

    @Test fun theDevicesHalfAnglesAreUsed() {
        assertEquals(25f, PumpArrow(limits).config.halfFovHorizontalDeg)
        assertEquals(15f, PumpArrow(limits).config.halfFovVerticalDeg)
        // 27 degrees away: out of the Aura's 25, but inside the toolkit's default 30.
        assertTrue(PumpArrow(limits).update(head(27f), pumpB))
        assertFalse(PumpArrow(null).update(head(27f), pumpB))
    }

    @Test fun turnAwayAndBack() {
        val arrow = PumpArrow(limits)
        // Looking at pump B: no arrow.
        assertFalse(arrow.update(head(0f), pumpB))
        assertFalse(arrow.update(head(20f), pumpB))
        // Turned left: pump B is to the right. The arrow is on the right edge, pointing right.
        assertTrue(arrow.update(head(60f), pumpB))
        assertTrue("on the right: ${arrow.state.x}", arrow.state.x > 0.5f)
        assertTrue("points right: ${arrow.state.rotationDeg}", abs(arrow.state.rotationDeg) < 30f)
        // Back toward the row: it stays inside the 1 degree hysteresis (24 to 25 degrees in the head's frame), then hides
        // once pump B is in view.
        assertTrue(arrow.update(head(25.5f), pumpB))
        assertTrue("${arrow.state.offset}", abs(arrow.state.offset.yaw) in 24f..25f)
        assertFalse(arrow.update(head(22f), pumpB))
        assertFalse(arrow.update(head(0f), pumpB))
        // Turned right: on the left edge, pointing left.
        assertTrue(arrow.update(head(-70f), pumpB))
        assertTrue("on the left: ${arrow.state.x}", arrow.state.x < -0.5f)
        assertTrue("points left: ${arrow.state.rotationDeg}", abs(arrow.state.rotationDeg) > 150f)
        assertFalse(arrow.update(head(0f), pumpB))
    }

    /**
     * Back with a level head: pump B's centre is about 13.2 degrees below a level gaze, inside the Aura's 15. With the
     * app's 1 degree of hysteresis the arrow hides within 14, so it is gone while pump B is plainly in view (with the
     * toolkit's default 3 it would stay until 12).
     */
    @Test fun backWithALevelHead() {
        assertEquals(-13.2f, atB, 0.1f)
        assertEquals(1f, PumpArrow(limits).config.hysteresisDeg)
        val arrow = PumpArrow(limits)
        assertFalse(arrow.update(head(0f, pitchDeg = 0f), pumpB))
        assertTrue(arrow.update(head(60f, pitchDeg = 0f), pumpB))
        assertFalse(arrow.update(head(0f, pitchDeg = 0f), pumpB))
    }

    @Test fun resetHidesAndForgets() {
        val arrow = PumpArrow(limits)
        assertTrue(arrow.update(head(60f), pumpB))
        arrow.reset()
        assertSame(EntityIndicator.Hidden, arrow.state)
        assertFalse(arrow.visible)
        assertFalse(arrow.update(head(25.5f), pumpB))
    }

    @Test fun lookingUpPointsDown() {
        val arrow = PumpArrow(limits)
        // Level, pump B is about 13 degrees below the gaze: inside the Aura's 15.
        assertFalse(arrow.update(head(0f, pitchDeg = 0f), pumpB))
        assertTrue(arrow.update(head(0f, pitchDeg = 20f), pumpB))
        assertTrue("at the bottom: ${arrow.state.y}", arrow.state.y < -0.5f)
        assertEquals(-90f, arrow.state.rotationDeg, 5f)
    }

    @Test fun aLostFixHidesTheArrowAndForgetsIt() {
        val arrow = PumpArrow(limits)
        assertTrue(arrow.update(head(60f), pumpB))
        assertFalse(arrow.update(head(60f), EntityFix.lost(1L)))
        assertSame(EntityIndicator.Hidden, arrow.state)
        assertFalse(arrow.update(head(60f), null))
        // Its memory is reset: inside the hysteresis band it does not come back as if it had been showing.
        assertFalse(arrow.update(head(25.5f), pumpB))
        // Before the pumps are placed, the locator has no fix: no arrow.
        assertFalse(PumpArrow(limits).update(head(60f), FixedPoseLocator().fix(Pump.B.id)))
    }

    @Test fun headLockedAtTheViewEdge() {
        val arrow = PumpArrow(limits)
        for (yaw in listOf(60f, -70f, 120f)) {
            val h = head(yaw, pitchDeg = 5f)
            assertTrue(arrow.update(h, pumpB))
            val pose = arrow.pose(h)
            assertEquals(h.rotation, pose.rotation)
            // In the head's frame: ahead at the panel distance, toward the edge on the arrow's side, inside the half angles.
            val local = h.inverseTransformPoint(pose.position)
            assertEquals(-PumpArrow.DistanceM, local.z, 1e-4f)
            val across = Math.toDegrees(atan2(local.x, -local.z).toDouble())
            val up = Math.toDegrees(atan2(local.y, -local.z).toDouble())
            assertTrue("$yaw: $across", abs(across) in 15.0..25.0 && (across > 0) == (arrow.state.x > 0))
            assertTrue("$yaw: $up", abs(up) <= 15.0)
        }
    }

    /**
     * The per-frame update in the app (update, then the pose while it shows) over a head turning away and back. It
     * returns new objects (the toolkit's `IndicatorState`, the pose), so the budget is the measured value plus 10 %,
     * as docs/performance.md sets for such paths; with the fix lost it allocates nothing.
     */
    @Test fun perFrameAllocations() {
        check("-XX:-DoEscapeAnalysis" in ManagementFactory.getRuntimeMXBean().inputArguments) {
            "run with -XX:-DoEscapeAnalysis (app/build.gradle.kts sets it for unit tests)"
        }
        val heads = (0 until 360).map { head(80f * kotlin.math.sin(Math.toRadians(it.toDouble())).toFloat(), 5f) }
        val fix = pumpB
        val turning = bytesPerFrame(heads) { a, h -> if (a.update(h, fix)) sink = a.pose(h) }
        println("ALLOC PumpArrow.update+pose (turning): $turning B/frame (budget $TurningBudget)")
        assertTrue("PumpArrow allocates $turning B/frame, budget $TurningBudget", turning <= TurningBudget)
        val lost = EntityFix.lost(0L)
        val hidden = bytesPerFrame(heads) { a, h -> if (a.update(h, lost)) sink = a.pose(h) }
        println("ALLOC PumpArrow.update+pose (lost): $hidden B/frame (budget 0)")
        assertTrue("a lost fix allocates $hidden B/frame", hidden <= 1.0)
    }

    private var sink: Pose3? = null

    /** The median bytes per frame the test thread allocates over passes of [frames], each with a fresh arrow. */
    private fun bytesPerFrame(frames: List<Pose3>, step: (PumpArrow, Pose3) -> Unit): Double {
        val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        repeat(60) { val a = PumpArrow(limits); for (i in frames.indices) step(a, frames[i]) }
        val passes = LongArray(60)
        for (k in passes.indices) {
            val a = PumpArrow(limits)
            val b0 = threads.currentThreadAllocatedBytes
            for (i in frames.indices) step(a, frames[i])
            passes[k] = threads.currentThreadAllocatedBytes - b0
        }
        passes.sort()
        return passes[passes.size / 2].toDouble() / frames.size
    }

    private companion object {
        /** The measured value (248 B/frame: the toolkit's `IndicatorState` and its offset, the pose) plus 10 %. */
        const val TurningBudget = 273.0
    }
}
