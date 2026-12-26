// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import kotlin.math.roundToInt

/**
 * Slider maths, in any unit: a point on a track (a fingertip, a ray's hit point, a touch) gives a value. `left` and
 * `right` are the ends of the thumb's travel along x, in the same unit as `x` (dp of the panel's layout, or metres in
 * the panel's local frame). [XrSlider] uses these functions for touch and the system pointer; call them with a poke
 * or pinch point to drive a slider by hand.
 *
 * `steps` follows Compose's slider: the number of stops BETWEEN the ends, so 0 is continuous and 4 gives 6 values.
 */
public object XrSliderMath {
    /** Where [x] lies on the travel from [left] to [right], 0..1 (clamped); 0 when the travel has no length. */
    public fun fractionAt(x: Float, left: Float, right: Float): Float =
        if (right <= left) 0f else ((x - left) / (right - left)).coerceIn(0f, 1f)

    /** Where [value] lies in [range], 0..1 (clamped); 0 for an empty range. */
    public fun fractionOf(value: Float, range: ClosedFloatingPointRange<Float>): Float {
        val len = range.endInclusive - range.start
        return if (len <= 0f) 0f else ((value - range.start) / len).coerceIn(0f, 1f)
    }

    /** [value] clamped to [range] and, when [steps] > 0, moved to the nearest of its `steps + 2` stops. */
    public fun snap(value: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0): Float {
        val len = range.endInclusive - range.start
        if (len <= 0f) return range.start
        val v = value.coerceIn(range.start, range.endInclusive)
        if (steps <= 0) return v
        val intervals = steps + 1
        val i = ((v - range.start) / len * intervals).roundToInt()
        // The ends exactly, not start + n * (len / n) with its rounding error.
        return if (i >= intervals) range.endInclusive else range.start + len * i / intervals
    }

    /** The value at [x] on the travel [left]..[right]: [fractionAt] mapped into [range], then [snap]ped. */
    public fun valueAt(x: Float, left: Float, right: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0): Float =
        snap(range.start + fractionAt(x, left, right) * (range.endInclusive - range.start), range, steps)

    /**
     * [value] moved by [stops] stops (negative: down), clamped. A stepped slider moves one stop per step; a continuous
     * one ([steps] = 0) moves [continuousFraction] of the range per step. For voice "increase" / "decrease".
     */
    public fun stepBy(
        value: Float,
        stops: Int,
        range: ClosedFloatingPointRange<Float>,
        steps: Int = 0,
        continuousFraction: Float = 0.1f,
    ): Float {
        val len = range.endInclusive - range.start
        val stop = if (steps > 0) len / (steps + 1) else len * continuousFraction
        return snap(snap(value, range, steps) + stop * stops, range, steps)
    }
}
