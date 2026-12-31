// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import kotlin.math.atan

/**
 * The fixed sizes of the layout estimate (docs/spec/validation.md, "Layout estimate"), in dp. A renderer draws nodes
 * no larger than these; the validator turns them into angles.
 */
internal object XrUiMetrics {
    /**
     * Millimetres one dp covers at 1 m on Android XR: the same constant as `ArPlacement.MmPerDpAt1m` in
     * toolkit-solvers, which spec cannot depend on. A dp is an angle: a panel at another distance is scaled with it.
     */
    const val MM_PER_DP_AT_1M = 0.868

    /** Degrees one dp covers. */
    val DEG_PER_DP: Double = Math.toDegrees(atan(MM_PER_DP_AT_1M / 1000.0))

    // The sizes of toolkit-ui's components that toolkit-render draws (XrSlate, DockButton, XrSwitch, XrSayItHint,
    // XrType): the estimate describes them, so the renderer's own measurements stay within it (RenderedSizeTest).
    const val CARD_PADDING = 24.0
    const val CARD_GAP = 12.0
    const val ROW_GAP = 8.0
    const val CARD_MIN_WIDTH = 120.0
    const val WRAP_WIDTH = 320.0
    const val BUTTON_HEIGHT = 64.0
    const val BUTTON_RING = 3.0
    const val BUTTON_INSET = 16.0
    const val HOLD_BAR = 12.0

    /** The gap between a button that needs a confirmation and its action's registered name, beside it. */
    const val NAME_GAP = 8.0

    /** The widest a registered name beside its button is drawn; a longer one is cut with an ellipsis. */
    const val NAME_MAX_WIDTH = 200.0
    const val TOGGLE_HEIGHT = 48.0
    const val TOGGLE_INSET = 12.0
    const val TOGGLE_LABEL_GAP = 16.0
    const val TARGET_GAP = 12.0

    const val LIST_GAP = 8.0
    const val LIST_MAX_HEIGHT = 280.0
    const val CARDS_GAP = 24.0
    const val PLACEHOLDER_CHARS = 8
    const val DOT = 12.0
    const val STATUS_GAP = 10.0
    const val VALUE_GAP = 8.0
    const val VALUE_LINE_GAP = 2.0
    const val HINT_INSET_H = 12.0
    const val HINT_INSET_V = 6.0
    const val ICON = 24.0
    const val SWITCH = 44.0
    const val DIVIDER = 1.0
    const val KIT_WIDTH = 320.0
    const val KIT_HEIGHT = 160.0
    const val WRAP_FILL = 0.9
    const val NARROW = 0.6
    const val WIDE = 1.0

    // Text sizes (sp) and line heights (sp), as XrType draws them: Title, Body, Meta.
    const val TITLE_SP = 22.0
    const val TITLE_LINE = 28.0
    const val BODY_SP = 17.0
    const val BODY_LINE = 25.0
    const val CAPTION_SP = 14.0
    const val CAPTION_LINE = 20.0

    /** A button's label (CommandBar.LabelSp); its width is estimated at body size, which leaves room for the semibold face. */
    const val BUTTON_LABEL_SP = 14.0

    fun deg(dp: Double): Double = dp * DEG_PER_DP

    /** The smallest view: a card with one line of body text and one button, as (width, height) degrees. */
    fun smallestViewDeg(fontScale: Double): Pair<Double, Double> {
        val w = 2 * CARD_PADDING + BUTTON_HEIGHT
        val h = 2 * CARD_PADDING + BODY_LINE * fontScale + CARD_GAP + BUTTON_HEIGHT
        return deg(w) to deg(h)
    }

    fun fmt(d: Double): String = String.format(java.util.Locale.ROOT, "%.1f", d)
}
