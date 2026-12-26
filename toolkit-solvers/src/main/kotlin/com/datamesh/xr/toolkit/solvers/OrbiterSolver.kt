// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3

/** The edge of a parent panel an orbiter hangs from. */
public enum class OrbiterEdge {
    /** Below the parent. */
    BOTTOM,

    /** Above the parent. */
    TOP,

    /** To the parent's left. */
    LEFT,

    /** To the parent's right. */
    RIGHT,
}

/**
 * Panel-attached placement, like Jetpack XR's Orbiter (and MRTK3's panel-attached menus): a child sits just outside
 * one edge of its parent, in the parent's plane and rotation. A positive `offsetDp` moves it back toward the parent
 * (inward), so it overlaps the parent by that much, as the Orbiter offset does.
 */
public object OrbiterSolver {

    /**
     * The child's centre pose for a parent centred at [parent], [parentWidthM] x [parentHeightM], a child
     * [childWidthM] x [childHeightM] on [edge], [offsetDp] inward at [metresPerDp].
     */
    public fun attach(
        parent: Pose3,
        parentWidthM: Float,
        parentHeightM: Float,
        childWidthM: Float,
        childHeightM: Float,
        offsetDp: Float,
        metresPerDp: Float,
        edge: OrbiterEdge = OrbiterEdge.BOTTOM,
    ): Pose3 {
        val inward = offsetDp * metresPerDp
        val local = when (edge) {
            OrbiterEdge.BOTTOM -> Vec3(0f, -(parentHeightM / 2 + childHeightM / 2) + inward, 0f)
            OrbiterEdge.TOP -> Vec3(0f, parentHeightM / 2 + childHeightM / 2 - inward, 0f)
            OrbiterEdge.LEFT -> Vec3(-(parentWidthM / 2 + childWidthM / 2) + inward, 0f, 0f)
            OrbiterEdge.RIGHT -> Vec3(parentWidthM / 2 + childWidthM / 2 - inward, 0f, 0f)
        }
        return Pose3(parent.transformPoint(local), parent.rotation)
    }

    /**
     * Room a panel keeps free at its edge for an orbiter: the orbiter overlaps the panel by [orbiterOffsetDp], plus the
     * [gapDp] kept between the content and the orbiter. The orbiter's own size does not matter: it grows away from the
     * panel.
     */
    public fun clearance(orbiterOffsetDp: Float, gapDp: Float): Float = orbiterOffsetDp + gapDp
}
