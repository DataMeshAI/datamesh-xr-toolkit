// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandShapeModelTest {
    private val shapes = listOf(HandShape.OPEN, HandShape.POINTING, HandShape.AIMING, HandShape.PINCHING)

    @Test fun everyJointIsPlaced() {
        for (side in HandSide.entries) for (s in shapes) {
            assertEquals(HandJoint.entries.toSet(), HandShapeModel.local(side, s).keys)
        }
    }

    @Test fun leftIsTheMirrorOfRight() {
        for (s in shapes) {
            val r = HandShapeModel.local(HandSide.RIGHT, s)
            val l = HandShapeModel.local(HandSide.LEFT, s)
            for (j in HandJoint.entries) {
                val a = r.getValue(j).position; val b = l.getValue(j).position
                assertEquals(a.x, -b.x, 1e-6f); assertEquals(a.y, b.y, 1e-6f); assertEquals(a.z, b.z, 1e-6f)
            }
        }
    }

    @Test fun pinchingTouchesThumbToIndex() {
        val j = HandShapeModel.local(HandSide.RIGHT, HandShape.PINCHING)
        val gap = (j.getValue(HandJoint.THUMB_TIP).position - j.getValue(HandJoint.INDEX_TIP).position).length
        assertTrue("gap $gap", gap < 1e-4f)
        val open = HandShapeModel.local(HandSide.RIGHT, HandShape.AIMING)
        assertTrue((open.getValue(HandJoint.THUMB_TIP).position - open.getValue(HandJoint.INDEX_TIP).position).length > 0.02f)
    }

    @Test fun pointingKeepsTheIndexOutAndCurlsTheRest() {
        val j = HandShapeModel.local(HandSide.RIGHT, HandShape.POINTING)
        assertTrue(j.getValue(HandJoint.INDEX_TIP).position.z < -0.1f)
        assertTrue(j.getValue(HandJoint.MIDDLE_TIP).position.z > -0.06f)
    }

    @Test fun jointsArePlacedByThePalmPose() {
        val palm = Pose3(Vec3(1f, 2f, 3f))
        val local = HandShapeModel.local(HandSide.RIGHT, HandShape.OPEN).getValue(HandJoint.INDEX_TIP).position
        val placed = HandShapeModel.joints(HandSide.RIGHT, palm, HandShape.OPEN).getValue(HandJoint.INDEX_TIP).position
        assertTrue(placed.distanceTo(local + Vec3(1f, 2f, 3f)) < 1e-6f)
    }

    @Test fun lerpBlendsEveryFinger() {
        assertEquals(HandShape(0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f), HandShape.OPEN.lerp(HandShape(1f, 1f, 1f, 1f, 1f, 1f), 0.5f))
    }
}
