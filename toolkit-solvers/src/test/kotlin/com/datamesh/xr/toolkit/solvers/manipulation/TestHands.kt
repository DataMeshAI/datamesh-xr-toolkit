// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals

/** A minimal hand for the tests: its pinch point at [at], thumb and index tips 1 cm apart when pinching, 6 cm when not. */
internal fun testHand(side: HandSide, at: Vec3, pinching: Boolean, rotation: Quat = Quat.IDENTITY): HandFrame {
    val gap = if (pinching) 0.005f else 0.03f
    fun p(local: Vec3) = Pose3(at + rotation.rotate(local), rotation)
    return HandFrame(side, true, mapOf(
        HandJoint.THUMB_TIP to p(Vec3(-gap, 0f, 0f)),
        HandJoint.INDEX_TIP to p(Vec3(gap, 0f, 0f)),
        HandJoint.INDEX_PROXIMAL to p(Vec3(0f, 0.02f, 0.05f)),
        HandJoint.PALM to p(Vec3(0f, 0.03f, 0.07f)),
        HandJoint.WRIST to p(Vec3(0f, 0.03f, 0.1f)),
    ))
}

internal fun assertVec(expected: Vec3, actual: Vec3, tol: Float = 1e-3f) {
    assertEquals("x", expected.x, actual.x, tol); assertEquals("y", expected.y, actual.y, tol); assertEquals("z", expected.z, actual.z, tol)
}

/** Whether two rotations turn vectors the same way. */
internal fun assertSameRotation(expected: Quat, actual: Quat, tol: Float = 1e-3f) {
    for (v in listOf(Vec3.RIGHT, Vec3.UP, Vec3.FORWARD)) assertVec(expected.rotate(v), actual.rotate(v), tol)
}

internal fun deg(d: Float): Float = Math.toRadians(d.toDouble()).toFloat()
