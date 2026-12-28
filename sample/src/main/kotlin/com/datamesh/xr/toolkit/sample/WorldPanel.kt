// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.annotation.SuppressLint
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
import androidx.xr.runtime.Session
import androidx.xr.scenecore.Component
import androidx.xr.scenecore.Entity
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
 *
 * [parent]: when set (a SceneCore `AnchorSpace` from `ArCoreWorldAnchors.anchorSpace`), the panel is a child of it and
 * [pose] is relative to it; SceneCore then keeps the panel on the anchor. Null: a child of ActivitySpace.
 *
 * [placeOnce]: [pose] is applied only the first time it is not null, and the parent is left alone after that, for
 * panels the system moves ([components], for example an anchorable `MovableComponent`).
 *
 * Returns the panel's entity (for example as a sound source), or null without a session or if it could not be made.
 * It is named as the panel it places, not as a value it computes, hence the suppressed naming check.
 */
@Suppress("ComposableNaming")
@Composable
internal fun WorldPanel(
    device: DeviceXr,
    pose: Pose3?,
    widthDp: Float,
    heightDp: Float,
    metresPerDp: Float,
    name: String,
    toolkitInput: Boolean,
    parent: Entity? = null,
    placeOnce: Boolean = false,
    components: (Session) -> List<Component> = { emptyList() },
    content: @Composable () -> Unit,
): Entity? {
    val session = device.session ?: return null
    val composition = rememberCompositionContext()
    val latest by rememberUpdatedState(content)
    val size by rememberUpdatedState(widthDp to heightDp)
    val activity = device.activity
    val view = remember(session) {
        ComposeView(activity).apply {
            setViewTreeLifecycleOwner(activity)
            setViewTreeSavedStateRegistryOwner(activity)
            setViewTreeViewModelStoreOwner(activity)
            setParentCompositionContext(composition)
            setContent { FitDp(size.first, size.second, toolkitInput) { latest() } }
        }
    }
    val entity = remember(session) {
        runCatching {
            PanelEntity.create(session, view, FloatSize2d(widthDp * metresPerDp, heightDp * metresPerDp), name,
                parent = session.scene.activitySpace).also { e -> components(session).forEach { e.addComponent(it) } }
        }.onFailure { Log.w(ArCoreHandSource.TAG, "panel $name not created", it) }.getOrNull()
    }
    val placed = remember(entity) { booleanArrayOf(false) }
    // Gone with the page (another tab, or Simulated mode): hidden, then disposed, so no panel of one page is left
    // floating over another and none piles up over tab visits.
    DisposableEffect(entity) { onDispose { entity?.let(::disposePanel); view.disposeComposition() } }
    SideEffect {
        val e = entity ?: return@SideEffect
        runCatching {
            val w = widthDp * metresPerDp; val h = heightDp * metresPerDp
            if (e.size.width != w || e.size.height != h) e.size = FloatSize2d(w, h)
            if (!placeOnce || !placed[0]) {
                val target = parent ?: session.scene.activitySpace
                if (e.parent != target) e.parent = target
            }
            if (pose != null && (!placeOnce || !placed[0])) { e.setPose(pose.toRuntime()); placed[0] = true }
            e.setEnabled(pose != null || (placeOnce && placed[0]))
        }.onFailure { Log.w(ArCoreHandSource.TAG, "panel $name not updated", it) }
    }
    return entity
}

/**
 * Hides [e] and disposes it. `Entity.dispose` is restricted API in SceneCore 1.0.1 (as `Config.copy` is in the runtime,
 * see DeviceXr), but it is the only way to release a panel; detaching alone leaves the entity and its view behind.
 */
@SuppressLint("RestrictedApi")
private fun disposePanel(e: Entity) {
    runCatching { e.setEnabled(false) }
    runCatching { e.dispose() }.onFailure { Log.w(ArCoreHandSource.TAG, "panel not disposed", it) }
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
