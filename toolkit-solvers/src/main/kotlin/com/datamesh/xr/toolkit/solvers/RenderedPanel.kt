// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.math.Pose3

/**
 * A flat panel as the wearer sees it: where its centre really is and how large it is drawn, in ActivitySpace.
 *
 * In Full Space Android XR can draw a panel scaled up (about 1.75 times on the Android XR emulator and on an XREAL Aura)
 * while the panel's own `getPose()`, `getScale()` and `size` report it unscaled. Content placed beside the reported
 * rectangle then lands on the panel. Place it from a [RenderedPanel] instead: read one with a [RenderedPanelProbe], or
 * build one with [of]. Pure math: no Android types.
 *
 * @property pose the panel's centre in ActivitySpace, its +Z the face it shows (toward the viewer).
 * @property widthM the panel's width as drawn, metres.
 * @property heightM the panel's height as drawn, metres.
 * @property scale how many times larger than its `size` the panel is drawn: every scale between the panel's `size` and
 *   ActivitySpace, the panel's own and the system's, multiplied together. 1 for a panel drawn as large as its `size`.
 *   [toSize] and [toDrawn] convert with it.
 */
public data class RenderedPanel(val pose: Pose3, val widthM: Float, val heightM: Float, val scale: Float = 1f) {

    /**
     * The `size` (metres) to give the panel for it to be drawn [drawnM] large: [drawnM] divided by [scale]. To make a
     * panel 1 m wide as the wearer sees it, set its width to `toSize(1f)`. [drawnM] unchanged when [scale] is not
     * positive.
     */
    public fun toSize(drawnM: Float): Float = if (scale > 0f) drawnM / scale else drawnM

    /** How large a `size` of [sizeM] metres is drawn: [sizeM] times [scale]. The inverse of [toSize]. */
    public fun toDrawn(sizeM: Float): Float = sizeM * scale

    /** Constructors. */
    public companion object {
        /**
         * The panel as drawn, from an entity at the panel's centre that is its child (identity local pose and scale),
         * read in ActivitySpace: its [childPose] and uniform [childScale] include every scale the system applies to the
         * panel. [sizeWidthM] and [sizeHeightM] are the panel's `size`, as SceneCore reports it. This is what
         * [RenderedPanelProbe.read] does.
         */
        public fun of(childPose: Pose3, childScale: Float, sizeWidthM: Float, sizeHeightM: Float): RenderedPanel =
            RenderedPanel(childPose, sizeWidthM * childScale, sizeHeightM * childScale, childScale)
    }
}
