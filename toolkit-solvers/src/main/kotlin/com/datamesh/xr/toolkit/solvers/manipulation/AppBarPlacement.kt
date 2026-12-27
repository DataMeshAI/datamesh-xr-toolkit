// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3

/**
 * Where an object's app bar goes (`XrAppBar` in toolkit-ui): just below the object's bounds, on the side facing the
 * user, turned to face them about the vertical axis only.
 */
public object AppBarPlacement {
    /**
     * The app bar's pose (its centre, +Z out of its face toward [eye]) for an object with bounds [box]: [gapM] below the
     * lowest corner, at the front of the box as seen from [eye].
     */
    public fun pose(box: OrientedBox, eye: Vec3, gapM: Float = 0.03f): Pose3 {
        val c = box.centre
        val corners = box.corners
        val toEye = Vec3(eye.x - c.x, 0f, eye.z - c.z).normalized().let { if (it == Vec3.ZERO) -Vec3.FORWARD else it }
        val front = corners.maxOf { (it - c) dot toEye }
        val bottom = corners.minOf { it.y }
        val at = Vec3(c.x, bottom - gapM, c.z) + toEye * front
        return Pose3(at, Quat.lookRotation(-toEye))
    }
}
