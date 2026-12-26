// Copyright 2026 The DataMesh XR Toolkit Authors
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
import com.datamesh.xr.toolkit.solvers.TapToPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Far pinch and tap to place together, as docs/placement.md shows: the simulated right hand aims its ray ([HandRay]) at
 * the floor, [TapToPlace] previews there, and the start of a pinch ([PinchRecognizer]) confirms. Pure Kotlin on a
 * virtual clock, no XR session.
 */
class PinchToPlaceTest {
    private var now = 0L
    private val sim = SimulatedHandSource({ HeadPose.DEFAULT }, SimHandConfig(animationMs = 0), clock = { now })
    private val floor = InMemoryWorldAnchors(listOf(SimPlane(Vec3.ZERO, Vec3.UP)))
    private val tap = TapToPlace(floor)
    private val ray = HandRay()
    private val pinch = PinchRecognizer()
    private var wasPinching = true // a pinch already held when placing starts does not confirm

    /** One 16 ms frame: aim the preview along the hand ray, confirm on the frame a pinch starts. */
    private fun frame() {
        sim.tick()
        val f = sim.frames.value
        ray.update(f.right, f.head, f.timeMs)?.let { tap.aim(it) }
        val pinching = pinch.update(f.right)
        if (pinching && !wasPinching) tap.confirm(f.timeMs)
        wasPinching = pinching
        tap.update(f.timeMs)
        now += 16
    }

    @Test fun aimThenPinchAnchorsTheContentWhereTheRayMeetsTheFloor() {
        val target = Vec3(0.3f, 0f, -2f)
        tap.start()
        sim.aimAt(HandSide.RIGHT, target, durationMs = 0)
        repeat(30) { frame() }
        assertEquals(TapToPlace.Phase.PLACING, tap.phase)
        val preview = tap.pose!!.position
        assertEquals(target.x, preview.x, 0.15f)
        assertEquals(target.z, preview.z, 0.15f)

        sim.pinch(HandSide.RIGHT, down = true)
        repeat(30) { frame() }
        assertEquals(TapToPlace.Phase.PLACED, tap.phase)
        assertEquals(1, floor.anchors.size)
        val placed = tap.pose!!.position
        assertEquals(preview.x, placed.x, 0.05f)
        assertEquals(preview.z, placed.z, 0.05f)
        assertEquals(0.01f, placed.y, 0.02f) // on the floor, offset along its normal

        // Releasing the pinch and aiming elsewhere does not move placed content.
        sim.pinch(HandSide.RIGHT, down = false)
        sim.aimAt(HandSide.RIGHT, Vec3(-0.5f, 0f, -1.5f), durationMs = 0)
        repeat(30) { frame() }
        assertTrue(tap.pose!!.position.distanceTo(placed) < 1e-3f)
    }

    @Test fun aPinchHeldBeforePlacingStartsDoesNotConfirm() {
        sim.aimAt(HandSide.RIGHT, Vec3(0f, 0f, -2f), durationMs = 0)
        sim.pinch(HandSide.RIGHT, down = true)
        repeat(10) { frame() }
        tap.start()
        repeat(30) { frame() }
        assertEquals(TapToPlace.Phase.PLACING, tap.phase)
    }
}
