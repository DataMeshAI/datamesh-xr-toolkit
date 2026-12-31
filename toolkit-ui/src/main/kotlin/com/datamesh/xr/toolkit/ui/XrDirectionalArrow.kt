// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.solvers.DirectionalIndicator
import com.datamesh.xr.toolkit.solvers.IndicatorState
import com.datamesh.xr.toolkit.theme.LocalXrTheme

/**
 * An edge-of-view arrow pointing at content the wearer cannot see, drawn from a [DirectionalIndicator] result. Place it
 * as an overlay over the whole head-locked view (it fills the size it is given); the arrow sits at the state's edge
 * position and fades in while [IndicatorState.outOfView] is true, out otherwise. Colours come from the theme (accent
 * fill, high-contrast outline).
 *
 * Decorative by default. Pass [contentDescription] (caller-supplied, for example "Report panel is to your right") to
 * have TalkBack announce it while it shows.
 *
 * @param state where the arrow goes, from [DirectionalIndicator.update].
 * @param modifier the overlay's modifier.
 * @param contentDescription what the arrow points at, or null for a decorative arrow.
 * @param size the arrow's length.
 * @param fadeMs how long it takes to fade in or out, milliseconds.
 */
@Composable
public fun XrDirectionalArrow(
    state: IndicatorState,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    size: Dp = 40.dp,
    fadeMs: Int = 150,
): Unit = XrDirectionalArrow(state, HighlightTone.NORMAL, modifier, contentDescription, size, fadeMs)

/**
 * [XrDirectionalArrow] in a [tone]: [HighlightTone.ALERT] fills the arrow with the theme's failure colour, for an
 * entity in alarm (as [XrEntityHighlight] outlines it); [HighlightTone.NORMAL] is the accent. Colour is never the only
 * cue: the arrow showing is the cue, and the view says why.
 *
 * @param state where the arrow goes, from [DirectionalIndicator.update].
 * @param tone the arrow's fill colour.
 * @param modifier the overlay's modifier.
 * @param contentDescription what the arrow points at, or null for a decorative arrow.
 * @param size the arrow's length.
 * @param fadeMs how long it takes to fade in or out, milliseconds.
 */
@Composable
public fun XrDirectionalArrow(
    state: IndicatorState,
    tone: HighlightTone,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    size: Dp = 40.dp,
    fadeMs: Int = 150,
) {
    val colors = LocalXrTheme.current.colors
    val fill = if (tone == HighlightTone.ALERT) colors.fail else colors.accent
    val alpha by animateFloatAsState(if (state.outOfView) 1f else 0f, tween(fadeMs), label = "arrow")
    val described = if (contentDescription != null && state.outOfView) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
    Canvas(modifier.fillMaxSize().then(described)) {
        if (alpha <= 0f) return@Canvas
        val c = Offset((state.x + 1f) / 2f * this.size.width, (1f - state.y) / 2f * this.size.height)
        val len = size.toPx()
        // An arrowhead pointing right, centred on c; rotated to the state's direction (counter-clockwise, y up).
        val path = Path().apply {
            moveTo(c.x + len / 2, c.y)
            lineTo(c.x - len / 2, c.y - len * 0.42f)
            lineTo(c.x - len * 0.25f, c.y)
            lineTo(c.x - len / 2, c.y + len * 0.42f)
            close()
        }
        rotate(-state.rotationDeg, pivot = c) {
            drawPath(path, fill.copy(alpha = fill.alpha * alpha))
            drawPath(path, colors.textHi.copy(alpha = alpha), style = Stroke(width = 1.5.dp.toPx(), join = StrokeJoin.Round))
        }
    }
}

