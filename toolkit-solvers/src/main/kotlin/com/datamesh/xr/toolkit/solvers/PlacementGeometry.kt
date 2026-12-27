// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3

/**
 * The geometry shared by the manipulation constraints (`TransformConstraints.faceUser`, `fixedDistance`) and the solver
 * chain steps ([PoseSteps.faceUser], [PoseSteps.fixedDistance]). Pure; scalar maths where it saves temporaries.
 */
internal object PlacementGeometry {
    /** Closer to the eye than this, metres, and there is no direction to face or to place along. */
    const val MIN_M: Float = 1e-4f

    /**
     * The rotation whose face (+Z) points at [eye] from [position] (with [back], away from it), turned about +Y only
     * when [yawOnly]; the convention of [FollowSolver]. Null when [position] is (horizontally, for [yawOnly]) at the
     * eye, so the caller keeps the rotation it had.
     */
    fun faceToward(position: Vec3, eye: Vec3, yawOnly: Boolean, back: Boolean): Quat? {
        // lookRotation points -Z along its argument, so -Z goes away from the eye and +Z faces it.
        val s = if (back) -1f else 1f
        val dx = (position.x - eye.x) * s
        val dy = if (yawOnly) 0f else (position.y - eye.y) * s
        val dz = (position.z - eye.z) * s
        if (dx * dx + dy * dy + dz * dz < MIN_M * MIN_M) return null
        return Quat.lookRotation(Vec3(dx, dy, dz))
    }

    /**
     * The point [distanceM] from [eye] in the direction of [position]; along [fallback] (normalised here) when
     * [position] is at the eye.
     */
    fun atDistance(eye: Vec3, position: Vec3, distanceM: Float, fallback: Vec3): Vec3 {
        val dx = position.x - eye.x
        val dy = position.y - eye.y
        val dz = position.z - eye.z
        val len = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
        if (len < MIN_M) return eye + fallback.normalized() * distanceM
        val k = distanceM / len
        return Vec3(eye.x + dx * k, eye.y + dy * k, eye.z + dz * k)
    }
}
