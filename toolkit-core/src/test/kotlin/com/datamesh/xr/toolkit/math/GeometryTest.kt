// Copyright 2026 DataMesh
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

    /** The written-out (allocation-free) forms give the same bits as the vector forms they replaced. */
    @Test fun scalarFormsMatchTheVectorFormsToTheBit() {
        val random = java.util.Random(7)
        fun f() = (random.nextFloat() - 0.5f) * 4f
        fun bits(v: Vec3) = listOf(v.x.toRawBits(), v.y.toRawBits(), v.z.toRawBits())
        fun vectorRotate(q: Quat, v: Vec3): Vec3 {
            val u = Vec3(q.x, q.y, q.z)
            val t = (u cross v) * 2f
            return v + t * q.w + (u cross t)
        }
        repeat(10_000) {
            val a = Vec3(f(), f(), f()); val b = Vec3(f(), f(), f())
            val q = Quat.axisAngle(Vec3(f(), f(), f()), f())
            val pose = Pose3(Vec3(f(), f(), f()), q)
            assertEquals((a - b).length.toRawBits(), a.distanceTo(b).toRawBits())
            assertEquals(bits(vectorRotate(q, a)), bits(q.rotate(a)))
            assertEquals(bits(pose.position + vectorRotate(q, a)), bits(pose.transformPoint(a)))
            assertEquals(bits(vectorRotate(q.inverse(), a - pose.position)), bits(pose.inverseTransformPoint(a)))
            assertEquals(bits(vectorRotate(q.inverse(), a)), bits(q.inverseRotate(a)))
        }
        // Zero components keep their sign.
        assertEquals(bits(vectorRotate(Quat.IDENTITY, Vec3(-0f, 0f, -0f))), bits(Quat.IDENTITY.rotate(Vec3(-0f, 0f, -0f))))
    }
}
