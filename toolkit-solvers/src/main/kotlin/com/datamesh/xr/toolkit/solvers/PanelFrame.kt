// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3

/**
 * A point in a panel's own frame, as Compose lays the panel out.
 *
 * @property xDp right from the panel's top-left corner, dp.
 * @property yDp DOWN from the panel's top-left corner, dp.
 * @property depthM how far in front of the panel's face (its +Z side, toward the viewer) the point is, metres;
 *   negative is behind the face (pushed in).
 */
public data class PanelPoint(val xDp: Float, val yDp: Float, val depthM: Float)

/**
 * Conversions between ActivitySpace (metres, +Y up) and a flat panel's Compose frame (dp, origin top-left, y down) for
 * a panel whose centre is at `centre` (its +Z the face it shows), `widthDp` x `heightDp` large, at `metresPerDp`. The
 * poke hit test and the simulated-hand overlay use these with the hand-menu layout's rectangles.
 */
public object PanelFrame {

    /** [world] in the panel's frame. */
    public fun toPanel(world: Vec3, centre: Pose3, widthDp: Float, heightDp: Float, metresPerDp: Float): PanelPoint {
        val local = centre.inverseTransformPoint(world)
        return PanelPoint(widthDp / 2 + local.x / metresPerDp, heightDp / 2 - local.y / metresPerDp, local.z)
    }

    /** The world point at ([xDp], [yDp]) on the panel, [depthM] in front of its face. */
    public fun toWorld(xDp: Float, yDp: Float, centre: Pose3, widthDp: Float, heightDp: Float, metresPerDp: Float, depthM: Float = 0f): Vec3 =
        centre.transformPoint(Vec3((xDp - widthDp / 2) * metresPerDp, (heightDp / 2 - yDp) * metresPerDp, depthM))

    /** The world point of [point] on the panel. */
    public fun toWorld(point: PanelPoint, centre: Pose3, widthDp: Float, heightDp: Float, metresPerDp: Float): Vec3 =
        toWorld(point.xDp, point.yDp, centre, widthDp, heightDp, metresPerDp, point.depthM)
}
