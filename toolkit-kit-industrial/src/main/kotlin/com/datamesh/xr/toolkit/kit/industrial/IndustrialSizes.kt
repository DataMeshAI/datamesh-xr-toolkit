// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.industrial

import com.datamesh.xr.toolkit.spec.XrUiKitNode
import com.datamesh.xr.toolkit.spec.XrUiKitSizes
import com.datamesh.xr.toolkit.spec.XrUiSizeDp
import kotlin.math.ceil
import kotlin.math.max

/**
 * The layout estimate of the industrial kit's nodes (docs/kit-industrial.md, "Sizes"), dp, with text scaled by the
 * font scale `f`. Low enough that the pump views fit the `below` band of the XREAL Aura (9.35 degrees, about 188 dp),
 * and wide enough that a field's whole text shows: what the wearer confirms is never cut off.
 *
 * | Node | Width | Height |
 * |---|---|---|
 * | `industrial.trend` | 240 | 56 |
 * | `industrial.voiceField` | its text, 12 and a 104 dp button | the larger of 64 and two caption lines, 40 f, or a caption and a body line, 45 f + 2 |
 * | `industrial.numberConfirm` | its text and two such buttons, 12 apart | the larger of 64 and a caption line and a title line, 48 f |
 * | `industrial.highlight`, `industrial.cutaway` | 3D content: no card | |
 *
 * A field's text is as wide as its longest line: its label, the kit's prompts and refusals in [words], and for a
 * voice field half of `maxChars` read back on each of two lines; for a number, the label tagged as a manual reading
 * and the longest number its range allows. Widths count 0.66 em per code point (a little more than the layout
 * estimate's 0.6, so mixed-case text fits) and 1 em for wide ones. The kit draws each node no larger than this (`IndustrialSizeTest`).
 *
 * @param words the kit's text, whose lengths set the fields' widths.
 */
public class IndustrialSizes(private val words: IndustrialWords = IndustrialWords()) : XrUiKitSizes {
    override fun sizeDp(node: XrUiKitNode, fontScale: Double): XrUiSizeDp? = when (node.type) {
        IndustrialKit.TREND -> XrUiSizeDp(TREND_WIDTH, TREND_HEIGHT)
        IndustrialKit.VOICE_FIELD -> XrUiSizeDp(fieldWidth(voiceTextWidth(node, fontScale), 1), voiceHeight(fontScale))
        IndustrialKit.NUMBER_CONFIRM -> XrUiSizeDp(fieldWidth(numberTextWidth(node, fontScale), 2), numberHeight(fontScale))
        else -> null
    }

    private fun voiceTextWidth(node: XrUiKitNode, f: Double): Double {
        val label = node.properties["label"] as? String ?: ""
        val maxChars = (node.properties["maxChars"] as? Double)?.toInt() ?: VoiceFieldBinding.MAX_TEXT
        val readBack = words.readBack("").length + 2 + maxChars
        return listOf(
            width(label, CAPTION_SP, f), width(words.sayText, BODY_SP, f), width(words.tooLong, BODY_SP, f), width(words.stopped, BODY_SP, f),
            ceil(readBack / 2.0) * NARROW * CAPTION_SP * f,
        ).max()
    }

    private fun numberTextWidth(node: XrUiKitNode, f: Double): Double {
        val label = node.properties["label"] as? String ?: ""
        val unit = node.properties["unit"] as? String
        val range = node.properties["range"] as? List<*>
        val lo = (range?.getOrNull(0) as? Double) ?: 0.0
        val hi = (range?.getOrNull(1) as? Double) ?: 0.0
        // The longest number the range allows, to six decimals at most (as ManualNumber reads them), with the unit.
        val longest = "-" + "9".repeat(max(ManualNumber.format(lo).length, ManualNumber.format(hi).length)) + ".999999"
        val out = words.outOfRange(longest, ManualNumber.format(lo), ManualNumber.format(hi))
        return listOf(
            width("${words.manualReading} · $label", CAPTION_SP, f), width(words.sayNumber, BODY_SP, f),
            width(words.notANumber, BODY_SP, f), width(out, BODY_SP, f),
            width("✓ $longest" + (unit?.let { " $it" } ?: ""), TITLE_SP, f),
        ).max()
    }

    /** Text one line wide: 0.66 em per code point, 1 em for wide ones. */
    private fun width(s: String, sp: Double, f: Double): Double {
        var em = 0.0
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            em += if (cp >= 0x1100) WIDE else NARROW
            i += Character.charCount(cp)
        }
        return em * sp * f
    }

    /** Constants. */
    public companion object {
        /** A trend's width, dp. */
        public const val TREND_WIDTH: Double = 240.0

        /** A trend's height, dp. */
        public const val TREND_HEIGHT: Double = 56.0

        /** A field's buttons: the toolkit's 64 dp button, 104 dp wide, 12 dp from the text and from each other. */
        public const val BUTTON_HEIGHT: Double = 64.0

        /** A field button's width, dp. */
        public const val BUTTON_WIDTH: Double = 104.0

        /** The gap between a field's text and its buttons, and between the buttons, dp. */
        public const val BUTTON_GAP: Double = 12.0

        internal const val CAPTION_SP = 14.0
        internal const val BODY_SP = 17.0
        internal const val TITLE_SP = 22.0
        private const val CAPTION_LINE = 20.0
        private const val BODY_LINE = 25.0
        private const val TITLE_LINE = 28.0
        // Wider than the core estimate's 0.6 em: a field's text must never be cut off, and mixed-case text in the
        // theme's face runs wider than 0.6 em per letter.
        private const val NARROW = 0.66
        private const val WIDE = 1.0

        internal fun fieldWidth(text: Double, buttons: Int): Double = ceil(text) + buttons * (BUTTON_GAP + BUTTON_WIDTH)

        internal fun voiceHeight(f: Double): Double = max(BUTTON_HEIGHT, max(2 * CAPTION_LINE * f, (CAPTION_LINE + BODY_LINE) * f + 2.0))

        internal fun numberHeight(f: Double): Double = max(BUTTON_HEIGHT, (CAPTION_LINE + TITLE_LINE) * f)
    }
}
