// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.EntityHighlight
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One strip of a highlight's panel ([xrHighlightStrips]): a band along one edge of the [XrHighlightPanel], holding the
 * part of the highlight drawn there. Put a panel at [pose], [widthM] x [heightM], and fill it with
 * [XrEntityHighlightStrip] for this strip.
 *
 * @property pose the strip's centre, in the panel's rotation.
 * @property widthM the strip's width, metres.
 * @property heightM the strip's height, metres.
 * @property leftM where the strip's left edge is, from the panel's left edge, metres.
 * @property topM where the strip's top edge is, from the panel's top edge, metres.
 */
public class XrHighlightStrip internal constructor(
    public val pose: Pose3,
    public val widthM: Float,
    public val heightM: Float,
    public val leftM: Float,
    public val topM: Float,
) {
    override fun toString(): String = "XrHighlightStrip(pose=$pose, widthM=$widthM, heightM=$heightM, leftM=$leftM, topM=$topM)"
}

/** An edge of a highlight's frame, for leaving its band out ([xrHighlightStrips]). */
public enum class HighlightEdge {
    /** The top edge. */
    TOP,

    /** The bottom edge. */
    BOTTOM,

    /** The left edge. */
    LEFT,

    /** The right edge. */
    RIGHT,
}

/**
 * The [panel] of [highlight] cut into the bands where something is drawn, for putting on four panels instead of one
 * (pure). A SceneCore panel takes the system's pointer wherever it is, drawn or not, and an outline's panel is as large
 * as the entity: cards in front of the entity can lose a pinch to it. The bands hold the line, a glow's halo, the
 * rounded corners and the captions; the frame's middle, where nothing is drawn, is left out, so it takes no pointer.
 *
 * Returns the top and bottom bands (the full width) and the left and right ones (between them); or the whole panel as
 * one strip when the bands would cover most of it anyway (a small part, or captions inside a small frame). Pass the
 * same values as to [xrHighlightPanel].
 *
 * [open] leaves out one band altogether, so that edge of the outline is not drawn and takes no pointer: the edge that
 * faces the row of cards (the bottom one when the cards are below the entity). A hand's ray passes behind the cards on
 * its way up, and on an XREAL Aura the system's pointer went from a card to the bottom edge of the outline behind it
 * while the ray stayed on the card. A band that holds a caption (the approximate caption below, a top caption above)
 * is kept, as is the single strip of a small part.
 */
public fun xrHighlightStrips(
    panel: XrHighlightPanel,
    highlight: EntityHighlight,
    approximateCaption: String = "Approximate position",
    topCaption: String? = null,
    strokeDeg: Float = DefaultStrokeDeg,
    cornerDeg: Float = DefaultCornerDeg,
    captionDeg: Float = DefaultCaptionDeg,
    open: HighlightEdge? = null,
): List<XrHighlightStrip> {
    val frame = panel.frame
    val g = HighlightGeometry(frame, highlight, strokeDeg, captionDeg)
    val w = panel.widthM
    val h = panel.heightM
    val marginX = (w - frame.widthM) / 2
    val marginY = (h - frame.heightM) / 2
    // How far inside the frame's edge something is drawn: the line or the glow, and the rounded corner's curve.
    val corner = min(frame.sizeForAngleM(cornerDeg), min(frame.widthM, frame.heightM) / 2)
    val reach = max(g.lineM, g.glowM) / 2 + corner + frame.sizeForAngleM(0.05f)
    var top = marginY + reach
    var bottom = marginY + reach
    if (!panel.captionsOutside) {
        // Captions inside the frame: the approximate one above the bottom line, the top one below the top line.
        val box = g.captionBoxM + g.lineM + frame.sizeForAngleM(0.05f)
        if (highlight.captioned) bottom = max(bottom, marginY + box + g.lineM)
        if (topCaption != null) top = max(top, marginY + box + g.lineM)
    }
    val side = marginX + reach
    // Bands covering most of the panel anyway: one panel is simpler.
    if (top + bottom >= h * 0.7f || 2 * side >= w * 0.7f) return listOf(strip(panel, 0f, 0f, w, h))
    val captionBelow = highlight.captioned
    val captionAbove = topCaption != null
    return listOfNotNull(
        strip(panel, 0f, 0f, w, top).takeUnless { open == HighlightEdge.TOP && !captionAbove },
        strip(panel, 0f, h - bottom, w, bottom).takeUnless { open == HighlightEdge.BOTTOM && !captionBelow },
        strip(panel, 0f, top, side, h - top - bottom).takeUnless { open == HighlightEdge.LEFT },
        strip(panel, w - side, top, side, h - top - bottom).takeUnless { open == HighlightEdge.RIGHT },
    )
}

/** The strip of [panel] from ([left], [top]) (metres from its top-left corner, y down), [w] x [h]. */
private fun strip(panel: XrHighlightPanel, left: Float, top: Float, w: Float, h: Float): XrHighlightStrip {
    val p = panel.pose
    val cx = left + w / 2 - panel.widthM / 2
    val cy = panel.heightM / 2 - (top + h / 2)
    val at = p.position + p.rotation.rotate(Vec3(cx, cy, 0f))
    return XrHighlightStrip(Pose3(at, p.rotation), w, h, left, top)
}

/**
 * The part of [XrEntityHighlight] (the overload that takes a panel) that falls on [strip]: the whole highlight laid out
 * at the panel's size, at the strip's scale, and moved so the strip's part fills this. Fill the strip's panel with it.
 * Give [contentDescription] to one strip of the highlight only. The other parameters are [XrEntityHighlight]'s.
 */
@Composable
public fun XrEntityHighlightStrip(
    highlight: EntityHighlight,
    panel: XrHighlightPanel,
    strip: XrHighlightStrip,
    modifier: Modifier = Modifier,
    tone: HighlightTone = HighlightTone.NORMAL,
    strokeDeg: Float = DefaultStrokeDeg,
    cornerDeg: Float = DefaultCornerDeg,
    captionDeg: Float = DefaultCaptionDeg,
    approximateCaption: String = "Approximate position",
    topCaption: String? = null,
    contentDescription: String? = null,
) {
    XrHighlightStripLayout(panel, strip, modifier) {
        XrEntityHighlight(highlight, panel, tone = tone, strokeDeg = strokeDeg, cornerDeg = cornerDeg, captionDeg = captionDeg,
            approximateCaption = approximateCaption, topCaption = topCaption, contentDescription = contentDescription)
    }
}

/**
 * [content], drawn at the size of the whole [panel] (it fills what it is given, as [XrEntityHighlight] does), at
 * [strip]'s scale and moved so that [strip]'s part fills this: for a highlight drawn by other code (a kit's overlay) on
 * the strips of [xrHighlightStrips].
 */
@Composable
public fun XrHighlightStripLayout(panel: XrHighlightPanel, strip: XrHighlightStrip, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val pxPerM = if (strip.widthM > 0f) constraints.maxWidth / strip.widthM else 0f
        val fullW = (panel.widthM * pxPerM).roundToInt().coerceAtLeast(1)
        val fullH = (panel.heightM * pxPerM).roundToInt().coerceAtLeast(1)
        val p = measurables.first().measure(Constraints.fixed(fullW, fullH))
        layout(constraints.maxWidth, constraints.maxHeight) {
            p.place(-(strip.leftM * pxPerM).roundToInt(), -(strip.topM * pxPerM).roundToInt())
        }
    }
}
