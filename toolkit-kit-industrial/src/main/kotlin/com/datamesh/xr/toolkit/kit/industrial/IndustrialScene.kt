// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.industrial

import android.annotation.SuppressLint
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.xr.runtime.Session
import androidx.xr.runtime.math.FloatSize2d
import androidx.xr.runtime.math.Pose
import androidx.xr.runtime.math.Quaternion
import androidx.xr.runtime.math.Vector3
import androidx.xr.scenecore.PanelEntity
import androidx.xr.scenecore.scene
import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.render.XrUiHost
import com.datamesh.xr.toolkit.spec.XrUiAnchor
import com.datamesh.xr.toolkit.ui.XrHighlightStripLayout

/**
 * Draws the industrial kit's 3D content of [host]'s current view in Full Space (docs/kit-industrial.md, "In the scene"):
 *
 * - **Cutaways**: [cutaways] swaps each entity a cutaway names for the app's cutaway model while the view is shown,
 *   and back when it goes or this leaves the composition ([IndustrialCutawayController]).
 * - **Highlights**: for each `industrial.highlight` and each cutaway with a `focus`, at the near side of the part's box
 *   as seen from [eye], from the fix [entityPose] gives its anchor ([industrialHighlights]), sized so its line and
 *   captions are never cut off (a small part's captions go outside its frame). Each is drawn on up to four SceneCore
 *   panels, the bands along its edges ([IndustrialHighlightDraw.strips]), so the frame's middle takes no pointer. A lost part is not drawn;
 *   an approximate one is dashed and captioned. Overlays only show roughly where a part is.
 *
 * [eye] is the head position taken once (`XrUiHeadLatch`), as for the cards; the highlights are placed again when the
 * view or [eye] changes. Call it on the main thread, inside the activity's composition, next to `XrUiSpatialPanels`.
 */
@Composable
public fun IndustrialScene(
    host: XrUiHost,
    cutaways: IndustrialCutaways,
    session: Session?,
    eye: Vec3?,
    entityPose: (XrUiAnchor) -> EntityFix?,
) {
    val content = host.sceneContent
    val controller = remember(cutaways) { IndustrialCutawayController(cutaways) }
    SideEffect { controller.update(content) }
    DisposableEffect(controller) { onDispose { controller.clear() } }
    if (session == null) return
    val latestEntity by rememberUpdatedState(entityPose)
    val draws = remember(content, eye) { if (eye == null) emptyList() else industrialHighlights(host, eye) { latestEntity(it) } }
    var made by remember { mutableStateOf(0) }
    if (draws.size > made) made = draws.size
    for (i in 0 until made) for (j in 0 until MaxStrips) key(i, j) { HighlightPanel(session, i, j, draws.getOrNull(i)) }
}

@Composable
private fun HighlightPanel(session: Session, index: Int, stripIndex: Int, item: Pair<com.datamesh.xr.toolkit.render.XrUiKitBinding, IndustrialHighlightDraw>?) {
    val composition = rememberCompositionContext()
    val parent = LocalView.current
    val current by rememberUpdatedState(item)
    val composeView = remember(session) {
        ComposeView(parent.context).apply {
            setViewTreeLifecycleOwner(parent.findViewTreeLifecycleOwner())
            setViewTreeSavedStateRegistryOwner(parent.findViewTreeSavedStateRegistryOwner())
            setParentCompositionContext(composition)
            setContent {
                val c = current
                val b = c?.first as? SceneBinding
                val strip = c?.second?.strips?.getOrNull(stripIndex)
                if (c != null && b != null && strip != null) XrHighlightStripLayout(c.second.panel, strip) { b.Overlay(c.second) }
            }
        }
    }
    val panel = remember(session) {
        runCatching {
            PanelEntity.create(session, composeView, FloatSize2d(0.1f, 0.1f), "industrial-highlight-$index-$stripIndex", parent = session.scene.activitySpace)
                .also { it.cornerRadius = 0f; it.setEnabled(false) }
        }.onFailure { Log.w(TAG, "highlight panel $index not created", it) }.getOrNull()
    }
    DisposableEffect(panel) { onDispose { panel?.let(::release); composeView.disposeComposition() } }
    SideEffect {
        val e = panel ?: return@SideEffect
        runCatching {
            val strip = item?.second?.strips?.getOrNull(stripIndex)
            // Nothing to draw (no highlight in the view, a lost fix, fewer strips): disabled, since an enabled panel
            // takes the system's pointer even where it draws nothing (docs/android-xr-gotchas.md).
            if (strip == null) { e.setEnabled(false); return@runCatching }
            // A band of the highlight's panel: room for the line's halo and the captions, the frame's middle left out.
            e.size = FloatSize2d(strip.widthM, strip.heightM)
            e.setPose(strip.pose.toRuntime())
            e.setEnabled(true)
        }.onFailure { Log.w(TAG, "highlight panel $index not updated", it) }
    }
}

/** Hides [panel] and releases it (`Entity.dispose` is restricted in SceneCore 1.0.1, but the only way to release one). */
@SuppressLint("RestrictedApi")
private fun release(panel: PanelEntity) {
    runCatching { panel.setEnabled(false) }
    runCatching { panel.dispose() }.onFailure { Log.w(TAG, "highlight panel not released", it) }
}

private fun Pose3.toRuntime(): Pose =
    Pose(Vector3(position.x, position.y, position.z), Quaternion(rotation.x, rotation.y, rotation.z, rotation.w))

private const val TAG = "XrToolkitIndustrial"

/** The most panels a highlight is drawn on ([com.datamesh.xr.toolkit.ui.xrHighlightStrips]: four bands). */
private const val MaxStrips = 4
