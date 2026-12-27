// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.anchors.AnchorState
import com.datamesh.xr.toolkit.anchors.AnchorTracking
import com.datamesh.xr.toolkit.anchors.InMemoryWorldAnchors
import com.datamesh.xr.toolkit.anchors.SimPlane
import com.datamesh.xr.toolkit.anchors.SurfaceHit
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Assert.assertNotSame
import org.junit.Test

/** The tap-to-place state machine, preview poses and the world lock. */
class TapToPlaceTest {
    private val eye = Vec3(0f, 1.6f, 0f)
    private val floor = SimPlane(Vec3.ZERO, Vec3.UP)
    private val wall = SimPlane(Vec3(0f, 0f, -3f), Vec3(0f, 0f, 1f))

    private fun eq(a: Vec3, b: Vec3, tol: Float = 1e-3f) {
        assertEquals(a.x, b.x, tol); assertEquals(a.y, b.y, tol); assertEquals(a.z, b.z, tol)
    }

    private fun towards(p: Vec3) = Ray3.of(eye, p - eye)

    @Test fun theAnchorIsExposedForJetpackRendering() {
        val tap = TapToPlace(InMemoryWorldAnchors(listOf(floor)))
        assertNull(tap.anchor)
        tap.start(); tap.aim(towards(Vec3(0f, 0f, -2f))); tap.confirm(0)
        val first = tap.anchor!!
        assertEquals(AnchorTracking.TRACKING, first.state.value.tracking)
        // Placing again keeps the old anchor until the next confirm, which releases it.
        tap.start(); tap.aim(towards(Vec3(1f, 0f, -2f)))
        assertSame(first, tap.anchor)
        tap.confirm(10)
        assertNotSame(first, tap.anchor)
        assertEquals(AnchorTracking.STOPPED, first.state.value.tracking)
        val second = tap.anchor!!
        tap.clear()
        assertNull(tap.anchor)
        assertEquals(AnchorTracking.STOPPED, second.state.value.tracking)
    }

    @Test fun previewOnTheFloorStandsUprightFacingTheOrigin() {
        val anchors = InMemoryWorldAnchors(listOf(floor))
        val tap = TapToPlace(anchors, TapToPlaceConfig(surfaceOffsetM = 0f))
        tap.start()
        val p = tap.aim(towards(Vec3(0f, 0f, -2f)))!!
        eq(Vec3(0f, 0f, -2f), p.position)
        eq(Vec3.UP, p.up)
        assertEquals(1f, p.rotation.rotate(Vec3(0f, 0f, 1f)).z, 1e-4f) // face toward the eye
        assertEquals(Vec3.UP, tap.surface!!.normal)
    }

    @Test fun previewOnAWallLiesFlatAgainstIt() {
        val p = TapToPlace.previewPose(towards(Vec3(1f, 1.5f, -3f)), SurfaceHit(Vec3(1f, 1.5f, -3f), Vec3(0f, 0f, 1f), 3.2f),
            TapToPlaceConfig(surfaceOffsetM = 0.02f))
        eq(Vec3(1f, 1.5f, -2.98f), p.position)
        eq(Vec3(0f, 0f, 1f), p.rotation.rotate(Vec3(0f, 0f, 1f)))
    }

    @Test fun nothingHitFloatsAtTheDefaultDistance() {
        val tap = TapToPlace(InMemoryWorldAnchors())
        tap.start()
        val p = tap.aim(Ray3.of(eye, Vec3.FORWARD))!!
        eq(Vec3(0f, 1.6f, -1.5f), p.position)
        assertNull(tap.surface)
    }

    @Test fun hitsBeyondTheMaxDistanceAreIgnored() {
        val tap = TapToPlace(InMemoryWorldAnchors(listOf(wall)), TapToPlaceConfig(maxHitDistanceM = 2f))
        tap.start()
        eq(Vec3(0f, 1.6f, -1.5f), tap.aim(Ray3.of(eye, Vec3.FORWARD))!!.position)
    }

    @Test fun nearestPlaneWinsAndBoundedPlanesCanBeMissed() {
        val table = SimPlane(Vec3(0f, 0.75f, -1f), Vec3.UP, halfExtentM = 0.4f)
        val anchors = InMemoryWorldAnchors(listOf(floor, table))
        eq(Vec3(0f, 0.75f, -1f), anchors.hitTest(towards(Vec3(0f, 0.75f, -1f)))!!.point)
        // Past the table's edge the ray reaches the floor.
        assertEquals(0f, anchors.hitTest(towards(Vec3(0f, 0f, -3f)))!!.point.y, 1e-4f)
    }

    @Test fun confirmAnchorsAndTheContentStaysPutWhenTheRayMoves() {
        val anchors = InMemoryWorldAnchors(listOf(floor))
        val tap = TapToPlace(anchors)
        assertFalse(tap.confirm(0)) // not placing
        tap.start()
        assertFalse(tap.confirm(0)) // no preview yet
        val preview = tap.aim(towards(Vec3(0.5f, 0f, -2f)))!!
        assertTrue(tap.confirm(0))
        assertEquals(TapToPlace.Phase.PLACED, tap.phase)
        assertEquals(1, anchors.anchors.size)
        eq(preview.position, tap.update(16)!!.position)
        // Aiming elsewhere no longer moves it.
        tap.aim(towards(Vec3(-1f, 0f, -1f)))
        eq(preview.position, tap.update(32)!!.position)
        assertEquals(AnchorTracking.TRACKING, tap.tracking)
    }

    @Test fun cancelReturnsToThePreviousAnchorAndReplacingReleasesIt() {
        val anchors = InMemoryWorldAnchors(listOf(floor))
        val tap = TapToPlace(anchors)
        tap.cancel() // nothing to cancel
        assertEquals(TapToPlace.Phase.IDLE, tap.phase)
        tap.start(); tap.cancel()
        assertEquals(TapToPlace.Phase.IDLE, tap.phase)
        tap.start(); val first = tap.aim(towards(Vec3(0f, 0f, -2f)))!!; tap.confirm(0)
        val firstAnchor = anchors.anchors.single()
        tap.start(); tap.aim(towards(Vec3(1f, 0f, -2f)))
        tap.cancel()
        assertEquals(TapToPlace.Phase.PLACED, tap.phase)
        eq(first.position, tap.update(16)!!.position)
        tap.start(); tap.aim(towards(Vec3(1f, 0f, -2f))); tap.confirm(32)
        assertEquals(AnchorTracking.STOPPED, firstAnchor.state.value.tracking)
        assertEquals(1, anchors.anchors.size)
        tap.clear()
        assertEquals(TapToPlace.Phase.IDLE, tap.phase)
        assertTrue(anchors.anchors.isEmpty())
        assertNull(tap.pose)
    }

    @Test fun confirmFailsWhenNoAnchorCanBeMade() {
        val tap = TapToPlace(InMemoryWorldAnchors(listOf(floor), available = false))
        tap.start(); tap.aim(towards(Vec3(0f, 0f, -2f)))
        assertFalse(tap.confirm(0))
        assertEquals(TapToPlace.Phase.PLACING, tap.phase)
    }

    @Test fun lostTrackingHoldsTheLastPoseAndReportsIt() {
        val anchors = InMemoryWorldAnchors(listOf(floor))
        val tap = TapToPlace(anchors)
        tap.start(); val at = tap.aim(towards(Vec3(0f, 0f, -2f)))!!; tap.confirm(0)
        val anchor = anchors.anchors.single()
        anchors.setTracking(anchor, AnchorTracking.PAUSED)
        anchors.move(anchor, Pose3(Vec3(5f, 0f, 0f))) // stale pose while paused: ignored
        eq(at.position, tap.update(100)!!.position)
        assertEquals(AnchorTracking.PAUSED, tap.tracking)
        assertEquals(100L, tap.lock.lostSinceMs)
        anchors.setTracking(anchor, AnchorTracking.TRACKING)
        tap.update(116)
        assertEquals(AnchorTracking.TRACKING, tap.tracking)
        assertNull(tap.lock.lostSinceMs)
    }

    @Test fun worldLockEasesSmallCorrectionsAndSnapsLargeOnes() {
        val lock = WorldLock(WorldLockConfig(halfLifeMs = 100f, snapM = 0.25f))
        assertNull(lock.update(AnchorState(AnchorTracking.PAUSED, Pose3()), 0))
        lock.update(AnchorState(AnchorTracking.TRACKING, Pose3(Vec3(0f, 0f, -2f))), 0)
        val p = lock.update(AnchorState(AnchorTracking.TRACKING, Pose3(Vec3(0.1f, 0f, -2f))), 100)!!
        assertEquals(0.05f, p.position.x, 1e-3f)
        val q = lock.update(AnchorState(AnchorTracking.TRACKING, Pose3(Vec3(2f, 0f, -2f))), 116)!!
        assertEquals(2f, q.position.x, 1e-4f)
    }

    @Test fun worldLockAppliesTheOffsetInTheAnchorFrame() {
        val lock = WorldLock(WorldLockConfig(halfLifeMs = 0f), offset = Pose3(Vec3(0f, 0.5f, 0f)))
        val p = lock.update(AnchorState(AnchorTracking.TRACKING, Pose3(Vec3(1f, 0f, -2f))), 0)!!
        eq(Vec3(1f, 0.5f, -2f), p.position)
    }

    @Test fun releasedAnchorsReportStopped() {
        val anchors = InMemoryWorldAnchors()
        val a = anchors.create(Pose3())!!
        a.release(); a.release()
        assertEquals(AnchorTracking.STOPPED, a.state.value.tracking)
        assertTrue(anchors.anchors.isEmpty())
    }
}
