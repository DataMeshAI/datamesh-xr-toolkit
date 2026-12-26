// Copyright 2026 DataMesh Inc.
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.xr.runtime.math.FloatSize2d
import androidx.xr.runtime.math.Pose
import androidx.xr.runtime.math.Quaternion
import androidx.xr.runtime.math.Vector3
import androidx.xr.scenecore.PanelEntity
import androidx.xr.scenecore.scene
import com.datamesh.xr.toolkit.input.ArCoreHandSource
import com.datamesh.xr.toolkit.math.Pose3

/**
 * A SceneCore panel at an ActivitySpace [pose] (its centre, +Z out of the face toward the viewer: the same pose the
 * toolkit's hit tests use), [widthDp] x [heightDp] laid out and drawn at [metresPerDp]. Hidden while [pose] is null.
 * The content is laid out at exactly [widthDp] x [heightDp] and scaled to the panel's surface, so the dp rectangles a
 * hit test uses are where the buttons are drawn.
 *
 * [toolkitInput]: the panel is a toolkit target (hand ray and pinch through `FarPointer`, or poke). The system's own
 * pointer input on it is swallowed, so a system pinch never also clicks a button the toolkit handles: one activation
 * per button (docs/far-interaction.md). Leave it false for panels that use the system's input, such as the near menu.
 */
@Composable
internal fun WorldPanel(
    device: DeviceXr,
    pose: Pose3?,
    widthDp: Float,
    heightDp: Float,
    metresPerDp: Float,
    name: String,
    toolkitInput: Boolean,
    content: @Composable () -> Unit,
) {
    val session = device.session ?: return
    val parent = rememberCompositionContext()
    val latest by rememberUpdatedState(content)
    val size by rememberUpdatedState(widthDp to heightDp)
    val activity = device.activity
    val view = remember(session) {
        ComposeView(activity).apply {
            setViewTreeLifecycleOwner(activity)
            setViewTreeSavedStateRegistryOwner(activity)
            setViewTreeViewModelStoreOwner(activity)
            setParentCompositionContext(parent)
            setContent { FitDp(size.first, size.second, toolkitInput) { latest() } }
        }
    }
    val entity = remember(session) {
        runCatching {
            PanelEntity.create(session, view, FloatSize2d(widthDp * metresPerDp, heightDp * metresPerDp), name,
                parent = session.scene.activitySpace)
        }.onFailure { Log.w(ArCoreHandSource.TAG, "panel $name not created", it) }.getOrNull()
    }
    // Detached when the page goes; SceneCore reclaims the entity.
    DisposableEffect(entity) { onDispose { runCatching { entity?.parent = null }; view.disposeComposition() } }
    SideEffect {
        val e = entity ?: return@SideEffect
        runCatching {
            val w = widthDp * metresPerDp; val h = heightDp * metresPerDp
            if (e.size.width != w || e.size.height != h) e.size = FloatSize2d(w, h)
            if (pose != null) e.setPose(pose.toRuntime())
            e.setEnabled(pose != null)
        }.onFailure { Log.w(ArCoreHandSource.TAG, "panel $name not updated", it) }
    }
}

/** [content] laid out at [widthDp] x [heightDp] and scaled to fill the space it gets. */
@Composable
private fun FitDp(widthDp: Float, heightDp: Float, swallowInput: Boolean, content: @Composable () -> Unit) {
    val density = LocalDensity.current.density
    val block = if (swallowInput) Modifier.pointerInput(Unit) {
        // Consumed in the first pass, so no clickable below ever sees the system's pointer.
        awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
    } else Modifier
    BoxWithConstraints(Modifier.fillMaxSize().then(block)) {
        val sx = constraints.maxWidth / (widthDp * density)
        val sy = constraints.maxHeight / (heightDp * density)
        Box(Modifier.requiredSize(widthDp.dp, heightDp.dp).graphicsLayer { scaleX = sx; scaleY = sy }) { content() }
    }
}

/** The toolkit pose as a Jetpack XR pose. */
internal fun Pose3.toRuntime(): Pose =
    Pose(Vector3(position.x, position.y, position.z), Quaternion(rotation.x, rotation.y, rotation.z, rotation.w))
