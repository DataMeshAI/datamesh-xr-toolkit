// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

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
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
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
import kotlin.math.roundToInt

/**
 * A SceneCore panel at an ActivitySpace [pose] (its centre, +Z out of the face toward the viewer: the same pose the
 * toolkit's hit tests use), [widthDp] x [heightDp] laid out and drawn at [metresPerDp]. Hidden while [pose] is null.
 * The content is laid out at exactly [widthDp] x [heightDp] and scaled to the panel's surface, so the dp rectangles a
 * hit test uses are where the buttons are drawn. Content taller than [heightDp] (text at a large font scale) is shrunk
 * to fit and centred, never cut off ([FitDp]).
 *
 * The panel's corners are square (`PanelEntity.cornerRadius` 0): SceneCore's default rounding (4 cm) would cut the
 * corners off small panels' content.
 *
 * [scale]: the panel is drawn this many times its size about its centre (`Entity.setScale`), for an object the wearer
 * scales. The surface keeps its size, so nothing is laid out again and the centre stays put. The panel is resized only
 * when [widthDp], [heightDp] or [metresPerDp] change: SceneCore reads its size back rounded to whole pixels, so
 * comparing with that read-back would resize the surface on every frame.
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
    scale: Float = 1f,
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
                parent = session.scene.activitySpace).also { e ->
                // Square corners: the content draws its own rounded glass. SceneCore otherwise rounds every panel's
                // corners by 4 cm (at most half its shorter side), which on a small panel cuts off the corners of
                // its content: the corner handles of a card, the corner buttons of a menu.
                e.cornerRadius = 0f
                components(session).forEach { e.addComponent(it) }
            }
        }.onFailure { Log.w(ArCoreHandSource.TAG, "panel $name not created", it) }.getOrNull()
    }
    val placed = remember(entity) { booleanArrayOf(false) }
    // The size and scale last set on the entity: width, height (metres) and scale.
    val applied = remember(entity) { floatArrayOf(widthDp * metresPerDp, heightDp * metresPerDp, 1f) }
    // Gone with the page (another tab, or Simulated mode): hidden, then disposed, so no panel of one page is left
    // floating over another and none piles up over tab visits.
    DisposableEffect(entity) { onDispose { entity?.let(::disposeEntity); view.disposeComposition() } }
    SideEffect {
        val e = entity ?: return@SideEffect
        runCatching {
            val w = widthDp * metresPerDp; val h = heightDp * metresPerDp
            if (applied[0] != w || applied[1] != h) { e.size = FloatSize2d(w, h); applied[0] = w; applied[1] = h }
            if (applied[2] != scale) { e.setScale(scale); applied[2] = scale }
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
 * Hides [e] (a panel or a model) and disposes it. `Entity.dispose` is restricted API in SceneCore 1.0.1 (as `Config.copy` is in the runtime,
 * see DeviceXr), but it is the only way to release a panel; detaching alone leaves the entity and its view behind.
 */
@SuppressLint("RestrictedApi")
internal fun disposeEntity(e: Entity) {
    runCatching { e.setEnabled(false) }
    runCatching { e.dispose() }.onFailure { Log.w(ArCoreHandSource.TAG, "panel not disposed", it) }
}

/**
 * [content] laid out [widthDp] wide and at least [heightDp] tall, and scaled to fill the space it gets. Content that
 * needs more height than [heightDp] is shrunk to fit, width and height alike, and centred: see [fitScale].
 */
@Composable
internal fun FitDp(widthDp: Float, heightDp: Float, swallowInput: Boolean, content: @Composable () -> Unit) {
    val block = if (swallowInput) Modifier.pointerInput(Unit) {
        // Consumed in the first pass, so no clickable below ever sees the system's pointer.
        awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
    } else Modifier
    Layout(content = { Box { content() } }, modifier = Modifier.fillMaxSize().then(block)) { measurables, constraints ->
        val w = (widthDp * density).roundToInt().coerceAtLeast(1)
        val h = (heightDp * density).roundToInt().coerceAtLeast(1)
        // Laid out at the panel's width and at least its height; a taller result is what would have been cut off.
        val p = measurables.first().measure(Constraints(minWidth = w, maxWidth = w, minHeight = h))
        val k = fitScale(constraints.maxWidth, constraints.maxHeight, w, h, p.height)
        layout(constraints.maxWidth, constraints.maxHeight) {
            // Centred in the surface, then scaled about its centre.
            p.placeWithLayer((constraints.maxWidth - p.width) / 2, (constraints.maxHeight - p.height) / 2) {
                scaleX = k.first; scaleY = k.second
            }
        }
    }
}

/**
 * The scale (x, y) that draws content laid out [layoutW] x [contentH] px (in a panel laid out [layoutW] x [layoutH]
 * px) on a [surfaceW] x [surfaceH] px surface: the panel's own fit, times a uniform shrink when the content is taller
 * than the panel. The content then fits the surface and keeps its proportions.
 */
internal fun fitScale(surfaceW: Int, surfaceH: Int, layoutW: Int, layoutH: Int, contentH: Int): Pair<Float, Float> {
    val sx = surfaceW.toFloat() / layoutW
    val sy = surfaceH.toFloat() / layoutH
    val shrink = if (contentH > layoutH) layoutH.toFloat() / contentH else 1f
    return sx * shrink to sy * shrink
}

/** The toolkit pose as a Jetpack XR pose. */
internal fun Pose3.toRuntime(): Pose =
    Pose(Vector3(position.x, position.y, position.z), Quaternion(rotation.x, rotation.y, rotation.z, rotation.w))
