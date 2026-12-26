// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.math

import org.junit.Assert.assertEquals
import org.junit.Test

class GeometryTest {
    private fun near(a: Vec3, b: Vec3, eps: Float = 1e-4f) {
        assertEquals(a.x, b.x, eps); assertEquals(a.y, b.y, eps); assertEquals(a.z, b.z, eps)
    }

    @Test fun yawTurnsForwardToTheLeft() {
        val q = Quat.axisAngle(Vec3.UP, Math.toRadians(90.0).toFloat())
        near(Vec3(-1f, 0f, 0f), q.rotate(Vec3.FORWARD))
    }

    @Test fun lookRotationPointsMinusZAlongForward() {
        val f = Vec3(1f, 0f, -1f).normalized()
        val q = Quat.lookRotation(f)
        near(f, q.rotate(Vec3.FORWARD))
        near(Vec3.UP, q.rotate(Vec3.UP))
    }

    @Test fun poseRoundTrips() {
        val pose = Pose3(Vec3(1f, 2f, 3f), Quat.axisAngle(Vec3(0.3f, 1f, 0.2f), 1.1f))
        val p = Vec3(-0.4f, 0.5f, 2f)
        near(p, pose.inverseTransformPoint(pose.transformPoint(p)))
        near(p, pose.inverse().transformPoint(pose.transformPoint(p)))
    }
}
