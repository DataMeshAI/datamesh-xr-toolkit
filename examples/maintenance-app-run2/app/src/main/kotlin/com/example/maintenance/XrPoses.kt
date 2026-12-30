// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import androidx.xr.runtime.math.Pose
import androidx.xr.runtime.math.Quaternion
import androidx.xr.runtime.math.Vector3
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3

/** A toolkit pose as a Jetpack XR pose (both in metres, the same axes). */
internal fun Pose3.toRuntime(): Pose =
    Pose(Vector3(position.x, position.y, position.z), Quaternion(rotation.x, rotation.y, rotation.z, rotation.w))

/** A Jetpack XR pose as a toolkit pose. */
internal fun Pose.toPose3(): Pose3 =
    Pose3(Vec3(translation.x, translation.y, translation.z), Quat(rotation.x, rotation.y, rotation.z, rotation.w))
