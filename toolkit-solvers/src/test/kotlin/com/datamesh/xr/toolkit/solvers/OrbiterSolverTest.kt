// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbiterSolverTest {
    private val mpd = 0.001f

    @Test fun bottomOrbiterHangsUnderTheParentOverlappingByTheOffset() {
        val parent = Pose3(Vec3(0f, 1.5f, -1.75f))
        val child = OrbiterSolver.attach(parent, 0.6f, 0.4f, 0.5f, 0.1f, offsetDp = 20f, metresPerDp = mpd)
        // Child's top edge = parent's bottom edge + 20 dp.
        assertEquals(1.5f - 0.2f + 0.02f, child.position.y + 0.05f, 1e-5f)
        assertEquals(0f, child.position.x, 1e-6f); assertEquals(-1.75f, child.position.z, 1e-6f)
        assertEquals(parent.rotation, child.rotation)
    }

    @Test fun followsTheParentsRotation() {
        val parent = Pose3(Vec3(1f, 1f, -1f), Quat.axisAngle(Vec3.UP, 0.7f))
        val child = OrbiterSolver.attach(parent, 0.6f, 0.4f, 0.5f, 0.1f, 0f, mpd, OrbiterEdge.RIGHT)
        val local = parent.inverseTransformPoint(child.position)
        assertEquals(0.3f + 0.25f, local.x, 1e-5f); assertEquals(0f, local.y, 1e-5f); assertEquals(0f, local.z, 1e-5f)
        for (edge in OrbiterEdge.entries) {
            val l = parent.inverseTransformPoint(OrbiterSolver.attach(parent, 0.6f, 0.4f, 0.2f, 0.2f, 0f, mpd, edge).position)
            assertTrue(when (edge) {
                OrbiterEdge.BOTTOM -> l.y < -0.2f; OrbiterEdge.TOP -> l.y > 0.2f
                OrbiterEdge.LEFT -> l.x < -0.3f; OrbiterEdge.RIGHT -> l.x > 0.3f
            })
        }
    }

    @Test fun clearanceIsOffsetPlusGap() {
        // A typical card layout: orbiter offset 20 dp, dock gap 20 dp, so 40 dp.
        assertEquals(40f, OrbiterSolver.clearance(20f, 20f), 0f)
    }
}
