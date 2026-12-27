// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.anchors.InMemoryWorldAnchors
import com.datamesh.xr.toolkit.anchors.SimPlane
import com.datamesh.xr.toolkit.anchors.SurfaceHit
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Surface magnetism on simulated planes: offsets, orientations, misses, smoothing. */
class SurfaceMagnetismTest {
    private val eye = Vec3(0f, 1.6f, 0f)
    private val floor = SimPlane(Vec3.ZERO, Vec3.UP)
    private val wall = SimPlane(Vec3(0f, 0f, -3f), Vec3(0f, 0f, 1f))
    private val face = Vec3(0f, 0f, 1f)

    private fun eq(a: Vec3, b: Vec3, tol: Float = 1e-3f) {
        assertEquals(a.x, b.x, tol); assertEquals(a.y, b.y, tol); assertEquals(a.z, b.z, tol)
    }

    private fun towards(p: Vec3) = Ray3.of(eye, p - eye)

    private fun magnet(orientation: MagnetismOrientation, vararg planes: SimPlane, offset: Float = 0.02f) =
        SurfaceMagnetism(InMemoryWorldAnchors(planes.toList()), SurfaceMagnetismConfig(surfaceOffsetM = offset, orientation = orientation, halfLifeMs = 0f))

    @Test fun snapsToTheWallWithTheOffset() {
        val m = magnet(MagnetismOrientation.ALIGN_TO_SURFACE, wall, floor)
        val p = m.update(towards(Vec3(1f, 1.5f, -3f)), 0)!!
        eq(Vec3(1f, 1.5f, -2.98f), p.position)
        eq(Vec3(0f, 0f, 1f), p.rotation.rotate(face))
        eq(Vec3.UP, p.up)
        eq(Vec3(0f, 0f, 1f), m.surface!!.normal)
    }

    @Test fun alignedOnTheFloorLiesFlatWithItsTopAwayFromTheViewer() {
        val p = magnet(MagnetismOrientation.ALIGN_TO_SURFACE, floor, offset = 0f).update(towards(Vec3(0f, 0f, -2f)), 0)!!
        eq(Vec3(0f, 0f, -2f), p.position)
        eq(Vec3.UP, p.rotation.rotate(face))
        eq(Vec3(0f, 0f, -1f), p.up)
    }

    @Test fun keepUprightFacesTheViewerAboutYOnly() {
        val p = magnet(MagnetismOrientation.KEEP_UPRIGHT, floor, offset = 0f).update(towards(Vec3(2f, 0f, -2f)), 0)!!
        eq(Vec3(2f, 0f, -2f), p.position)
        eq(Vec3.UP, p.up)
        val f = p.rotation.rotate(face)
        assertEquals(0f, f.y, 1e-4f)
        assertTrue((f dot (eye - p.position).let { Vec3(it.x, 0f, it.z).normalized() }) > 0.999f)
    }

    @Test fun faceUserTiltsToLookAtTheViewer() {
        val p = magnet(MagnetismOrientation.FACE_USER, floor, offset = 0f).update(towards(Vec3(0f, 0f, -1.6f)), 0)!!
        val f = p.rotation.rotate(face)
        eq((eye - p.position).normalized(), f)
    }

    @Test fun autoMatchesTapToPlace() {
        val ray = towards(Vec3(1f, 1.5f, -3f))
        val hit = SurfaceHit(Vec3(1f, 1.5f, -3f), Vec3(0f, 0f, 1f), 3.2f)
        assertEquals(TapToPlace.previewPose(ray, hit, TapToPlaceConfig(surfaceOffsetM = 0.01f)), SurfaceMagnetism.target(ray, hit))
    }

    @Test fun normalPointingAwayIsFlippedToTheRaySide() {
        val back = SimPlane(Vec3(0f, 0f, -3f), Vec3(0f, 0f, -1f))
        val p = magnet(MagnetismOrientation.ALIGN_TO_SURFACE, back).update(towards(Vec3(0f, 1.6f, -3f)), 0)!!
        eq(Vec3(0f, 1.6f, -2.98f), p.position)
    }

    @Test fun missHoldsTheLastPoseByDefault() {
        val anchors = InMemoryWorldAnchors(listOf(wall))
        val m = SurfaceMagnetism(anchors, SurfaceMagnetismConfig(halfLifeMs = 0f))
        assertNull(m.update(towards(Vec3(0f, 5f, 0f)), 0)) // nothing yet
        val placed = m.update(towards(Vec3(0f, 1.6f, -3f)), 16)
        assertEquals(placed, m.update(towards(Vec3(0f, 5f, 0f)), 32))
        assertNull(m.surface)
    }

    @Test fun missFloatsAtTheMissDistanceWhenSet() {
        val m = SurfaceMagnetism(InMemoryWorldAnchors(), SurfaceMagnetismConfig(missDistanceM = 1.5f, halfLifeMs = 0f))
        eq(Vec3(0f, 1.6f, -1.5f), m.update(Ray3.of(eye, Vec3.FORWARD), 0)!!.position)
    }

    @Test fun surfacesBeyondTheMaxDistanceAreIgnored() {
        val far = SimPlane(Vec3(0f, 0f, -20f), Vec3(0f, 0f, 1f))
        val m = SurfaceMagnetism(InMemoryWorldAnchors(listOf(far)), SurfaceMagnetismConfig(maxDistanceM = 8f, halfLifeMs = 0f))
        assertNull(m.update(Ray3.of(eye, Vec3.FORWARD), 0))
        assertNull(m.surface)
    }

    @Test fun smoothingGlidesHalfWayPerHalfLife() {
        val m = SurfaceMagnetism(InMemoryWorldAnchors(listOf(wall)), SurfaceMagnetismConfig(surfaceOffsetM = 0f, halfLifeMs = 100f,
            orientation = MagnetismOrientation.ALIGN_TO_SURFACE))
        eq(Vec3(0f, 1.6f, -3f), m.update(towards(Vec3(0f, 1.6f, -3f)), 0)!!.position) // first update snaps
        val p = m.update(towards(Vec3(1f, 1.6f, -3f)), 100)!!
        eq(Vec3(0.5f, 1.6f, -3f), p.position)
        var last = p
        for (t in 116L..2_000L step 16) last = m.update(towards(Vec3(1f, 1.6f, -3f)), t)!!
        eq(Vec3(1f, 1.6f, -3f), last.position)
        m.reset()
        assertNull(m.pose)
    }
}
