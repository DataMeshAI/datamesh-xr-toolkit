// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * A size in dp from the layout estimate.
 *
 * @property width the width, dp.
 * @property height the height, dp.
 */
public class XrUiSizeDp(public val width: Double, public val height: Double) {
    override fun equals(other: Any?): Boolean = other is XrUiSizeDp && other.width == width && other.height == height

    override fun hashCode(): Int = width.hashCode() * 31 + height.hashCode()

    override fun toString(): String = "${XrUiMetrics.fmt(width)} x ${XrUiMetrics.fmt(height)} dp"
}

/**
 * The layout estimate (docs/spec/validation.md, "Layout estimate"): a pure function from a node to its size, with a
 * fixed formula per node type. It needs no rendering and no device. It is a contract in both directions: a renderer
 * draws each node no larger than its estimate, and its text, targets and the gaps between targets no smaller than the
 * estimate's sizes. The validator turns the sizes into angles; a dp is an angle on Android XR ([DEG_PER_DP]).
 */
public object XrUiLayout {
    /** Degrees one dp covers: 0.868 mm at 1 m. */
    @JvmField
    public val DEG_PER_DP: Double = XrUiMetrics.DEG_PER_DP

    /**
     * The estimated size of [node], with text scaled by [fontScale]. A kit node is the size of its fallback, or, when
     * [installedKits] holds its kit, a nominal 320 x 160 dp; a kit node shown as neither has no size.
     */
    @JvmStatic
    @JvmOverloads
    public fun sizeDp(node: XrUiNode, fontScale: Double = 1.0, installedKits: Set<String> = emptySet()): XrUiSizeDp {
        require(fontScale > 0.0) { "fontScale must be positive" }
        return Estimator(fontScale, installedKits).size(node)
    }
}

/** The formulas of the layout estimate. [installedKits] holds kit names. */
internal class Estimator(private val fontScale: Double, private val installedKits: Set<String>) {
    private fun em(sp: Double) = sp * fontScale

    /** The node that shows for [node]: itself, or its fallback when it is a kit node whose kit is not installed. */
    fun shown(node: XrUiNode): XrUiNode? =
        if (node is XrUiKitNode && (node.kit == null || node.kit !in installedKits)) node.fallback else node

    fun size(node: XrUiNode): XrUiSizeDp = when (node) {
        is XrUiCard -> {
            val c = stack(node.children, XrUiMetrics.CARD_GAP)
            XrUiSizeDp(max(XrUiMetrics.CARD_MIN_WIDTH, c.width + 2 * XrUiMetrics.CARD_PADDING), c.height + 2 * XrUiMetrics.CARD_PADDING)
        }
        is XrUiColumn -> stack(node.children, XrUiMetrics.CARD_GAP)
        is XrUiRow -> {
            var w = 0.0
            var h = 0.0
            var prev: XrUiNode? = null
            for (child in node.children) {
                val s = shown(child) ?: continue
                val z = size(s)
                if (prev != null) w += gap(prev, s, XrUiMetrics.CARD_GAP)
                w += z.width
                h = max(h, z.height)
                prev = s
            }
            XrUiSizeDp(w, h)
        }
        is XrUiList -> {
            val s = stack(node.children, XrUiMetrics.LIST_GAP, listGaps = true)
            XrUiSizeDp(s.width, min(s.height, XrUiMetrics.LIST_MAX_HEIGHT))
        }
        is XrUiText -> text(node.text, roleSp(node.role), XrUiMetrics.WRAP_WIDTH)
        is XrUiValue -> {
            val line = node.label + "  " + "x".repeat(XrUiMetrics.PLACEHOLDER_CHARS) + " " + (node.unit ?: "")
            text(line, XrUiMetrics.BODY_SP, XrUiMetrics.WRAP_WIDTH)
        }
        is XrUiStatus -> {
            val t = text(node.text, XrUiMetrics.BODY_SP, XrUiMetrics.WRAP_WIDTH - XrUiMetrics.DOT - XrUiMetrics.INLINE_GAP)
            XrUiSizeDp(XrUiMetrics.DOT + XrUiMetrics.INLINE_GAP + t.width, max(XrUiMetrics.DOT, t.height))
        }
        is XrUiHint -> {
            val t = text(node.text, XrUiMetrics.CAPTION_SP, XrUiMetrics.WRAP_WIDTH - XrUiMetrics.HINT_GLYPH - XrUiMetrics.HINT_GAP)
            XrUiSizeDp(XrUiMetrics.HINT_GLYPH + XrUiMetrics.HINT_GAP + t.width, max(XrUiMetrics.HINT_GLYPH, t.height))
        }
        is XrUiIcon -> XrUiSizeDp(XrUiMetrics.ICON, XrUiMetrics.ICON)
        is XrUiButton -> {
            val icon = if (node.icon != null) XrUiMetrics.ICON + XrUiMetrics.INLINE_GAP else 0.0
            XrUiSizeDp(max(XrUiMetrics.TARGET_HEIGHT, 2 * XrUiMetrics.CARD_PADDING + icon + width(node.label, XrUiMetrics.BODY_SP)), XrUiMetrics.TARGET_HEIGHT)
        }
        is XrUiToggle -> XrUiSizeDp(
            2 * XrUiMetrics.CARD_PADDING + width(node.label, XrUiMetrics.BODY_SP) + XrUiMetrics.TARGET_GAP + XrUiMetrics.SWITCH,
            XrUiMetrics.TARGET_HEIGHT,
        )
        is XrUiDivider -> XrUiSizeDp(0.0, XrUiMetrics.DIVIDER)
        is XrUiKitNode -> {
            val s = shown(node)
            when {
                s === node -> XrUiSizeDp(XrUiMetrics.KIT_WIDTH, XrUiMetrics.KIT_HEIGHT)
                s != null -> size(s)
                else -> XrUiSizeDp(0.0, 0.0)
            }
        }
        else -> XrUiSizeDp(0.0, 0.0)
    }

    /** Children one above the other. */
    private fun stack(children: List<XrUiNode>, spacing: Double, listGaps: Boolean = false): XrUiSizeDp {
        var w = 0.0
        var h = 0.0
        var prev: XrUiNode? = null
        for (child in children) {
            val s = shown(child) ?: continue
            val z = size(s)
            if (prev != null) h += if (listGaps) spacing else gap(prev, s, spacing)
            h += z.height
            w = max(w, z.width)
            prev = s
        }
        return XrUiSizeDp(w, h)
    }

    /** The gap between two siblings: [XrUiMetrics.TARGET_GAP] when both hold targets, else [spacing]. */
    fun gap(a: XrUiNode, b: XrUiNode, spacing: Double): Double =
        if (holdsTarget(a) && holdsTarget(b)) XrUiMetrics.TARGET_GAP else spacing

    fun holdsTarget(n: XrUiNode): Boolean = when (n) {
        is XrUiButton, is XrUiToggle -> true
        is XrUiRow, is XrUiColumn, is XrUiCard -> n.children.any { c -> shown(c)?.let { holdsTarget(it) } == true }
        else -> false
    }

    fun roleSp(role: XrUiTextRole): Double = when (role) {
        XrUiTextRole.TITLE -> XrUiMetrics.TITLE_SP
        XrUiTextRole.BODY -> XrUiMetrics.BODY_SP
        XrUiTextRole.CAPTION -> XrUiMetrics.CAPTION_SP
    }

    /** Text wrapped at [wrap] dp: each paragraph takes ceil(width / (0.9 wrap)) lines, at most [wrap] wide. */
    private fun text(s: String, sp: Double, wrap: Double): XrUiSizeDp {
        var w = 0.0
        var lines = 0
        for (para in s.split('\n')) {
            val pw = width(para, sp)
            w = max(w, min(pw, wrap))
            lines += max(1, ceil(pw / (wrap * XrUiMetrics.WRAP_FILL)).toInt())
        }
        return XrUiSizeDp(w, lines * em(sp) * XrUiMetrics.LINE_HEIGHT)
    }

    /** The width of [s] on one line: 0.6 em per code point, 1 em for wide ones, 8 code points per placeholder. */
    fun width(s: String, sp: Double): Double {
        var units = 0.0
        var i = 0
        while (i < s.length) {
            if (s.startsWith("{data:", i)) {
                val end = s.indexOf('}', i)
                if (end > 0) {
                    units += XrUiMetrics.PLACEHOLDER_CHARS * XrUiMetrics.NARROW
                    i = end + 1
                    continue
                }
            }
            val cp = s.codePointAt(i)
            units += if (wide(cp)) XrUiMetrics.WIDE else XrUiMetrics.NARROW
            i += Character.charCount(cp)
        }
        return units * em(sp)
    }

    private fun wide(cp: Int): Boolean =
        cp in 0x1100..0x115F || cp in 0x2E80..0xA4CF || cp in 0xAC00..0xD7A3 || cp in 0xF900..0xFAFF ||
            cp in 0xFE30..0xFE4F || cp in 0xFF00..0xFF60 || cp in 0xFFE0..0xFFE6 || cp in 0x1F300..0x1FAFF ||
            cp in 0x20000..0x3FFFD
}
