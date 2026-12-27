// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Test

/** The SceneCore adapter's pose conversion keeps position and rotation. */
class EntityManipulationTest {
    @Test fun poseRoundTrip() {
        val pose = Pose3(Vec3(0.1f, 1.2f, -0.7f), Quat.axisAngle(Vec3(1f, 2f, 3f), 0.8f))
        val back = pose.toXrPose().toPose3()
        assertVec(pose.position, back.position, 1e-5f)
        assertSameRotation(pose.rotation, back.rotation, 1e-4f)
    }
}
