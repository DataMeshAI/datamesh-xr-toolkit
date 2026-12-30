// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.util.Log
import androidx.xr.runtime.Session
import androidx.xr.runtime.math.FloatSize2d
import androidx.xr.scenecore.SpatialCapability
import androidx.xr.scenecore.scene
import kotlinx.coroutines.delay

/** A landscape window's least width for its height: a window that turns square or portrait is a configuration change. */
private const val MinAspect = 1.15f

/** Whether the main panel was sized in this process. */
private var mainPanelSized = false

/**
 * Sizes the main panel to [widthPx] x [heightPx] of content, once per process, so the system draws no empty panel
 * around the card and its move bar sits right under it. Used with the device's hands only.
 */
fun sizeMainPanelToContent(session: Session, widthPx: Int, heightPx: Int) {
    if (mainPanelSized || widthPx <= 0 || heightPx <= 0) return
    runCatching {
        val panel = session.scene.mainPanelEntity
        val pixelsPerMetre = panel.sizeInPixels.width / panel.size.width
        val h = heightPx / pixelsPerMetre
        val w = (widthPx / pixelsPerMetre).coerceAtLeast(h * MinAspect)
        Log.i(XrDevice.LogTag, "main panel ${panel.size.width} x ${panel.size.height} m -> $w x $h m")
        panel.size = FloatSize2d(w, h)
        mainPanelSized = true
    }.onFailure { Log.w(XrDevice.LogTag, "main panel not resized", it) }
}

/**
 * Waits until the app is in Full Space and the change has settled. Entering Full Space moves ActivitySpace, so head
 * poses read before it do not match where content is drawn after it.
 */
suspend fun awaitFullSpace(session: Session) {
    while (runCatching { SpatialCapability.SPATIAL_3D_CONTENT !in session.scene.spatialCapabilities }.getOrDefault(false)) delay(100)
    delay(FullSpaceSettleMs)
}

private const val FullSpaceSettleMs = 500L
