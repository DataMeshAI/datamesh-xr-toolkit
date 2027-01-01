// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import android.annotation.SuppressLint
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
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
import com.datamesh.xr.toolkit.solvers.RenderedPanelProbe
import com.datamesh.xr.toolkit.spec.XrUiAnchor
import com.datamesh.xr.toolkit.spec.XrUiLayout
import com.datamesh.xr.toolkit.spec.XrUiSizeDp
import kotlin.math.roundToInt

/**
 * Shows [host]'s current view in Full Space: one SceneCore panel per card, at the pose [XrUiPlacement] computes for
 * its slot from [head] and the host's layout limits (docs/render.md, "Slot poses"). Returns that placement (null while
 * there is no head pose, no view or no limits), for a pre-display probe or for the app's own `hand` cards, which it
 * does not draw: put them on the hand menu's panel.
 *
 * - **The head pose** is taken once: pass the pose an [XrUiHeadLatch] holds (`latch.offer(frame.head, fullSpace)`),
 *   never one derived from the main panel. Nothing is shown while it is null. The cards are placed again when the view,
 *   the head pose or [config] changes, not when the head moves, and not when [entityPose] would answer differently
 *   (an anchored entity that moves needs a new head pose or view). The row's centre of view
 *   ([XrUiPlacementConfig.reference]) is the line of sight to the anchored entity's fix at that moment: an entity
 *   found only later needs a new head pose or view too ([XrUiHeadLatch.reset]).
 * - **Panels** have square corners (`cornerRadius` 0: SceneCore's default rounding cuts small panels' content), are
 *   sized to the card's layout estimate and drawn at the slot's distance. Their drawn scale is read with a
 *   [RenderedPanelProbe] and the size set divided by it, so a system scale cannot make them larger than placed. A
 *   panel is resized only when the size it should have changes, never from SceneCore's rounded read-back.
 * - **Input** on the panels is the system's (its pointer and pinch), as for any Compose panel.
 *
 * Panels are made as cards appear and reused by card index across views; a panel whose card is gone is hidden, then
 * released when this leaves the composition. Call it on the main thread, inside the activity's composition.
 */
@Composable
public fun XrUiSpatialPanels(
    host: XrUiHost,
    session: Session,
    head: Pose3?,
    entityPose: (XrUiAnchor) -> EntityFix? = { null },
    config: XrUiPlacementConfig = XrUiPlacementConfig.DEFAULT,
): XrUiPlacement? {
    val view = host.current
    val latestEntity by rememberUpdatedState(entityPose)
    // The view placed last and where: a card in both views that has not moved past maxJumpDeg keeps that pose.
    val last = remember { arrayOfNulls<Placed>(1) }
    val placed = remember(view, head, config, host.limits) {
        val p = if (view == null || head == null) null else host.placement(head, { latestEntity(it) }, config)
        val before = last[0]
        val tr = host.transition
        when {
            p == null || view == null -> null
            tr === XrUiViewTransition.None || before == null || before.view === view -> Placed(view, p, BooleanArray(p.cards.size))
            else -> settle(before.placement, XrUiViewTransition.ids(before.view.cards).second, p,
                XrUiViewTransition.ids(view.cards).second, tr.config.maxJumpDeg).let { (q, kept) -> Placed(view, q, kept) }
        }
    }
    SideEffect { if (placed != null) last[0] = placed }
    val placement = placed?.placement
    val count = view?.cards?.size ?: 0
    // A panel per card index, kept while this is composed; those past the current view's cards are hidden.
    var made by remember { mutableStateOf(0) }
    if (count > made) made = count
    val margins = remember(placement, host.cardHitMarginDeg) { placement?.let { cardMarginsDp(it, host.cardHitMarginDeg) } }
    for (i in 0 until made) key(i) {
        val pose = placement?.cards?.getOrNull(i)?.takeIf { it.pose != null }
        CardPanel(host, view, session, i, pose, placed?.kept?.getOrNull(i) == true, margins?.getOrNull(i) ?: 0f)
    }
    return placement
}

/** [placement] of [view], and which of its cards kept their place from the view before. */
private class Placed(val view: RenderView, val placement: XrUiPlacement, val kept: BooleanArray)

@Composable
private fun CardPanel(host: XrUiHost, view: RenderView?, session: Session, index: Int, card: XrUiCardPose?, keeps: Boolean, marginDp: Float) {
    val composeView = rememberCardView(host, view, index, card?.sizeDp, keeps, session, marginDp)
    val panel = remember(session) {
        runCatching {
            PanelEntity.create(session, XrPointerLog.wrap(composeView, "xr-ui-card-$index"), FloatSize2d(0.1f, 0.1f), "xr-ui-card-$index", parent = session.scene.activitySpace)
                .also { it.cornerRadius = 0f; it.setEnabled(false) }
        }.onFailure { Log.w(TAG, "card panel $index not created", it) }.getOrNull()
    }
    val probe = remember(panel) { panel?.let { RenderedPanelProbe(session, it) } }
    // The drawn size last set (metres) and the panel's drawn scale it was set for; the pose last set.
    val applied = remember(panel) { floatArrayOf(-1f, -1f, -1f) }
    val appliedPose = remember(panel) { arrayOfNulls<Pose3>(1) }
    DisposableEffect(panel) { onDispose { panel?.let(::release); composeView.disposeComposition() } }
    SideEffect {
        val e = panel ?: return@SideEffect
        runCatching {
            val pose = card?.pose
            if (card == null || pose == null) { e.setEnabled(false); return@runCatching }
            val scale = probe?.read()?.scale?.takeIf { it > 0f } ?: 1f
            // The card plus its hit margin on every side (drawn empty).
            val m = 2 * marginDp * card.metresPerDp
            val w = card.widthM + m
            val h = card.heightM + m
            if (applied[0] != w || applied[1] != h || applied[2] != scale) {
                e.size = FloatSize2d(w / scale, h / scale)
                applied[0] = w; applied[1] = h; applied[2] = scale
            }
            if (appliedPose[0] != pose) { e.setPose(pose.toRuntime()); appliedPose[0] = pose }
            e.setEnabled(true)
        }.onFailure { Log.w(TAG, "card panel $index not updated", it) }
    }
}

/**
 * The view a card panel shows: card [index] of [view], drawn by [host], fitted to [sizeDp]. Made once per [key] and
 * kept; the host, the view, the size and [keeps] it draws are always the latest passed, so a new host (new limits)
 * draws its own view with its own kit bindings.
 */
@Composable
internal fun rememberCardView(host: XrUiHost, view: RenderView?, index: Int, sizeDp: XrUiSizeDp?, keeps: Boolean, key: Any?, marginDp: Float = 0f): ComposeView {
    val composition = rememberCompositionContext()
    val parent = LocalView.current
    val drawer by rememberUpdatedState(host)
    val content by rememberUpdatedState(view)
    val size by rememberUpdatedState(sizeDp)
    val kept by rememberUpdatedState(keeps)
    val margin by rememberUpdatedState(marginDp)
    // The buttons of this card, for presses that go down in its panel's hit margin: this card's only.
    val targets = remember(key) { MarginTargets() }
    return remember(key) {
        ComposeView(parent.context).apply {
            setViewTreeLifecycleOwner(parent.findViewTreeLifecycleOwner())
            setViewTreeSavedStateRegistryOwner(parent.findViewTreeSavedStateRegistryOwner())
            setParentCompositionContext(composition)
            setContent {
                val s = size
                val v = content
                if (s != null && v != null) {
                    FitPanel(s.width.toFloat(), s.height.toFloat(), margin, targets) { XrUiCardContent(drawer, v, index, keeps = kept) }
                }
            }
        }
    }
}

/**
 * [content] laid out [widthDp] wide (the card's estimate) and scaled to fill the panel's surface, so a dp covers the
 * angle the placement assumed. Content taller than [heightDp] (the renderer draws no node larger than its estimate, so
 * only by a mistake) is shrunk to fit and centred, never cut off.
 */
@Composable
private fun FitPanel(widthDp: Float, heightDp: Float, marginDp: Float, targets: MarginTargets, content: @Composable () -> Unit) {
    val modifier = Modifier.fillMaxSize().testTag(CARD_PANEL_TAG).then(if (marginDp > 0f) Modifier.marginPresses(targets) else Modifier)
    Layout(content = { CompositionLocalProvider(LocalMarginTargets provides (if (marginDp > 0f) targets else null)) { Box { content() } } },
        modifier = modifier) { measurables, constraints ->
        val w = (widthDp * density).roundToInt().coerceAtLeast(1)
        val h = (heightDp * density).roundToInt().coerceAtLeast(1)
        val p = measurables.first().measure(Constraints(minWidth = w, maxWidth = w))
        // The panel is the card plus the margin on every side: scale so the card covers the angle placed.
        val sx = constraints.maxWidth.toFloat() / (w + 2 * marginDp * density)
        val sy = constraints.maxHeight.toFloat() / (h + 2 * marginDp * density)
        val k = if (p.height > h) h.toFloat() / p.height else 1f
        layout(constraints.maxWidth, constraints.maxHeight) {
            val mx = marginDp * density * sx
            val my = marginDp * density * sy
            // Top-aligned at the estimate's size; a taller result is shrunk and centred across.
            val x = (mx + (constraints.maxWidth - 2 * mx - w * sx * k) / 2).roundToInt()
            p.placeWithLayer(x, my.roundToInt()) {
                scaleX = sx * k; scaleY = sy * k
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
}

/** The test tag of a card panel's root, the card and its hit margin. */
internal const val CARD_PANEL_TAG: String = "xr-ui-card-panel"

/**
 * Each card's hit margin for [placement], dp (a dp is an angle): [marginDeg], kept under half the gap to any other
 * card beside or above it, so two cards' panels never overlap.
 */
internal fun cardMarginsDp(placement: XrUiPlacement, marginDeg: Float): FloatArray {
    val cards = placement.cards
    val out = FloatArray(cards.size)
    for (i in cards.indices) {
        var m = marginDeg.toDouble()
        val a = cards[i]
        for (j in cards.indices) {
            if (i == j) continue
            val b = cards[j]
            if (a.pose == null || b.pose == null) continue
            val overlapV = minOf(a.topDeg, b.topDeg) > maxOf(a.bottomDeg, b.bottomDeg)
            val overlapH = minOf(a.rightDeg, b.rightDeg) > maxOf(a.leftDeg, b.leftDeg)
            val gap = when {
                overlapV && !overlapH -> maxOf(b.leftDeg - a.rightDeg, a.leftDeg - b.rightDeg)
                overlapH && !overlapV -> maxOf(b.bottomDeg - a.topDeg, a.bottomDeg - b.topDeg)
                else -> continue
            }
            m = minOf(m, maxOf(0.0, gap / 2 - 0.05))
        }
        out[i] = (m / XrUiLayout.DEG_PER_DP).toFloat()
    }
    return out
}

/**
 * Hides [panel] and releases it. `Entity.dispose` is restricted API in SceneCore 1.0.1, but it is the only way to
 * release a panel; detaching alone leaves the entity and its view behind.
 */
@SuppressLint("RestrictedApi")
private fun release(panel: PanelEntity) {
    runCatching { panel.setEnabled(false) }
    runCatching { panel.dispose() }.onFailure { Log.w(TAG, "card panel not released", it) }
}

private fun Pose3.toRuntime(): Pose =
    Pose(Vector3(position.x, position.y, position.z), Quaternion(rotation.x, rotation.y, rotation.z, rotation.w))

private const val TAG = "XrToolkitRender"
