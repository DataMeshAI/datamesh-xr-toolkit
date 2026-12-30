// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import com.datamesh.xr.toolkit.solvers.EntityHighlight
import com.datamesh.xr.toolkit.solvers.HighlightFrame
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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

/**
 * The highlight round an entity drawn on a [panel] ([xrHighlightPanel]) rather than on the bare frame: fill the panel,
 * put at [XrHighlightPanel.pose] and sized [XrHighlightPanel.widthM] x [XrHighlightPanel.heightM], with this. The
 * line, its corners and the captions are sized in angle as in the frame overload, and the line is drawn on the part's
 * frame, centred on the panel; the corners are never rounder than half the frame's smaller side. Nothing is cut off:
 * the line's halo is in the panel's margin, and the captions ([approximateCaption] while the fix is approximate,
 * [topCaption] if given) are inside the frame when it holds them and outside it (below it, the top one above) when it
 * is too small, as for a small part far away. Caption text is never smaller than [captionDeg], the readability
 * floor on see-through glasses: the panel is as wide as the caption needs, and a very long caption wraps to two lines.
 *
 * The overlay only shows roughly where the entity is: it is no measurement and makes no precision claim.
 *
 * @param highlight what to draw, from [EntityHighlight.of].
 * @param panel the panel, from [xrHighlightPanel] with the same captions and angles.
 * @param modifier the overlay's modifier; it fills the size it is given.
 * @param tone [HighlightTone.ALERT] for an entity in alarm (the theme's failure colour), else the accent.
 * @param strokeDeg the line's width as seen from the eye, degrees.
 * @param cornerDeg the corner radius as seen from the eye, degrees.
 * @param captionDeg the captions' text size as seen from the eye, degrees.
 * @param approximateCaption the caption for an approximate fix (caller-supplied for other languages).
 * @param topCaption a caption above the line, or null (for example "Cutaway model, not to scale").
 * @param contentDescription what is highlighted, or null for a decorative highlight.
 */
@Composable
public fun XrEntityHighlight(
    highlight: EntityHighlight,
    panel: XrHighlightPanel,
    modifier: Modifier = Modifier,
    tone: HighlightTone = HighlightTone.NORMAL,
    strokeDeg: Float = DefaultStrokeDeg,
    cornerDeg: Float = DefaultCornerDeg,
    captionDeg: Float = DefaultCaptionDeg,
    approximateCaption: String = "Approximate position",
    topCaption: String? = null,
    contentDescription: String? = null,
) {
    if (!highlight.visible) {
        Box(modifier)
        return
    }
    val colors = LocalXrTheme.current.colors
    val color = if (tone == HighlightTone.ALERT) colors.fail else colors.accent
    val frame = panel.frame
    val g = remember(frame, highlight, strokeDeg, captionDeg) { HighlightGeometry(frame, highlight, strokeDeg, captionDeg) }
    val described = if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
    var widthPx by remember { mutableFloatStateOf(0f) }
    val pxPerM = if (panel.widthM > 0f) widthPx / panel.widthM else 0f
    val density = LocalDensity.current
    // Never smaller than captionDeg: the panel is sized for it (xrHighlightPanel).
    val captionSp = (g.captionM * pxPerM / density.fontScale / density.density).coerceAtLeast(0.1f)
    // The line height follows the text size, so the caption's box is as tall as the panel allows for it.
    val captionStyle = XrType.Meta.copy(fontSize = captionSp.sp, lineHeight = (captionSp * 1.2f).sp)
    Box(modifier.then(described).onSizeChanged { widthPx = it.width.toFloat() }) {
        Canvas(Modifier.fillMaxSize()) {
            val k = if (panel.widthM > 0f) size.width / panel.widthM else 0f
            val w = frame.widthM * k
            val h = frame.heightM * k
            val left = (size.width - w) / 2
            val top = (size.height - h) / 2
            val glow = highlight.style == HighlightStyle.GLOW
            val line = g.lineM * k
            val dash = if (highlight.dashed) {
                val (on, off) = g.dashM(frame.sizeForAngleM(strokeDeg))
                PathEffect.dashPathEffect(floatArrayOf(on * k, off * k))
            } else null
            val r = CornerRadius(min(frame.sizeForAngleM(cornerDeg) * k, min(w, h) / 2))
            fun stroke(width: Float, alpha: Float) {
                drawRoundRect(color.copy(alpha = color.alpha * alpha), Offset(left, top), Size(w, h), r, Stroke(width = width, pathEffect = dash))
            }
            if (glow) {
                val widest = g.glowM * k
                stroke(widest, 0.12f)
                stroke(line + (widest - line) / 2f, 0.25f)
            }
            stroke(line, 1f)
        }
        if (pxPerM > 0f) {
            val pad = with(density) { (g.captionM * pxPerM * HighlightGeometry.CaptionPadEm).toDp() }
            val padV = with(density) { (g.captionM * pxPerM * 0.15f).toDp() }
            val maxW = with(density) { widthPx.toDp() }
            val frameHalfPx = frame.heightM * pxPerM / 2
            val gapPx = (g.gapM + if (panel.captionsOutside) g.haloM else g.lineM) * pxPerM
            @Composable
            fun caption(text: String, below: Boolean) {
                var hPx by remember(text) { mutableFloatStateOf(0f) }
                val y = if (panel.captionsOutside) {
                    if (below) frameHalfPx + gapPx + hPx / 2 else -(frameHalfPx + gapPx + hPx / 2)
                } else {
                    if (below) frameHalfPx - gapPx - hPx / 2 else -(frameHalfPx - gapPx - hPx / 2)
                }
                Box(
                    Modifier.align(Alignment.Center).offset { IntOffset(0, y.roundToInt()) }.widthIn(max = maxW)
                        .onSizeChanged { hPx = it.height.toFloat() }
                        .background(colors.panel, RoundedCornerShape(pad / 2)).padding(horizontal = pad, vertical = padV),
                ) { Text(text, style = captionStyle, color = colors.textHi, maxLines = 2, textAlign = TextAlign.Center) }
            }
            if (highlight.captioned) caption(approximateCaption, below = true)
            if (topCaption != null) caption(topCaption, below = false)
        }
    }
}

/**
 * The panel a highlight at [frame] is drawn on ([xrHighlightPanel]): the frame grown about its centre, so that the
 * line, a glow's halo and the captions always fit. The highlight's line follows [frame] itself, centred on the panel:
 * the panel is larger only where the line and the captions need it, so the highlight never looks larger than the part.
 *
 * Put the panel at [pose] (the frame's), [widthM] x [heightM], and fill it with the [XrEntityHighlight] that takes a
 * panel.
 *
 * @property frame the part's frame ([HighlightFrame.of]): the line is drawn on it.
 * @property widthM the panel's width, metres: at least the frame's, plus the line's halo, and as wide as the widest
 *   caption.
 * @property heightM the panel's height, metres.
 * @property captionsOutside whether the captions go outside the frame (below it, and a top caption above it): the
 *   frame is too small, as seen from the eye, to hold them inside.
 */
public class XrHighlightPanel internal constructor(
    public val frame: HighlightFrame,
    public val widthM: Float,
    public val heightM: Float,
    public val captionsOutside: Boolean,
) {
    /** The panel's pose: the frame's centre and rotation. */
    public val pose: com.datamesh.xr.toolkit.math.Pose3 get() = frame.pose

    override fun equals(other: Any?): Boolean = other is XrHighlightPanel && frame == other.frame &&
        widthM == other.widthM && heightM == other.heightM && captionsOutside == other.captionsOutside

    override fun hashCode(): Int = ((frame.hashCode() * 31 + widthM.hashCode()) * 31 + heightM.hashCode()) * 31 + captionsOutside.hashCode()

    override fun toString(): String = "XrHighlightPanel(frame=$frame, widthM=$widthM, heightM=$heightM, captionsOutside=$captionsOutside)"
}

/**
 * The panel for [highlight] at [frame] (pure): [frame] grown about its centre so nothing is cut off, whatever the
 * part's size and distance. A small part far away (a sensor 0.1 m across at 6 m is about 1 degree) gets a panel
 * larger than its frame, its line still on the frame, and its captions outside it.
 *
 * - **The line**: the panel has room on every side for the line, [strokeDeg] as seen from the eye (a glow's halo too).
 * - **The captions**: [approximateCaption] while the fix is approximate, and [topCaption] (for example a cutaway's
 *   "not to scale"), each [captionDeg] tall. They go inside the frame when it holds them with room to spare, and
 *   otherwise outside it, below (the top one above), the panel growing by the same on both sides, so its centre stays on
 *   the frame's. Caption text keeps its size, never below [captionDeg]: the panel is as wide as the widest caption is
 *   estimated to be, and a caption wider than [CaptionMaxLineEm] ems wraps to two lines, the panel taller for them.
 *
 * Pass the same values to [XrEntityHighlight].
 */
public fun xrHighlightPanel(
    frame: HighlightFrame,
    highlight: EntityHighlight,
    approximateCaption: String = "Approximate position",
    topCaption: String? = null,
    strokeDeg: Float = DefaultStrokeDeg,
    captionDeg: Float = DefaultCaptionDeg,
): XrHighlightPanel {
    val g = HighlightGeometry(frame, highlight, strokeDeg, captionDeg)
    val captions = listOfNotNull(approximateCaption.takeIf { highlight.captioned }, topCaption)
    val widest = captions.maxOfOrNull { g.captionLineWidthM(it) } ?: 0f
    val inside = captions.isEmpty() || (captions.all { g.captionLines(it) == 1 } && g.fitsInside(widest, captions.size))
    val w = max(frame.widthM + 2 * g.haloM, if (inside) 0f else widest)
    val box = captions.maxOfOrNull { g.captionBoxM(g.captionLines(it)) } ?: 0f
    val h = frame.heightM + 2 * (if (inside) g.haloM else g.haloM + g.gapM + box)
    return XrHighlightPanel(frame, w, h, !inside)
}

/** The sizes, in metres on the frame, that a highlight's line and captions need (pure). */
internal class HighlightGeometry(frame: HighlightFrame, highlight: EntityHighlight, strokeDeg: Float, captionDeg: Float) {
    private val glow = highlight.style == HighlightStyle.GLOW

    /** The line's width: twice the stroke for a glow. */
    val lineM: Float = frame.sizeForAngleM(strokeDeg) * (if (glow) 2f else 1f)

    private val frameW = frame.widthM
    private val frameH = frame.heightM

    /**
     * A glow's widest stroke: four lines, but no wider than half the frame's smaller side, so on a small part the glow
     * does not fill the frame.
     */
    val glowM: Float = if (glow) min(lineM * 4f, max(lineM, min(frameW, frameH) / 2f)) else lineM

    /** How far the line reaches out of the frame: half its width, or half a glow's widest stroke. */
    val haloM: Float = glowM / 2f

    /**
     * A dash and the gap after it: five and three and a half strokes, but at least eight dashes round the frame, so a
     * small part's dashed line still reads as dashed rather than as a few arcs.
     */
    fun dashM(strokeM: Float): Pair<Float, Float> {
        val on = min(strokeM * 5f, 2f * (frameW + frameH) / (8f * 1.7f))
        return on to on * 0.7f
    }

    /** The caption's text size. */
    val captionM: Float = frame.sizeForAngleM(captionDeg)

    /** A caption's box: its line of text and its padding. */
    val captionBoxM: Float = captionM * CaptionBoxEm

    /** A caption's box of [lines] lines. */
    fun captionBoxM(lines: Int): Float = captionM * (CaptionBoxEm + CaptionLineEm * (lines - 1))

    /** The lines a caption takes: two when it is wider than [CaptionMaxLineEm] ems on one. */
    fun captionLines(text: String): Int = if (captionWidthM(text) > captionM * CaptionMaxLineEm) 2 else 1

    /** The width of a caption's box, with its text on [captionLines] lines (the longer line a little over half). */
    fun captionLineWidthM(text: String): Float =
        if (captionLines(text) == 1) captionWidthM(text) else captionM * (CaptionEm * text.codePointCount(0, text.length) * 0.6f + CaptionPadEm * 2)

    /** The gap between the line and a caption outside the frame. */
    val gapM: Float = captionM * 0.3f

    /** A caption's estimated width: [CaptionEm] per code point, and its padding. */
    fun captionWidthM(text: String): Float = captionM * (CaptionEm * text.codePointCount(0, text.length) + CaptionPadEm * 2)

    /** Whether [n] captions, the widest [widestM], fit inside the frame with half its height left clear. */
    fun fitsInside(widestM: Float, n: Int): Boolean =
        widestM + 2 * (lineM + gapM) <= frameW && n * (captionBoxM + gapM) + 2 * lineM <= frameH / 2

    companion object {
        /** A caption's estimated width per code point and its side padding, in its text size (ems). */
        const val CaptionEm = 0.62f
        const val CaptionPadEm = 0.5f

        /** A caption's box height, in its text size: a line of text (1.2) and the padding. */
        const val CaptionBoxEm = 1.6f

        /** Each further line of a caption, in its text size. */
        const val CaptionLineEm = 1.2f
    }
}

/** [XrEntityHighlight]'s default line width as seen from the eye, degrees (about 3.5 dp at 1 m). */
public const val DefaultStrokeDeg: Float = 0.2f

/** [XrEntityHighlight]'s default corner radius as seen from the eye, degrees. */
public const val DefaultCornerDeg: Float = 0.7f

/**
 * The longest caption line of [xrHighlightPanel], in the caption's text size (ems): a longer caption wraps to two
 * lines rather than making the panel very wide. At the default 0.5 degrees that is 12 degrees.
 */
public const val CaptionMaxLineEm: Float = 24f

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
            // Every stroke is centred on the same rectangle, inset by half the widest one, so the glow spreads evenly
            // on both sides of the line and the dashes line up. The corners are never rounder than half its side.
            val inset = (if (glow) width * 4f else width) / 2
            val r = CornerRadius(min(cornerPx(size.width), max(0f, min(size.width, size.height) / 2 - inset)))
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
            // Its text never smaller than given: on two lines when it does not fit the overlay's width on one.
            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
                    .background(colors.panel, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                FittedCaption(approximateCaption, with(density) { captionStyle(widthPx) }, colors.textHi)
            }
        }
    }
}

/** [text] in [style] at its own size, never smaller: on two lines when it does not fit the width on one. */
@Composable
private fun FittedCaption(text: String, style: TextStyle, color: Color) {
    Text(text, style = style, color = color, maxLines = 2)
}
