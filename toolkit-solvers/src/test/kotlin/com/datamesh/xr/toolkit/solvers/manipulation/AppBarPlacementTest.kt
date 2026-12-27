// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Test

/** The app bar sits under the bounds, at the front, facing the eye. */
class AppBarPlacementTest {
    @Test fun underTheFrontFacingTheEye() {
        val box = OrientedBox(Pose3(Vec3(0f, 1.2f, -1f)), Vec3(0.2f, 0.1f, 0.1f))
        val pose = AppBarPlacement.pose(box, eye = Vec3(0f, 1.6f, 0f), gapM = 0.02f)
        assertVec(Vec3(0f, 1.08f, -0.9f), pose.position)
        assertVec(Vec3(0f, 0f, 1f), pose.rotation.rotate(Vec3(0f, 0f, 1f)))
    }

    @Test fun followsTheEyeAroundATurnedBox() {
        val box = OrientedBox(Pose3(Vec3(0f, 1f, 0f), Quat.axisAngle(Vec3.UP, deg(45f))), Vec3(0.1f, 0.1f, 0.1f))
        val pose = AppBarPlacement.pose(box, eye = Vec3(2f, 1.6f, 0f))
        // Seen from +X the turned cube's nearest corner is 0.1 * sqrt(2) out; the bar's face (+Z) points at the eye.
        assertVec(Vec3(0.1414f, 0.87f, 0f), pose.position)
        assertVec(Vec3.RIGHT, pose.rotation.rotate(Vec3(0f, 0f, 1f)))
    }
}
