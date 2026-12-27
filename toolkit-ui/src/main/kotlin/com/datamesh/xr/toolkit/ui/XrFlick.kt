// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Drag-and-flick scrolling of a [LazyListState] (for example an [XrList]'s) by input that is not a touch screen: a
 * poke dragging along the list, or a far pinch dragging it. Make it with [rememberXrFlick]; each frame, tell it whether
 * the hand is pressing and where along the list ([feed]), or call [press] / [drag] / [release] directly. Positions are
 * in px along the list, growing downward (a panel's y). Touch and the system pointer keep scrolling the list as before.
 *
 * @property list the list it scrolls.
 * @property scroller the drag, glide and overscroll state.
 */
public class XrFlickState internal constructor(public val list: LazyListState, public val scroller: FlickScroller) {
    private var pressed = false

    /** Whether frames are needed: a drag, a glide or a spring back is under way. */
    internal var running: Boolean by mutableStateOf(false)
        private set

    /** How far the list is pulled past an end, px (negative past the top); see [xrFlickOverscroll]. */
    public var overscroll: Float by mutableFloatStateOf(0f)
        internal set

    /** A drag starts at [positionPx] at [timeMs]. */
    public fun press(positionPx: Float, timeMs: Long) { pressed = true; scroller.press(positionPx, timeMs); running = true }

    /** The drag moved to [positionPx] at [timeMs]. */
    public fun drag(positionPx: Float, timeMs: Long) { scroller.drag(positionPx, timeMs) }

    /** The drag ended at [timeMs]: the list glides on. */
    public fun release(timeMs: Long) { pressed = false; scroller.release(timeMs); running = scroller.moving }

    /**
     * One frame of a hand: [down] while the poke is pressed or the pinch is held on the list, at [positionPx]
     * (ignored while not down). Starts, continues and ends the drag as [down] changes.
     */
    public fun feed(down: Boolean, positionPx: Float, timeMs: Long) {
        when {
            down && !pressed -> press(positionPx, timeMs)
            down -> drag(positionPx, timeMs)
            pressed -> release(timeMs)
        }
    }

    internal fun frame(timeMs: Long) {
        val d = scroller.step(timeMs, list.canScrollBackward, list.canScrollForward)
        if (d != 0f) list.dispatchRawDelta(d)
        overscroll = scroller.overscroll
        running = pressed || scroller.moving
    }
}

/** A [XrFlickState] for [list], stepped every frame while a drag, glide or spring back is under way. */
@Composable
public fun rememberXrFlick(list: LazyListState, config: FlickConfig = FlickConfig()): XrFlickState {
    val state = remember(list) { XrFlickState(list, FlickScroller(config)) }
    state.scroller.config = config
    LaunchedEffect(state) {
        snapshotFlow { state.running }.collect { if (it) while (state.running) withFrameMillis { t -> state.frame(t) } }
    }
    return state
}

/** Shifts the content by [state]'s overscroll, so a list pulled past an end follows the hand and springs back. */
public fun Modifier.xrFlickOverscroll(state: XrFlickState): Modifier = graphicsLayer { translationY = -state.overscroll }
