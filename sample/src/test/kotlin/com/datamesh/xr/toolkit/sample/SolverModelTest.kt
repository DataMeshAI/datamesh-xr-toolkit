// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** The solvers page's model: it follows the gaze's snap, and stays put while held or while the gaze is on the main panel. */
class SolverModelTest {
    private val floor = Vec3.UP
    private fun head(yawDeg: Float) = Pose3(Vec3(0f, 1.5f, 0f), Quat.axisAngle(Vec3.UP, Math.toRadians(yawDeg.toDouble()).toFloat()))

    @Test fun followsTheSnapUntilHeld() {
        val m = SolverModel()
        val first = m.update(false, Pose3(Vec3(0f, 0f, -1.5f)), true, floor, head(0f))!!
        assertEquals(Vec3(0f, 0f, -1.5f), first.position)
        val held = m.update(true, Pose3(Vec3(1f, 0f, -1.5f)), true, floor, head(30f))
        assertEquals("held: stays", first, held)
        val again = m.update(false, Pose3(Vec3(1f, 0f, -1.5f)), true, floor, head(30f))!!
        assertEquals(Vec3(1f, 0f, -1.5f), again.position)
    }

    @Test fun withNoPlaneItFloatsAheadButNotWhileHeld() {
        val m = SolverModel()
        val ahead = m.update(false, Pose3(Vec3(0f, 1.5f, -1.5f)), false, null, head(0f))!!
        assertEquals(0.8f, Vec3(ahead.position.x, 1.5f, ahead.position.z).distanceTo(Vec3(0f, 1.5f, 0f)), 1e-3f)
        // Turning the head while held (or while looking at the main panel to press Hold) does not move it.
        assertEquals(ahead, m.update(true, Pose3(Vec3(0f, 1.5f, -1.5f)), false, null, head(60f)))
        assertNotEquals(ahead, m.update(false, Pose3(Vec3(0f, 1.5f, -1.5f)), false, null, head(60f)))
    }

    @Test fun onAWallItIsPushedOut() {
        val wall = Pose3(Vec3(0f, 1.2f, -2f))
        val p = SolverModel().update(false, wall, true, Vec3(0f, 0f, 1f), head(0f))!!
        assertEquals(-2f + SampleModel.Bounds.halfExtents.z, p.position.z, 1e-5f)
    }
}
