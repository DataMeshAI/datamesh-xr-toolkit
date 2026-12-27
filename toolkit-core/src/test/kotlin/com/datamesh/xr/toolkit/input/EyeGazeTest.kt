// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EyeGazeTest {
    private val left = EyeSample(Pose3(Vec3(-0.03f, 1.6f, 0f)))
    private val right = EyeSample(Pose3(Vec3(0.03f, 1.6f, 0f)))
    private val head = Pose3(Vec3(0f, 1.6f, 0f))

    private fun assertVec(e: Vec3, a: Vec3) {
        assertEquals(e.x, a.x, 1e-4f); assertEquals(e.y, a.y, 1e-4f); assertEquals(e.z, a.z, 1e-4f)
    }

    private class FakeSource(override val available: Boolean, private val ray: Ray3?) : EyeGazeSource {
        override fun gaze(): Ray3? = ray
    }

    @Test fun twoEyesGiveTheMidpointAndTheMeanDirection() {
        val turned = EyeSample(Pose3(right.pose.position, Quat.axisAngle(Vec3.UP, Math.toRadians(-20.0).toFloat())))
        val ray = EyeGaze.ray(left, turned)!!
        assertVec(Vec3(0f, 1.6f, 0f), ray.origin)
        assertEquals(1f, ray.direction.length, 1e-4f)
        // Half way between straight ahead and 20 degrees to the right.
        assertEquals(10f, Math.toDegrees(kotlin.math.acos((ray.direction dot Vec3(0f, 0f, -1f)).toDouble())).toFloat(), 0.1f)
        assertEquals(true, ray.direction.x > 0f)
    }

    @Test fun closedOrUntrackedEyesAreLeftOut() {
        assertVec(left.pose.position, EyeGaze.ray(left, right.copy(open = false))!!.origin)
        assertVec(right.pose.position, EyeGaze.ray(left.copy(tracked = false), right)!!.origin)
        assertNull(EyeGaze.ray(left.copy(open = false), right.copy(tracked = false)))
        assertNull(EyeGaze.ray(null, null))
    }

    @Test fun pickUsesTheEyesOnlyWhenAvailableAndKnown() {
        val eyes = Ray3(Vec3(0f, 1.6f, 0f), Vec3(0f, -1f, 0f))
        assertEquals(eyes, EyeGaze.pick(FakeSource(true, eyes), head))
        val headRay = HeadGazeDwell.ray(head)
        assertEquals(headRay, EyeGaze.pick(FakeSource(false, eyes), head))
        assertEquals(headRay, EyeGaze.pick(FakeSource(true, null), head))
        assertEquals(headRay, EyeGaze.pick(null, head))
        assertNull(EyeGaze.pick(null, null))
    }
}
