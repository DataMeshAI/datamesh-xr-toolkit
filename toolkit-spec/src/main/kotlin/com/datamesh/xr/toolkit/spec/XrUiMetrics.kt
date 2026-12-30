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

    const val CARD_PADDING = 16.0
    const val CARD_GAP = 8.0
    const val CARD_MIN_WIDTH = 120.0
    const val WRAP_WIDTH = 320.0
    const val TARGET_HEIGHT = 48.0
    const val TARGET_GAP = 12.0
    const val LINE_HEIGHT = 1.3

    const val LIST_GAP = 4.0
    const val LIST_MAX_HEIGHT = 240.0
    const val CARDS_GAP = 24.0
    const val PLACEHOLDER_CHARS = 8
    const val DOT = 12.0
    const val INLINE_GAP = 8.0
    const val HINT_GLYPH = 20.0
    const val HINT_GAP = 6.0
    const val ICON = 24.0
    const val SWITCH = 44.0
    const val DIVIDER = 1.0
    const val KIT_WIDTH = 320.0
    const val KIT_HEIGHT = 160.0
    const val WRAP_FILL = 0.9
    const val NARROW = 0.6
    const val WIDE = 1.0

    const val TITLE_SP = 20.0
    const val BODY_SP = 16.0
    const val CAPTION_SP = 13.0

    fun deg(dp: Double): Double = dp * DEG_PER_DP

    /** The smallest view: a card with one line of body text and one button, as (width, height) degrees. */
    fun smallestViewDeg(fontScale: Double): Pair<Double, Double> {
        val w = 2 * CARD_PADDING + TARGET_HEIGHT
        val h = 2 * CARD_PADDING + BODY_SP * fontScale * LINE_HEIGHT + CARD_GAP + TARGET_HEIGHT
        return deg(w) to deg(h)
    }

    fun fmt(d: Double): String = String.format(java.util.Locale.ROOT, "%.1f", d)
}
