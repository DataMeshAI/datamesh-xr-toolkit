// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiDoc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Taking the head pose ([XrUiHeadLatch]), placing the cards again when the wearer moves on ([XrUiHeadDrift]), and the cover check from the live eye. */
class XrUiHeadDriftTest {
    private val eye = Vec3(0.02f, 0.68f, 1.79f)
    private fun head(yawDeg: Float = 0f, at: Vec3 = eye) = Pose3(at, Quat.axisAngle(Vec3.UP, Math.toRadians(yawDeg.toDouble()).toFloat()))
    private class Offer(val frame: HandsFrame, val tracked: Boolean)
    private fun frame(t: Long, head: Pose3?, tracked: Boolean = true) = Offer(HandsFrame(head = head, timeMs = t), tracked)
    private fun XrUiHeadLatch.offer(o: Offer, fullSpace: Boolean): Pose3? = offer(o.frame, o.tracked, fullSpace)

    @Test fun theLatchWaitsForTrackedFramesInARow() {
        val latch = XrUiHeadLatch(XrUiHeadLatchConfig(trackedFrames = 3, timeoutMs = 0))
        val stale = head(40f, Vec3(0f, 1.3f, 0.2f))
        // A stale head (from before Full Space, not tracked) is never taken, however long it is offered.
        for (t in 0L until 50L) assertNull(latch.offer(frame(t * 16, stale, tracked = false), fullSpace = true))
        // Not in Full Space: nothing counts.
        assertNull(latch.offer(frame(1_000, head(), tracked = true), fullSpace = false))
        // Tracked, but interrupted: the count starts again.
        assertNull(latch.offer(frame(1_016, head(), tracked = true), fullSpace = true))
        assertNull(latch.offer(frame(1_032, head(), tracked = true), fullSpace = true))
        assertNull(latch.offer(frame(1_048, stale, tracked = false), fullSpace = true))
        assertNull(latch.offer(frame(1_064, head(1f), tracked = true), fullSpace = true))
        // The same frame offered again (a recomposition) does not count twice.
        assertNull(latch.offer(frame(1_064, head(1f), tracked = true), fullSpace = true))
        assertNull(latch.offer(frame(1_080, head(2f), tracked = true), fullSpace = true))
        val third = head(3f)
        assertSame(third, latch.offer(frame(1_096, third, tracked = true), fullSpace = true))
        assertFalse(latch.timedOut)
        // Then kept, whatever comes.
        assertSame(third, latch.offer(frame(1_112, head(60f), tracked = true), fullSpace = true))
        assertSame(third, latch.offer(frame(1_128, null), fullSpace = false))
        latch.reset()
        assertNull(latch.head)
    }

    @Test fun theOriginAndBrokenPosesAreNeverTaken() {
        val latch = XrUiHeadLatch(XrUiHeadLatchConfig(trackedFrames = 2, timeoutMs = 0))
        val origin = Pose3(Vec3.ZERO, Quat.IDENTITY)
        val nearOrigin = Pose3(Vec3(0.0004f, 0f, 0f), Quat.IDENTITY)
        val nan = Pose3(Vec3(Float.NaN, 1f, 0f), Quat.IDENTITY)
        val notUnit = Pose3(eye, Quat(0f, 0f, 0f, 0f))
        for ((i, p) in listOf(origin, nearOrigin, nan, notUnit).withIndex()) {
            assertFalse("$p", XrUiHeadLatch.plausible(p))
            assertNull(latch.offer(frame(i * 16L, p), fullSpace = true))
            assertNull(latch.offer(p, fullSpace = true))
        }
        // An identity rotation alone is a real pose (the emulator's head looks straight ahead).
        val ahead = Pose3(Vec3(0f, 1.6f, 0f), Quat.IDENTITY)
        assertTrue(XrUiHeadLatch.plausible(ahead))
        assertNull(latch.offer(frame(100, ahead), fullSpace = true))
        assertSame(ahead, latch.offer(frame(116, ahead), fullSpace = true))
    }

    @Test fun afterTheTimeoutTheLatestPlausibleHeadIsTaken() {
        val latch = XrUiHeadLatch(XrUiHeadLatchConfig(trackedFrames = 5, timeoutMs = 1_000))
        val stale = head(20f)
        assertNull(latch.offer(frame(0, Pose3(Vec3.ZERO, Quat.IDENTITY), tracked = false), fullSpace = true))
        assertNull(latch.offer(frame(500, stale, tracked = false), fullSpace = true))
        assertNull(latch.offer(frame(999, stale, tracked = false), fullSpace = true))
        assertSame(stale, latch.offer(frame(1_000, Pose3(Vec3.ZERO, Quat.IDENTITY), tracked = false), fullSpace = true))
        assertTrue(latch.timedOut)
    }

    /** A head turned [yawDeg] and tilted [pitchDeg] about the neck of [from]: where the eye goes when only the head turns. */
    private fun turned(from: Pose3, yawDeg: Float, pitchDeg: Float = 0f): Pose3 {
        val r = Quat.axisAngle(Vec3.UP, Math.toRadians(yawDeg.toDouble()).toFloat()) * from.rotation *
            Quat.axisAngle(Vec3.RIGHT, Math.toRadians(pitchDeg.toDouble()).toFloat())
        val neck = XrUiHeadDrift.neck(from)
        return Pose3(neck + r.rotate(Vec3(0f, XrUiHeadDrift.NECK_DOWN_M, -XrUiHeadDrift.NECK_BACK_M)), r)
    }

    @Test fun turningTheHeadNeverPlacesTheCardsAgain() {
        // On the glasses the cards jumped whenever the wearer looked around: a turn moves the eye (it is in front of the
        // neck) and turned the heading past the old limit. Looking around, however far and however long, is no drift.
        val drift = XrUiHeadDrift()
        val from = head()
        var t = 0L
        for (yaw in listOf(65f, -14f, 11f, -40f, 36f, 32f, 90f, -120f, 180f)) for (pitch in listOf(-40f, 0f, 30f)) {
            val h = turned(from, yaw, pitch)
            repeat(30) { assertNull("turned $yaw, tilted $pitch", drift.update(from, h, true, t, busy = false)); t += 100 }
            assertEquals(0f, XrUiHeadDrift.moveM(from, h), 1e-4f)
        }
    }

    @Test fun aChangeOfPostureWaitsForTheDwellAndForTheHandsToBeFree() {
        val drift = XrUiHeadDrift(XrUiHeadDriftConfig(maxMoveM = 0.25f, dwellMs = 2_000))
        val from = head()
        // Small moves (swaying, leaning a little): never.
        for (t in 0L..5_000L step 100) assertNull(drift.update(from, head(8f, eye + Vec3(0.1f, -0.15f, 0f)), true, t, busy = false))
        // Sat down 0.35 m, looking about meanwhile: after 2 s in a row.
        val sat = head(0f, eye + Vec3(0f, -0.35f, 0f))
        assertNull(drift.update(from, sat, true, 10_000, busy = false))
        assertNull(drift.update(from, turned(sat, 40f), true, 11_000, busy = false))
        // Not tracked for a moment: the count starts again.
        assertNull(drift.update(from, sat, false, 11_200, busy = false))
        assertNull(drift.update(from, sat, true, 11_300, busy = false))
        assertNull(drift.update(from, sat, true, 13_200, busy = false))
        // Busy (a hold, a transition): it waits, then goes on the first free update.
        assertNull(drift.update(from, sat, true, 13_400, busy = true))
        assertNull(drift.update(from, sat, true, 14_000, busy = true))
        assertSame(sat, drift.update(from, sat, true, 14_100, busy = false))
        // Returned once; from the new head, being there (and looking about) is no drift.
        assertNull(drift.update(sat, turned(sat, -60f), true, 20_000, busy = false))
        assertNull(drift.update(sat, turned(sat, -60f), true, 30_000, busy = false))
        assertEquals("wraps round", 10.0, XrUiHeadDrift.headingDeltaDeg(head(175f), head(-175f)), 1e-3)
    }

    @Test fun theCoverCheckFromTheLiveEyeSeesWhatTheLatchedEyeDoesNot() {
        // The device case: the cards placed from a latched eye, the wearer's eye now 0.3 m lower. From the latched eye
        // the overview's row is clear of pump B; from the live eye it is over it.
        val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
        val latched = HeadPose.DEFAULT
        val b = EntityFix(
            Pose3(latched.position + Vec3(0f, -1.17f, -5f), Quat.axisAngle(Vec3.UP, Math.toRadians(-35.0).toFloat())),
            Vec3(1.3f, 0.86f, 0.75f), FixConfidence.LOCKED, 0L,
        )
        val fixes = mapOf("pump-b" to b)
        val p = XrUiPlacement.place(XrUiDoc.parse(Pump.json("pump-overview")).orThrow(), limits, latched, { fixes[it.entityId] })
        assertTrue(p.covers(fixes).covers.isEmpty())
        assertTrue(p.covers(fixes, XrUiCoverConfig.DEFAULT, latched.position).covers.isEmpty())
        val lower = latched.position + Vec3(0f, -0.3f, 0f)
        val live = p.covers(fixes, XrUiCoverConfig.DEFAULT, lower)
        assertEquals("$live", listOf("pump-b"), live.covers.map { it.entityId })
    }
}
