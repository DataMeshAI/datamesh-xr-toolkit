// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import com.datamesh.xr.toolkit.anchors.InMemoryWorldAnchors
import com.datamesh.xr.toolkit.anchors.SimPlane
import com.datamesh.xr.toolkit.input.HandRay
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.input.PinchRecognizer
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.SimHandConfig
import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import com.datamesh.xr.toolkit.solvers.MagnetismOrientation
import com.datamesh.xr.toolkit.solvers.SurfaceMagnetism
import com.datamesh.xr.toolkit.solvers.SurfaceMagnetismConfig
import com.datamesh.xr.toolkit.solvers.TapToPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3D content on a wall, with no XR session: the simulated right hand aims at a simulated wall 2 m ahead, a
 * [SurfaceMagnetism] cursor slides over the wall after the hand ray, and the start of a pinch anchors the content there
 * with [TapToPlace]. On a device the same code runs on `ArCoreWorldAnchors` (real planes), and SceneCore holds the
 * content on the anchor's `AnchorSpace`.
 */
class WallPlacementTest {
    private var now = 0L
    private val sim = SimulatedHandSource({ HeadPose.DEFAULT }, SimHandConfig(animationMs = 0), clock = { now })

    // tutorial:k3-setup begin
    // A wall 2 m ahead, facing the wearer (+Z). On a device: ArCoreWorldAnchors(session, scope) with plane tracking.
    private val room = InMemoryWorldAnchors(listOf(SimPlane(centre = Vec3(0f, 1.5f, -2f), normal = Vec3(0f, 0f, 1f))))
    private val cursor = SurfaceMagnetism(room, SurfaceMagnetismConfig(orientation = MagnetismOrientation.ALIGN_TO_SURFACE))
    private val tap = TapToPlace(room)
    private val ray = HandRay()
    private val pinch = PinchRecognizer()
    private var wasPinching = true // a pinch already held when placing starts does not confirm
    // tutorial:k3-setup end

    // tutorial:k3-frame begin
    /** One 16 ms frame: the cursor and the preview follow the hand ray; the frame a pinch starts confirms. */
    private fun frame() {
        sim.tick()
        val f = sim.frames.value
        ray.update(f.right, f.head, f.timeMs)?.let { r ->
            cursor.update(r, f.timeMs)
            if (tap.phase == TapToPlace.Phase.PLACING) tap.aim(r)
        }
        val pinching = pinch.update(f.right)
        if (pinching && !wasPinching && tap.phase == TapToPlace.Phase.PLACING) tap.confirm(f.timeMs)
        wasPinching = pinching
        tap.update(f.timeMs)
        now += 16
    }
    // tutorial:k3-frame end

    // tutorial:k3-test begin
    @Test fun aimAtTheWallThenPinchAnchorsTheContentOnIt() {
        val spot = Vec3(0.4f, 1.4f, -2f)
        tap.start()
        sim.aimAt(HandSide.RIGHT, spot, durationMs = 0)
        repeat(30) { frame() }
        val onWall = cursor.pose!!
        assertEquals("the cursor sits on the wall", -2f + 0.01f, onWall.position.z, 0.02f)
        assertEquals(spot.x, onWall.position.x, 0.15f)
        assertEquals(spot.y, onWall.position.y, 0.15f)
        assertTrue("and lies flat on it", onWall.rotation.rotate(Vec3(0f, 0f, 1f)).distanceTo(Vec3(0f, 0f, 1f)) < 0.05f)

        sim.pinch(HandSide.RIGHT, down = true)
        repeat(10) { frame() }
        assertEquals(TapToPlace.Phase.PLACED, tap.phase)
        assertEquals(1, room.anchors.size)
        val placed = tap.pose!!.position
        assertEquals(-2f + 0.01f, placed.z, 0.02f)
        assertTrue("anchored where the cursor was", placed.distanceTo(onWall.position) < 0.05f)
    }
    // tutorial:k3-test end
}
