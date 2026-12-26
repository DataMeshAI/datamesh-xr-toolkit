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

    @Test fun rayHitsAPlaneInFrontAndMissesOneBehind() {
        val ray = Ray3.of(Vec3(0f, 1.5f, 0f), Vec3(0f, 0f, -2f))
        assertEquals(2f, ray.intersectPlane(Vec3(0f, 0f, -2f), Vec3(0f, 0f, 1f))!!, 1e-5f)
        near(Vec3(0f, 1.5f, -2f), ray.at(2f))
        assertEquals(null, ray.intersectPlane(Vec3(0f, 0f, 1f), Vec3(0f, 0f, 1f)))
        assertEquals(null, ray.intersectPlane(Vec3(0f, 0f, -2f), Vec3(1f, 0f, 0f)))
    }

    @Test fun rayToLocalMatchesTheInversePose() {
        val pose = Pose3(Vec3(0.5f, 1f, -2f), Quat.axisAngle(Vec3.UP, 0.7f))
        val ray = Ray3.of(Vec3(0f, 1.2f, 0f), Vec3(0.3f, -0.1f, -1f))
        val local = ray.toLocal(pose)
        near(pose.inverseTransformPoint(ray.at(1.3f)), local.at(1.3f))
    }
}
