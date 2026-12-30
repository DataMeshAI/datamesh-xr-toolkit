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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.datamesh.xr.toolkit.solvers.EntityHighlight
import com.datamesh.xr.toolkit.solvers.HighlightFrame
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
    val colors = LocalXrTheme.current.colors
    HighlightOverlay(
        highlight, modifier, colors.accent, approximateCaption, contentDescription,
        strokePx = { _ -> 2.dp.toPx() }, cornerPx = { _ -> corner.toPx() }, dashPx = { _ -> 10.dp.toPx() to 7.dp.toPx() },
        captionStyle = { XrType.Meta },
    )
}

/**
 * How a highlight is coloured: [NORMAL] in the theme's accent, [ALERT] in its failure colour, for an entity in alarm.
 * Colour is never the only cue: say why in the view (a status, a value's level) as well.
 */
public enum class HighlightTone {
    /** The theme's accent colour. */
    NORMAL,

    /** The theme's failure colour, for an entity in alarm. */
    ALERT,
}

/**
 * The highlight round an entity at [frame], drawn from an [EntityHighlight], with its line and caption sized **in
 * angle**: the panel at [frame] is drawn at its size in metres, so a line of a fixed number of dp would get thinner
 * the farther away the entity is. Here the line is [strokeDeg] degrees wide as seen from the eye (a glow twice that),
 * the corners [cornerDeg], and the caption of an approximate fix [captionDeg] tall, at any distance. Fill the panel
 * that sits at [frame], sized to it, with this.
 *
 * The overlay only shows roughly where the entity is: it is no measurement and makes no precision claim.
 *
 * @param highlight what to draw, from [EntityHighlight.of].
 * @param frame where the overlay's panel is ([HighlightFrame.of]): its width and distance give the scale.
 * @param modifier the overlay's modifier; it fills the size it is given.
 * @param tone [HighlightTone.ALERT] for an entity in alarm (the theme's failure colour), else the accent.
 * @param strokeDeg the line's width as seen from the eye, degrees. The default, 0.2 degrees, is about 3.5 dp at 1 m.
 * @param cornerDeg the corner radius as seen from the eye, degrees.
 * @param captionDeg the caption's text size as seen from the eye, degrees (0.5 degrees is 30 arcminutes).
 * @param approximateCaption the caption for an approximate fix (caller-supplied for other languages).
 * @param contentDescription what is highlighted, or null for a decorative highlight.
 */
@Composable
public fun XrEntityHighlight(
    highlight: EntityHighlight,
    frame: HighlightFrame,
    modifier: Modifier = Modifier,
    tone: HighlightTone = HighlightTone.NORMAL,
    strokeDeg: Float = DefaultStrokeDeg,
    cornerDeg: Float = DefaultCornerDeg,
    captionDeg: Float = DefaultCaptionDeg,
    approximateCaption: String = "Approximate position",
    contentDescription: String? = null,
) {
    val colors = LocalXrTheme.current.colors
    val color = if (tone == HighlightTone.ALERT) colors.fail else colors.accent
    val pxPerM = { width: Float -> pixelsPerMetre(frame, width) }
    val captionM = remember(frame, captionDeg) { frame.sizeForAngleM(captionDeg) }
    HighlightOverlay(
        highlight, modifier, color, approximateCaption, contentDescription,
        strokePx = { w -> anglePx(frame, strokeDeg, w) },
        cornerPx = { w -> anglePx(frame, cornerDeg, w) },
        dashPx = { w -> anglePx(frame, strokeDeg, w) * 5f to anglePx(frame, strokeDeg, w) * 3.5f },
        captionStyle = { widthPx -> XrType.Meta.copy(fontSize = (captionM * pxPerM(widthPx) / fontScale / density).sp) },
    )
}

/** [XrEntityHighlight]'s default line width as seen from the eye, degrees (about 3.5 dp at 1 m). */
public const val DefaultStrokeDeg: Float = 0.2f

/** [XrEntityHighlight]'s default corner radius as seen from the eye, degrees. */
public const val DefaultCornerDeg: Float = 0.7f

/** [XrEntityHighlight]'s default caption size as seen from the eye, degrees (30 arcminutes). */
public const val DefaultCaptionDeg: Float = 0.5f

/** Pixels per metre on an overlay [widthPx] wide that fills [frame] ([HighlightFrame.widthM] wide). */
internal fun pixelsPerMetre(frame: HighlightFrame, widthPx: Float): Float = if (frame.widthM > 0f) widthPx / frame.widthM else 0f

/** The pixels, on an overlay [widthPx] wide that fills [frame], that the eye sees under [deg] degrees. */
internal fun anglePx(frame: HighlightFrame, deg: Float, widthPx: Float): Float = frame.sizeForAngleM(deg) * pixelsPerMetre(frame, widthPx)

/** The overlay of both [XrEntityHighlight]s; sizes are functions of the overlay's width in pixels. */
@Composable
private fun HighlightOverlay(
    highlight: EntityHighlight,
    modifier: Modifier,
    color: Color,
    approximateCaption: String,
    contentDescription: String?,
    strokePx: Density.(Float) -> Float,
    cornerPx: Density.(Float) -> Float,
    dashPx: Density.(Float) -> Pair<Float, Float>,
    captionStyle: Density.(Float) -> TextStyle,
) {
    if (!highlight.visible) {
        Box(modifier)
        return
    }
    val colors = LocalXrTheme.current.colors
    val described = if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
    var widthPx by remember { mutableFloatStateOf(0f) }
    Box(modifier.then(described).onSizeChanged { widthPx = it.width.toFloat() }) {
        Canvas(Modifier.fillMaxSize()) {
            val glow = highlight.style == HighlightStyle.GLOW
            val base = strokePx(size.width)
            val width = if (glow) base * 2f else base
            val dash = if (highlight.dashed) dashPx(size.width).let { (on, off) -> PathEffect.dashPathEffect(floatArrayOf(on, off)) } else null
            val r = CornerRadius(cornerPx(size.width))
            // Every stroke is centred on the same rectangle, inset by half the widest one, so the glow spreads evenly
            // on both sides of the line and the dashes line up.
            val inset = (if (glow) width * 4f else width) / 2
            fun line(w: Float, alpha: Float) {
                drawRoundRect(
                    color.copy(alpha = color.alpha * alpha), Offset(inset, inset),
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
            val density = LocalDensity.current
            Text(
                approximateCaption, style = with(density) { captionStyle(widthPx) }, color = colors.textHi, maxLines = 1,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
                    .background(colors.panel, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}
