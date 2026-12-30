// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.solvers.EntityHighlight
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType

/**
 * The highlight round an entity, drawn from an [EntityHighlight]: fill the panel that sits at the entity's
 * [com.datamesh.xr.toolkit.solvers.HighlightFrame] with it. An outline is a thin accent line, a glow a wider soft one.
 * For an approximate fix the line is dashed and [approximateCaption] is shown at the bottom, so an approximate spot
 * never looks like a locked one; nothing is drawn for a lost fix or the `NONE` style.
 *
 * The overlay only shows roughly where the entity is: it is no measurement and makes no precision claim.
 *
 * Decorative unless [contentDescription] is given (for example "Pump B, highlighted"): TalkBack reads it while the
 * highlight shows.
 *
 * @param highlight what to draw, from [EntityHighlight.of].
 * @param modifier the overlay's modifier; it fills the size it is given.
 * @param approximateCaption the caption for an approximate fix (caller-supplied for other languages).
 * @param contentDescription what is highlighted, or null for a decorative highlight.
 * @param corner the corner radius.
 */
@Composable
public fun XrEntityHighlight(
    highlight: EntityHighlight,
    modifier: Modifier = Modifier,
    approximateCaption: String = "Approximate position",
    contentDescription: String? = null,
    corner: Dp = 12.dp,
) {
    if (!highlight.visible) {
        Box(modifier)
        return
    }
    val colors = LocalXrTheme.current.colors
    val described = if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
    Box(modifier.then(described)) {
        Canvas(Modifier.fillMaxSize()) {
            val glow = highlight.style == HighlightStyle.GLOW
            val width = (if (glow) 4.dp else 2.dp).toPx()
            val dash = if (highlight.dashed) PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 7.dp.toPx())) else null
            val r = CornerRadius(corner.toPx())
            // Every stroke is centred on the same rectangle, inset by half the widest one, so the glow spreads evenly
            // on both sides of the line and the dashes line up.
            val inset = (if (glow) width * 4f else width) / 2
            fun line(w: Float, alpha: Float) {
                drawRoundRect(
                    colors.accent.copy(alpha = colors.accent.alpha * alpha), Offset(inset, inset),
                    Size(size.width - 2 * inset, size.height - 2 * inset), r, Stroke(width = w, pathEffect = dash),
                )
            }
            if (glow) {
                // Wider, fainter strokes under the line make the glow; black is transparent on additive displays.
                line(width * 4f, 0.12f)
                line(width * 2.5f, 0.25f)
            }
            line(width, 1f)
        }
        if (highlight.captioned) {
            Text(
                approximateCaption, style = XrType.Meta, color = colors.textHi, maxLines = 1,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
                    .background(colors.panel, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}
