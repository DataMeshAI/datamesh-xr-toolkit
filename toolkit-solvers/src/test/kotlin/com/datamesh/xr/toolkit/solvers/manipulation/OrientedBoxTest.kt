// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Box corners, distance and ray hits. */
class OrientedBoxTest {
    private val box = OrientedBox(Pose3(Vec3(0f, 1f, -2f)), Vec3(0.5f, 0.25f, 0.1f))

    @Test fun cornersFollowTheBitOrder() {
        assertVec(Vec3(-0.5f, 0.75f, -2.1f), box.corners[0])
        assertVec(Vec3(0.5f, 1.25f, -1.9f), box.corners[7])
        assertVec(Vec3(0.5f, 0.75f, -2.1f), box.corners[1])
    }

    @Test fun distanceIsZeroInside() {
        assertTrue(box.contains(Vec3(0.4f, 1.2f, -2f)))
        assertEquals(0.3f, box.distanceTo(Vec3(0.8f, 1f, -2f)), 1e-4f)
        assertFalse(box.contains(Vec3(0f, 1f, -1.8f)))
    }

    @Test fun rayHitsTheNearFace() {
        assertEquals(1.9f, box.intersect(Ray3.of(Vec3(0f, 1f, 0f), Vec3.FORWARD))!!, 1e-4f)
        assertNull(box.intersect(Ray3.of(Vec3(0f, 1f, 0f), Vec3(0f, 0f, 1f))))
        assertNull(box.intersect(Ray3.of(Vec3(0f, 2f, 0f), Vec3.FORWARD)))
        assertEquals(0f, box.intersect(Ray3.of(Vec3(0f, 1f, -2f), Vec3.FORWARD))!!, 1e-6f)
    }

    @Test fun rotatedBoxAndScaledTransform() {
        val turned = OrientedBox(Pose3(Vec3(0f, 1f, -2f), Quat.axisAngle(Vec3.UP, deg(90f))), Vec3(0.5f, 0.25f, 0.1f))
        // Turned 90 degrees, its long side runs along z: the ray meets it 0.5 m before the centre.
        assertEquals(1.5f, turned.intersect(Ray3.of(Vec3(0f, 1f, 0f), Vec3.FORWARD))!!, 1e-4f)
        val scaled = OrientedBox.of(ManipulationTransform(Pose3(), 2f), Vec3(0.1f, 0.1f, 0.1f))
        assertVec(Vec3(0.2f, 0.2f, 0.2f), scaled.halfExtents)
    }
}
