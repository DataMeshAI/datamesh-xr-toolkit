// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandBar
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.interaction.HoldToConfirm
import com.datamesh.xr.toolkit.spec.XrUiButton
import com.datamesh.xr.toolkit.spec.XrUiCard
import com.datamesh.xr.toolkit.spec.XrUiColumn
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDivider
import com.datamesh.xr.toolkit.spec.XrUiHint
import com.datamesh.xr.toolkit.spec.XrUiIcon
import com.datamesh.xr.toolkit.spec.XrUiKitNode
import com.datamesh.xr.toolkit.spec.XrUiLevel
import com.datamesh.xr.toolkit.spec.XrUiList
import com.datamesh.xr.toolkit.spec.XrUiNode
import com.datamesh.xr.toolkit.spec.XrUiRow
import com.datamesh.xr.toolkit.spec.XrUiSlot
import com.datamesh.xr.toolkit.spec.XrUiStatus
import com.datamesh.xr.toolkit.spec.XrUiText
import com.datamesh.xr.toolkit.spec.XrUiTextRole
import com.datamesh.xr.toolkit.spec.XrUiToggle
import com.datamesh.xr.toolkit.spec.XrUiValue
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrColors
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.DockButton
import com.datamesh.xr.toolkit.ui.XrSlate
import com.datamesh.xr.toolkit.ui.XrSwitch
import com.datamesh.xr.toolkit.ui.feedback.XrSayItHint

/*
 * The renderer: a fixed table from node type to toolkit-ui component (card: XrSlate, button: DockButton, toggle:
 * XrSwitch, hint: XrSayItHint, text: the theme's text styles). Nothing is loaded or looked up by name, and text is
 * always plain. A node the table does not have (a kit node) shows its fallback; the host has refused any description
 * with such a node that has none.
 */

/**
 * Draws [host]'s current view: every card, in document order, one above the other, each as wide as [modifier] allows
 * (give it a width, for example 420 dp). Draws nothing while no view is shown. For one slot at a time (each in its
 * own panel), use the overload that takes a slot.
 */
@Composable
public fun XrUiHostContent(host: XrUiHost, modifier: Modifier = Modifier): Unit = Cards(host, null, modifier)

/**
 * Draws the cards of [host]'s current view that go in [slot], for an app that puts each slot in its own place (a
 * panel below the line of sight for [XrUiSlot.BELOW], the hand menu's panel for [XrUiSlot.HAND], and so on; see
 * docs/render.md). Draws nothing when the view has no card there ([XrUiHost.slots]).
 */
@Composable
public fun XrUiHostContent(host: XrUiHost, slot: XrUiSlot, modifier: Modifier = Modifier): Unit = Cards(host, slot, modifier)

@Composable
private fun Cards(host: XrUiHost, slot: XrUiSlot?, modifier: Modifier) {
    val view = host.current ?: return
    val cards = view.cards.filter { slot == null || it.slot == slot }
    if (cards.isEmpty()) return
    // A new view starts fresh: no hold, focus or scroll carries over from the last one.
    key(view) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            for (card in cards) {
                XrSlate(Modifier.fillMaxWidth().semantics { isTraversalGroup = true }) {
                    for (child in card.children) Node(host, child, Modifier)
                }
            }
        }
    }
}

@Composable
private fun Node(host: XrUiHost, node: XrUiNode, modifier: Modifier) {
    when (node) {
        is XrUiText -> TextNode(host, node, modifier)
        is XrUiValue -> ValueNode(host, node, modifier)
        is XrUiStatus -> StatusNode(host, node, modifier)
        is XrUiIcon -> IconNode(node, modifier)
        is XrUiButton -> ButtonNode(host, node, modifier)
        is XrUiToggle -> ToggleNode(host, node, modifier)
        is XrUiList -> Column(modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) { for (item in node.children) Node(host, item, Modifier) }
        is XrUiHint -> XrSayItHint(resolved(host, node.text), modifier)
        is XrUiDivider -> Box(modifier.fillMaxWidth().height(1.dp).background(LocalXrTheme.current.colors.hairline))
        is XrUiRow -> Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            var prev: XrUiNode? = null
            for (child in node.children) {
                // Controls share the row's width evenly; other nodes take what they need. Neighbours that both hold
                // a control are 12 dp apart (the layout estimate's target gap, which V-TGT-002 checks), others 8 dp.
                val shown = (if (child is XrUiKitNode) child.fallback else child) ?: continue
                val control = shown is XrUiButton || shown is XrUiToggle
                if (prev != null) Spacer(Modifier.width(if (holdsTarget(shown) && holdsTarget(prev)) 12.dp else 8.dp))
                Node(host, child, if (control) Modifier.weight(1f) else Modifier)
                prev = shown
            }
        }
        is XrUiColumn -> Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) { for (child in node.children) Node(host, child, Modifier) }
        is XrUiKitNode -> node.fallback?.let { Node(host, it, modifier) }
        // Cards do not nest (the parser refuses it); draw the content if one ever does.
        is XrUiCard -> Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) { for (child in node.children) Node(host, child, Modifier) }
    }
}

@Composable
private fun TextNode(host: XrUiHost, node: XrUiText, modifier: Modifier) {
    val colors = LocalXrTheme.current.colors
    val text = resolved(host, node.text)
    when (node.role) {
        XrUiTextRole.TITLE -> Text(text, modifier.semantics { heading() }, style = XrType.Title, color = colors.textHi)
        XrUiTextRole.BODY -> Text(text, modifier, style = XrType.Body, color = colors.text)
        XrUiTextRole.CAPTION -> Text(text, modifier, style = XrType.Meta, color = colors.meta)
    }
}

@Composable
private fun ValueNode(host: XrUiHost, node: XrUiValue, modifier: Modifier) {
    val colors = LocalXrTheme.current.colors
    val datum by host.data.observe(node.dataId).collectAsState()
    val d = datum
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(node.label, style = XrType.Meta, color = colors.meta)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (d != null && d.level != XrUiLevel.NORMAL) LevelMark(d.level, 12.dp)
            Text(d?.text ?: MISSING, style = XrType.Title, color = if (d == null) colors.faint else levelColor(d.level, colors, colors.textHi))
            if (d != null && node.unit != null) Text(node.unit!!, style = XrType.Body, color = colors.meta)
        }
    }
}

@Composable
private fun StatusNode(host: XrUiHost, node: XrUiStatus, modifier: Modifier) {
    val colors = LocalXrTheme.current.colors
    Row(modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LevelMark(node.level, 12.dp)
        Text(resolved(host, node.text), style = XrType.Body, color = if (node.level == XrUiLevel.NORMAL) colors.text else colors.textHi)
    }
}

@Composable
private fun IconNode(node: XrUiIcon, modifier: Modifier) {
    val glyph = XrUiGlyphs.of(node.name) ?: return
    Icon(glyph, contentDescription = node.label, tint = LocalXrTheme.current.colors.meta, modifier = modifier.size(24.dp))
}

@Composable
private fun ButtonNode(host: XrUiHost, node: XrUiButton, modifier: Modifier) {
    val confirm = host.confirmationOf(node)
    val icon = node.icon?.let(XrUiGlyphs::of)
    val heard = host.heard == node.label
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = if (constraints.hasBoundedWidth) maxWidth else CommandBar.buttonWidth().dp
        val lines = if (CommandBar.em(node.label) * CommandBar.LabelSp * 1.04f <= width.value - 2 * CommandBar.LabelInset) 1 else 2
        val height = (CommandBar.ButtonHeight + (lines - 1) * CommandBar.LabelLineHeight).dp
        if (confirm == null || confirm == XrUiConfirm.NONE) {
            DockButton(node.label, icon, CommandStyle.TONAL, enabled = confirm != null, heard = heard, width = width, height = height) { host.tap(node) }
        } else {
            // Room for the hold bar under an icon and its label.
            HoldButton(host, node, icon, heard, width, if (icon != null) height + 12.dp else height)
        }
    }
}

/**
 * A button for an action that needs a confirmation: it runs only after being held for [HoldToConfirm]'s time, once per
 * press, with a bar along its bottom that fills while held (always drawn, so the button reads as hold to confirm). A
 * pointer that moves off the button or past the touch slop cancels the hold until it is lifted. A click, a key or a
 * voice phrase does nothing.
 */
@Composable
private fun HoldButton(host: XrUiHost, node: XrUiButton, icon: androidx.compose.ui.graphics.vector.ImageVector?, heard: Boolean, width: Dp, height: Dp) {
    val theme = LocalXrTheme.current
    var pressed by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    val hold = remember { HoldToConfirm() }
    LaunchedEffect(pressed) {
        if (!pressed) { hold.reset(); progress = 0f; return@LaunchedEffect }
        while (true) withFrameMillis { t ->
            val s = hold.update(pressed = true, timeMs = t)
            progress = s.progress
            if (s.fired) host.held(node)
        }
    }
    Box(
        Modifier
            // Watches the press without taking it, so the button below still draws it.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val first = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.pressed } ?: continue
                        val start = first.position
                        pressed = true
                        // Held while the pointer stays down where it went down. Moving off the button or past the touch
                        // slop (a drag, a scroll of the list it is in) cancels the hold until the pointer is lifted.
                        while (true) {
                            val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == first.id }
                            if (c == null || !c.pressed) break
                            val p = c.position
                            val off = p.x < 0f || p.y < 0f || p.x > size.width || p.y > size.height
                            if (off || (p - start).getDistance() > viewConfiguration.touchSlop) pressed = false
                        }
                        pressed = false
                    }
                }
            }
            .drawWithContent {
                drawContent()
                val inset = (theme.button.ring + 18.dp).toPx()
                val h = 3.dp.toPx()
                val y = size.height - theme.button.ring.toPx() - 7.dp.toPx() - h
                val w = size.width - 2 * inset
                if (w <= 0f) return@drawWithContent
                val r = CornerRadius(h / 2)
                drawRoundRect(theme.colors.meta.copy(alpha = 0.35f), Offset(inset, y), Size(w, h), r)
                if (progress > 0f) drawRoundRect(theme.colors.accent, Offset(inset, y), Size(w * progress, h), r)
            },
    ) {
        DockButton(node.label, icon, CommandStyle.TONAL, enabled = true, heard = heard, width = width, height = height) { }
    }
}

@Composable
private fun ToggleNode(host: XrUiHost, node: XrUiToggle, modifier: Modifier) {
    val bound = node.dataId?.let { host.data.observe(it).collectAsState().value?.on }
    val on = if (node.dataId != null) bound ?: false else host.isOn(node)
    XrSwitch(node.label, on, { host.setToggle(node, it) }, modifier.fillMaxWidth(), enabled = host.usable(node))
}

/** A level's marker: a circle (normal), a triangle (warning) or a diamond (alarm), so colour is not the only cue. */
@Composable
private fun LevelMark(level: XrUiLevel, size: Dp) {
    val colors = LocalXrTheme.current.colors
    val color = levelColor(level, colors, colors.pass)
    Canvas(Modifier.padding(horizontal = 2.dp).size(size)) {
        val w = this.size.width
        when (level) {
            XrUiLevel.NORMAL -> drawCircle(color)
            XrUiLevel.WARNING -> drawPath(Path().apply { moveTo(w / 2, 0f); lineTo(w, w); lineTo(0f, w); close() }, color)
            XrUiLevel.ALARM -> drawPath(Path().apply { moveTo(w / 2, 0f); lineTo(w, w / 2); lineTo(w / 2, w); lineTo(0f, w / 2); close() }, color)
        }
    }
}

private fun levelColor(level: XrUiLevel, colors: XrColors, normal: Color): Color = when (level) {
    XrUiLevel.NORMAL -> normal
    XrUiLevel.WARNING -> colors.warn
    XrUiLevel.ALARM -> colors.fail
}

/** [text] with each `{data:<id>}` replaced by the value's text, or a dash while it has none. Redraws as values change. */
@Composable
private fun resolved(host: XrUiHost, text: String): String {
    val ids = remember(text) { XrUiPlaceholders.ids(text) }
    if (ids.isEmpty()) return text
    val values = ids.map { host.data.observe(it).collectAsState().value }
    return XrUiPlaceholders.fill(text) { id -> values[ids.indexOf(id)]?.text }
}

/** The text shown for a missing value. */
internal const val MISSING: String = "—"

/** `{data:<id>}` placeholders (the parser has checked their syntax). */
internal object XrUiPlaceholders {
    private val placeholder = Regex("""\{data:([^}]+)\}""")

    /** The data IDs in [text], in order, without repeats. */
    fun ids(text: String): List<String> = placeholder.findAll(text).map { it.groupValues[1] }.distinct().toList()

    /** [text] with each placeholder replaced by [value] of its ID, or [MISSING] when that is null. */
    fun fill(text: String, value: (String) -> String?): String = placeholder.replace(text) { m -> value(m.groupValues[1]) ?: MISSING }
}

/** Whether [n] is a control or holds one (the layout estimate's rule for the gap between two neighbours). */
private fun holdsTarget(n: XrUiNode): Boolean = when (n) {
    is XrUiButton, is XrUiToggle -> true
    is XrUiKitNode -> n.fallback?.let(::holdsTarget) == true
    else -> n.children.any(::holdsTarget)
}
