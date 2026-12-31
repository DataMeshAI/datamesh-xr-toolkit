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
     * [installedKits] holds its kit, the size [kitSizes] gives it, by default a nominal 320 x 160 dp; a kit node shown
     * as neither has no size.
     */
    @JvmStatic
    @JvmOverloads
    public fun sizeDp(
        node: XrUiNode,
        fontScale: Double = 1.0,
        installedKits: Set<String> = emptySet(),
        kitSizes: XrUiKitSizes? = null,
    ): XrUiSizeDp {
        require(fontScale > 0.0) { "fontScale must be positive" }
        return Estimator(fontScale, installedKits, kitSizes).size(node)
    }

    /**
     * [sizeDp] with the app's registered [actions] (their levels) and [names] (the names it registered for them,
     * `XrAction.name`): a button whose action needs a confirmation (the stronger of its registered level and the
     * button's `confirm` is `confirm` or `hold`) and has a registered name shows that name beside its face, on one line,
     * which makes it wider by the name (at most 200 dp, plus an 8 dp gap). In a row the faces still share the width
     * evenly and the name takes its own width on top, so no face is narrower than without it. The other overload sizes
     * every button as if nothing were registered.
     */
    @JvmStatic
    public fun sizeDp(
        node: XrUiNode,
        fontScale: Double,
        installedKits: Set<String>,
        kitSizes: XrUiKitSizes?,
        actions: Map<String, XrUiConfirm>,
        names: Map<String, String>,
    ): XrUiSizeDp {
        require(fontScale > 0.0) { "fontScale must be positive" }
        return Estimator(fontScale, installedKits, kitSizes, XrUiActionNames.lookup(actions, names)).size(node)
    }
}

/** Which buttons show their action's registered name (docs/spec/validation.md, "Layout estimate"). */
internal object XrUiActionNames {
    /** Nothing registered: no button shows a name. */
    val NONE: (XrUiButton) -> String? = { null }

    fun consequential(registered: XrUiConfirm, described: XrUiConfirm?): Boolean =
        registered != XrUiConfirm.NONE || (described != null && described != XrUiConfirm.NONE)

    fun lookup(actions: Map<String, XrUiConfirm>, names: Map<String, String>): (XrUiButton) -> String? =
        if (names.isEmpty()) NONE else { b ->
            val c = actions[b.actionId]
            if (c != null && consequential(c, b.confirm)) names[b.actionId] else null
        }
}

/**
 * The layout estimate of an installed kit's nodes: a kit whose nodes are smaller (or larger) than the nominal
 * 320 x 160 dp gives their sizes here, so the validator, the slot poses and the probe size its views as it draws them.
 * The kit's renderer must draw each node no larger than the size it gives.
 */
public fun interface XrUiKitSizes {
    /**
     * The size of kit node [node] with text scaled by [fontScale], dp, or null for the nominal 320 x 160 dp. Called only
     * for nodes of installed kits; it must be a pure function of its arguments and safe on any thread.
     */
    public fun sizeDp(node: XrUiKitNode, fontScale: Double): XrUiSizeDp?
}

/** The formulas of the layout estimate. [installedKits] holds kit names; [kitSizes] sizes their nodes. */
internal class Estimator(
    private val fontScale: Double,
    private val installedKits: Set<String>,
    private val kitSizes: XrUiKitSizes? = null,
    private val nameLine: (XrUiButton) -> String? = XrUiActionNames.NONE,
) {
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
            // Controls share the row's width evenly, so each is as wide as the widest; a button's registered name,
            // beside it, takes its own width on top.
            var widest = 0.0
            for (child in node.children) {
                val s = shown(child) ?: continue
                if (isControl(s)) widest = max(widest, controlWidth(s))
            }
            var w = 0.0
            var h = 0.0
            var prev: XrUiNode? = null
            for (child in node.children) {
                val s = shown(child) ?: continue
                val z = size(s)
                if (prev != null) w += gap(prev, s, XrUiMetrics.ROW_GAP)
                w += if (isControl(s)) widest + (if (s is XrUiButton) nameWidth(s) else 0.0) else z.width
                h = max(h, z.height)
                prev = s
            }
            XrUiSizeDp(w, h)
        }
        is XrUiList -> {
            val s = stack(node.children, XrUiMetrics.LIST_GAP, listGaps = true)
            XrUiSizeDp(s.width, min(s.height, XrUiMetrics.LIST_MAX_HEIGHT))
        }
        is XrUiText -> text(node.text, roleSp(node.role), roleLine(node.role), XrUiMetrics.WRAP_WIDTH)
        is XrUiValue -> {
            val label = width(node.label, XrUiMetrics.CAPTION_SP)
            val line = XrUiMetrics.DOT + XrUiMetrics.VALUE_GAP + XrUiMetrics.PLACEHOLDER_CHARS * XrUiMetrics.NARROW * em(XrUiMetrics.TITLE_SP) +
                (if (node.unit != null) XrUiMetrics.VALUE_GAP + width(node.unit!!, XrUiMetrics.BODY_SP) else 0.0)
            XrUiSizeDp(min(max(label, line), XrUiMetrics.WRAP_WIDTH),
                em(XrUiMetrics.CAPTION_LINE) + XrUiMetrics.VALUE_LINE_GAP + em(XrUiMetrics.TITLE_LINE))
        }
        is XrUiStatus -> {
            val inline = XrUiMetrics.DOT + XrUiMetrics.STATUS_GAP
            val t = text(node.text, XrUiMetrics.BODY_SP, XrUiMetrics.BODY_LINE, XrUiMetrics.WRAP_WIDTH - inline)
            XrUiSizeDp(inline + t.width, max(XrUiMetrics.DOT, t.height))
        }
        is XrUiHint -> {
            // A pill of one line: XrSayItHint never wraps (a longer text is cut with an ellipsis).
            val inset = 2 * XrUiMetrics.HINT_INSET_H
            XrUiSizeDp(min(inset + width(node.text, XrUiMetrics.CAPTION_SP), XrUiMetrics.WRAP_WIDTH),
                2 * XrUiMetrics.HINT_INSET_V + em(XrUiMetrics.CAPTION_LINE))
        }
        is XrUiIcon -> XrUiSizeDp(XrUiMetrics.ICON, XrUiMetrics.ICON)
        is XrUiButton -> {
            // A button that needs a confirmation shows its action's registered name beside its face, on one line.
            val face = faceWidth(node)
            val name = nameWidth(node)
            XrUiSizeDp(face + name, if (name > 0.0) max(faceHeight(node), em(XrUiMetrics.CAPTION_LINE)) else faceHeight(node))
        }
        is XrUiToggle -> XrUiSizeDp(
            2 * XrUiMetrics.TOGGLE_INSET + width(node.label, XrUiMetrics.BODY_SP) + XrUiMetrics.TOGGLE_LABEL_GAP + XrUiMetrics.SWITCH,
            max(XrUiMetrics.TOGGLE_HEIGHT, em(XrUiMetrics.BODY_LINE) + 16.0),
        )
        is XrUiDivider -> XrUiSizeDp(0.0, XrUiMetrics.DIVIDER)
        is XrUiKitNode -> {
            val s = shown(node)
            when {
                s === node -> kitSizes?.sizeDp(node, fontScale) ?: XrUiSizeDp(XrUiMetrics.KIT_WIDTH, XrUiMetrics.KIT_HEIGHT)
                s != null -> size(s)
                else -> XrUiSizeDp(0.0, 0.0)
            }
        }
        else -> XrUiSizeDp(0.0, 0.0)
    }

    /**
     * The size of [node]'s target, dp: the smaller side of a button's face (inside its 3 dp ring) or of a switch's
     * row; 0 for other nodes.
     */
    fun targetDp(node: XrUiNode): Double = when (node) {
        is XrUiButton -> min(faceWidth(node), XrUiMetrics.BUTTON_HEIGHT) - 2 * XrUiMetrics.BUTTON_RING
        is XrUiToggle -> size(node).let { min(it.width, it.height) }
        else -> 0.0
    }

    private fun isControl(n: XrUiNode) = n is XrUiButton || n is XrUiToggle

    /** A button's face: its label (and icon) inside its insets, at least as wide as it is tall. */
    fun faceWidth(b: XrUiButton): Double {
        val icon = if (b.icon != null) XrUiMetrics.ICON + XrUiMetrics.ROW_GAP else 0.0
        return max(XrUiMetrics.BUTTON_HEIGHT, 2 * XrUiMetrics.BUTTON_INSET + icon + width(b.label, XrUiMetrics.BODY_SP))
    }

    /** A button's face height: with an icon, a held button is taller by its hold bar. */
    private fun faceHeight(b: XrUiButton): Double = XrUiMetrics.BUTTON_HEIGHT + if (b.icon != null) XrUiMetrics.HOLD_BAR else 0.0

    /**
     * The width a button's registered name takes beside its face, gap included: one line of caption text, at most
     * [XrUiMetrics.NAME_MAX_WIDTH] (a longer name is cut with an ellipsis); 0 for a button that shows none.
     */
    fun nameWidth(b: XrUiButton): Double {
        val name = nameLine(b) ?: return 0.0
        return XrUiMetrics.NAME_GAP + min(width(name, XrUiMetrics.CAPTION_SP), XrUiMetrics.NAME_MAX_WIDTH)
    }

    /** The part of a control that shares a row's width: a button's face, or a switch's whole row. */
    private fun controlWidth(n: XrUiNode): Double = if (n is XrUiButton) faceWidth(n) else size(n).width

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

    private fun roleLine(role: XrUiTextRole): Double = when (role) {
        XrUiTextRole.TITLE -> XrUiMetrics.TITLE_LINE
        XrUiTextRole.BODY -> XrUiMetrics.BODY_LINE
        XrUiTextRole.CAPTION -> XrUiMetrics.CAPTION_LINE
    }

    /** Text wrapped at [wrap] dp: each paragraph takes ceil(width / (0.9 wrap)) lines, at most [wrap] wide. */
    private fun text(s: String, sp: Double, line: Double, wrap: Double): XrUiSizeDp {
        var w = 0.0
        var lines = 0
        for (para in s.split('\n')) {
            val pw = width(para, sp)
            w = max(w, min(pw, wrap))
            lines += max(1, ceil(pw / (wrap * XrUiMetrics.WRAP_FILL)).toInt())
        }
        return XrUiSizeDp(w, lines * em(line))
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
