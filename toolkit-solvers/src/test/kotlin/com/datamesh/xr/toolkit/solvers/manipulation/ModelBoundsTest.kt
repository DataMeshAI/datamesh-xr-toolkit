// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import androidx.xr.runtime.math.BoundingBox
import androidx.xr.runtime.math.Vector3
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Test

/** A model whose origin is not the centre of its bounds: the centre is what the manipulator moves, turns and scales. */
class ModelBoundsTest {
    // A machine part 22 x 16 x 11 cm with its origin at the middle of its base, as a glTF model usually has it.
    private val min = Vec3(-0.11f, 0f, -0.055f)
    private val max = Vec3(0.11f, 0.16f, 0.055f)
    private val bounds = ModelBounds.of(min, max)

    @Test fun ofMinMax() {
        assertVec(Vec3(0f, 0.08f, 0f), bounds.centre, 1e-6f)
        assertVec(Vec3(0.11f, 0.08f, 0.055f), bounds.halfExtents, 1e-6f)
    }

    @Test fun fromSceneCoreBoundingBox() {
        val box = BoundingBox.fromMinMax(Vector3(min.x, min.y, min.z), Vector3(max.x, max.y, max.z))
        assertEquals(bounds, box.toModelBounds())
    }

    @Test fun unturnedUnscaledEntityIsTheCentreMinusTheOffset() {
        val at = ManipulationTransform(Pose3(Vec3(0.3f, 1.2f, -0.6f)))
        assertVec(Vec3(0.3f, 1.12f, -0.6f), bounds.entityPose(at).position, 1e-6f)
    }

    @Test fun roundTripAtAnyPoseAndScale() {
        for (scale in listOf(0.25f, 0.5f, 1f, 2f, 4f)) for (angle in listOf(0f, 0.7f, 2.5f, -1.9f)) {
            val rotation = Quat.axisAngle(Vec3(0.3f, 1f, -0.2f).normalized(), angle)
            val t = ManipulationTransform(Pose3(Vec3(-0.4f, 1.3f, -0.7f), rotation), scale)
            val entity = bounds.entityPose(t)
            val back = bounds.transformOf(entity, scale)
            assertVec(t.pose.position, back.pose.position, 1e-5f)
            assertSameRotation(t.pose.rotation, back.pose.rotation, 1e-5f)
            assertEquals(scale, back.scale, 0f)
        }
    }

    @Test fun boxMatchesTheModelCornersWherever() {
        // The manipulator's box at a transform covers exactly the model's own min and max corners, placed and scaled
        // by the entity pose: what is hit tested is what is drawn.
        val rotation = Quat.axisAngle(Vec3.UP, 0.9f) * Quat.axisAngle(Vec3(1f, 0f, 0f), 0.3f)
        val t = ManipulationTransform(Pose3(Vec3(0.2f, 1.1f, -0.6f), rotation), 1.7f)
        val entity = bounds.entityPose(t)
        val box = bounds.box(t)
        for (i in 0 until 8) {
            val local = Vec3(if (i and 1 != 0) max.x else min.x, if (i and 2 != 0) max.y else min.y, if (i and 4 != 0) max.z else min.z)
            assertVec(entity.transformPoint(local * t.scale), box.corners[i], 1e-5f)
        }
    }

    @Test fun centredModelChangesNothing() {
        val centred = ModelBounds.of(Vec3(-0.1f, -0.1f, -0.1f), Vec3(0.1f, 0.1f, 0.1f))
        val t = ManipulationTransform(Pose3(Vec3(1f, 2f, 3f), Quat.axisAngle(Vec3.UP, 1f)), 3f)
        assertVec(t.pose.position, centred.entityPose(t).position, 1e-6f)
    }
}
