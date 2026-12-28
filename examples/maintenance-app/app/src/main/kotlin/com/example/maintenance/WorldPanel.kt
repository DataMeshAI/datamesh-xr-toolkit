// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.annotation.SuppressLint
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.Constraints
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.xr.runtime.math.FloatSize2d
import androidx.xr.runtime.math.Pose
import androidx.xr.runtime.math.Quaternion
import androidx.xr.runtime.math.Vector3
import androidx.xr.scenecore.Entity
import androidx.xr.scenecore.PanelEntity
import androidx.xr.scenecore.scene
import com.datamesh.xr.toolkit.math.Pose3
import kotlin.math.roundToInt

/**
 * A SceneCore panel of its own, at an ActivitySpace [pose] (its centre, +Z out of its face toward the viewer: the pose
 * the toolkit's hit tests use), [widthDp] x [heightDp] laid out and drawn at [metresPerDp]. Hidden while [pose] is
 * null; nothing without a session. Adapted from the toolkit sample's `WorldPanel`.
 *
 * The content is laid out at exactly [widthDp] x [heightDp] and scaled to the panel's surface, so the dp rectangles
 * the toolkit hit-tests are where the buttons are drawn. Corners are square (SceneCore rounds every panel by 4 cm,
 * which would cut off a small panel's content). The system's pointer input is swallowed: the toolkit runs these
 * panels' buttons (poke), so a system pinch must never also click them (one activation per button).
 */
@Composable
fun WorldPanel(
    xr: AppXr,
    pose: Pose3?,
    widthDp: Float,
    heightDp: Float,
    metresPerDp: Float,
    name: String,
    content: @Composable () -> Unit,
) {
    val session = xr.session ?: return
    val activity = xr.activity ?: return
    val composition = rememberCompositionContext()
    val latest by rememberUpdatedState(content)
    val size by rememberUpdatedState(widthDp to heightDp)
    val view = remember(session) {
        ComposeView(activity).apply {
            setViewTreeLifecycleOwner(activity)
            setViewTreeSavedStateRegistryOwner(activity)
            setViewTreeViewModelStoreOwner(activity)
            setParentCompositionContext(composition)
            setContent { FitDp(size.first, size.second) { latest() } }
        }
    }
    val entity = remember(session) {
        runCatching {
            PanelEntity.create(session, view, FloatSize2d(widthDp * metresPerDp, heightDp * metresPerDp), name,
                parent = session.scene.activitySpace).also { it.cornerRadius = 0f }
        }.onFailure { Log.w(XrLogTag, "panel $name not created", it) }.getOrNull()
    }
    // The size last set, metres: SceneCore reads it back rounded to whole pixels, so compare with this instead.
    val applied = remember(entity) { floatArrayOf(widthDp * metresPerDp, heightDp * metresPerDp) }
    DisposableEffect(entity) { onDispose { entity?.let(::disposeEntity); view.disposeComposition() } }
    SideEffect {
        val e = entity ?: return@SideEffect
        runCatching {
            val w = widthDp * metresPerDp
            val h = heightDp * metresPerDp
            if (applied[0] != w || applied[1] != h) { e.size = FloatSize2d(w, h); applied[0] = w; applied[1] = h }
            if (pose != null) e.setPose(pose.toRuntime())
            e.setEnabled(pose != null)
        }.onFailure { Log.w(XrLogTag, "panel $name not updated", it) }
    }
}

/** Hides [e] (a panel or a model) and disposes it. `Entity.dispose` is restricted API in SceneCore 1.0.1, but it is the only way to release one. */
@SuppressLint("RestrictedApi")
internal fun disposeEntity(e: Entity) {
    runCatching { e.setEnabled(false) }
    runCatching { e.dispose() }.onFailure { Log.w(XrLogTag, "entity not disposed", it) }
}

/** [content] laid out at [widthDp] x [heightDp] and scaled to fill the surface it gets; system pointer input swallowed. */
@Composable
private fun FitDp(widthDp: Float, heightDp: Float, content: @Composable () -> Unit) {
    val swallow = Modifier.pointerInput(Unit) {
        // Consumed in the first pass, so no clickable inside ever sees the system's pointer.
        awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
    }
    Layout(content = { Box { content() } }, modifier = Modifier.fillMaxSize().then(swallow)) { measurables, constraints ->
        val w = (widthDp * density).roundToInt().coerceAtLeast(1)
        val h = (heightDp * density).roundToInt().coerceAtLeast(1)
        val p = measurables.first().measure(Constraints.fixed(w, h))
        layout(constraints.maxWidth, constraints.maxHeight) {
            p.placeWithLayer((constraints.maxWidth - w) / 2, (constraints.maxHeight - h) / 2) {
                scaleX = constraints.maxWidth.toFloat() / w
                scaleY = constraints.maxHeight.toFloat() / h
            }
        }
    }
}

/** The toolkit pose as a Jetpack XR pose. */
internal fun Pose3.toRuntime(): Pose =
    Pose(Vector3(position.x, position.y, position.z), Quaternion(rotation.x, rotation.y, rotation.z, rotation.w))
