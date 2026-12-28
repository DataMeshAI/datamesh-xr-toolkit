// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import androidx.xr.runtime.Session
import androidx.xr.runtime.math.Pose
import androidx.xr.scenecore.Entity
import androidx.xr.scenecore.PanelEntity
import androidx.xr.scenecore.Space
import com.datamesh.xr.toolkit.solvers.manipulation.toPose3

/**
 * Reads where [panel] is drawn and how large ([RenderedPanel]), for placing content beside it. Works for the main panel
 * (`session.scene.mainPanelEntity`) and any other [PanelEntity].
 *
 * The panel's own pose, scale and `size` leave out the scale Android XR applies in Full Space (see [RenderedPanel]). A
 * child entity's pose and scale in ActivitySpace include it, so the probe adds one empty child at the panel's centre
 * and reads that. The child is made on the first [read] and reused by every later one; it is never disposed and
 * belongs to [panel] in [session], so keep one probe per panel (and make a new one with a new session).
 *
 * ```kotlin
 * val probe = RenderedPanelProbe(session, session.scene.mainPanelEntity)
 * val main = probe.read()                     // centre and size as the wearer sees them
 * val rightEdge = main.pose.transformPoint(Vec3(main.widthM / 2, 0f, 0f))
 * panel.size = FloatSize2d(main.toSize(1.2f), panel.size.height)  // 1.2 m wide as drawn
 * ```
 *
 * Call [read] when you place something, or each frame if you follow the panel: it makes no entity after the first
 * call. Each call allocates the [RenderedPanel] it returns (budgeted in docs/performance.md) and whatever SceneCore
 * allocates for `getPose` and `getScale`. On the SceneCore thread (the main thread), like any entity call.
 */
public class RenderedPanelProbe(private val session: Session, public val panel: PanelEntity) {
    private var child: Entity? = null

    /** The panel as drawn now: its centre in ActivitySpace, its size as the wearer sees it and its [RenderedPanel.scale]. */
    public fun read(): RenderedPanel {
        val c = child ?: Entity.create(session, "rendered-panel-probe", Pose.Identity, panel).also { child = it }
        val size = panel.size
        return RenderedPanel.of(c.getPose(Space.ACTIVITY).toPose3(), c.getScale(Space.ACTIVITY), size.width, size.height)
    }
}
