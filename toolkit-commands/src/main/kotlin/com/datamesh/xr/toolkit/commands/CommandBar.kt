// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.commands

/**
 * Layout rules of the fixed command dock (an Orbiter under the card), pure so they are unit-tested. The dock is
 * exactly as wide as the card, with five button slots 8 dp apart inside 8 dp padding (102.4 dp each under a 560 dp
 * card), 64 dp tall (Android XR asks for at least 56 x 56 dp), icon above a 14 sp label. A label too long for one line
 * wraps to two, and then every button of that dock is one line taller, so the row stays even; labels never shrink and
 * buttons never squeeze.
 */
public object CommandBar {
    /** The default card width (dp); the dock is exactly this wide. */
    public const val CardWidth: Float = 560f

    /** A one-line button's height, dp. */
    public const val ButtonHeight: Float = 64f

    /** The gap between buttons, dp. */
    public const val Gap: Float = 8f

    /** The dock's inner padding, dp. */
    public const val Padding: Float = 8f

    /** The label's inset inside a button, each side, dp. */
    public const val LabelInset: Float = 6f

    /** The label's text size, sp. */
    public const val LabelSp: Float = 14f

    /** The line height of a label (sp is about dp at the panel's density); a second line adds this much. */
    public const val LabelLineHeight: Float = 18f

    /** The most buttons a dock holds. */
    public const val Slots: Int = 5

    /** Width (dp) of every button in a dock [barWidth] dp wide: a fifth of what is left after padding and gaps. */
    public fun buttonWidth(barWidth: Float = CardWidth): Float = (barWidth - 2 * Padding - (Slots - 1) * Gap) / Slots

    /** Semibold labels run a little wider than the em estimate. */
    internal const val LabelWeightFactor: Float = 1.04f

    /**
     * Whether [label] fits one line of a button at [LabelSp]. The text area is the button less its inset each side
     * (the button keeps 3 dp of that inset for its glow ring).
     */
    public fun fitsOneLine(label: String, barWidth: Float = CardWidth): Boolean =
        em(label) * LabelSp * LabelWeightFactor <= buttonWidth(barWidth) - 2 * LabelInset

    /** Label lines the bar needs: 2 if any label wraps, else 1. */
    public fun labelLines(labels: List<String>, barWidth: Float = CardWidth): Int =
        if (labels.all { fitsOneLine(it, barWidth) }) 1 else 2

    /** Height (dp) of every button for [labels]: [ButtonHeight], or one label line taller when any label wraps. */
    public fun buttonHeight(labels: List<String>, barWidth: Float = CardWidth): Float =
        ButtonHeight + (labelLines(labels, barWidth) - 1) * LabelLineHeight

    /** Approximate width in ems: CJK and full-width characters are one em, others a little over half. */
    public fun em(label: String): Float = label.sumOf { c ->
        when {
            c.code >= 0x2E80 -> 1.0
            c.isUpperCase() -> 0.68
            c == ' ' -> 0.3
            else -> 0.56
        }
    }.toFloat()

    /**
     * The style each button is drawn in. An [explicit] style wins; otherwise TEXT for the de-emphasised ([muted])
     * commands and TONAL for the rest. At most one FILLED per bar (the main action): later ones become TONAL.
     */
    public fun styles(explicit: List<CommandStyle?>, muted: List<Boolean>): List<CommandStyle> {
        var filled = false
        return explicit.mapIndexed { i, style ->
            val s = style ?: if (muted.getOrElse(i) { false }) CommandStyle.TEXT else CommandStyle.TONAL
            if (s == CommandStyle.FILLED) { if (filled) CommandStyle.TONAL else s.also { filled = true } } else s
        }
    }
}
