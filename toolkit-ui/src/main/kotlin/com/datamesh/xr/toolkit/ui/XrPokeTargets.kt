// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import com.datamesh.xr.toolkit.math.RectDp

/**
 * The laid-out rectangles of a panel's controls, in dp of the panel's layout (Compose's root, y down), so an app can
 * poke an arbitrary panel: register each control with [xrPokeTarget], then turn [rects] into poke buttons with
 * `PanelMapping.buttons(...)` and feed them to `PokeStateMachine`. The panel's Compose root must be the panel's face.
 */
@Stable
public class XrPokeTargets {
    private val bounds = mutableStateMapOf<Any, RectDp>()

    /** The rectangle registered under [key], or null before it is laid out or after it leaves the composition. */
    public operator fun get(key: Any): RectDp? = bounds[key]

    /**
     * The rectangles of [keys], in that order, or null until every one is laid out. The list is equal from frame to
     * frame while nothing moves, so the poke state machine keeps its press.
     */
    public fun rects(keys: List<Any>): List<RectDp>? = keys.map { bounds[it] ?: return null }

    internal fun put(key: Any, rect: RectDp) { if (bounds[key] != rect) bounds[key] = rect }

    internal fun remove(key: Any) { bounds.remove(key) }
}

/** Registers this element's laid-out bounds in [targets] under [key] while it is in the composition. */
public fun Modifier.xrPokeTarget(targets: XrPokeTargets, key: Any): Modifier = composed {
    val density = LocalDensity.current
    DisposableEffect(targets, key) { onDispose { targets.remove(key) } }
    onGloballyPositioned { c ->
        val r = c.boundsInRoot()
        with(density) { targets.put(key, RectDp(r.left.toDp().value, r.top.toDp().value, r.right.toDp().value, r.bottom.toDp().value)) }
    }
}
