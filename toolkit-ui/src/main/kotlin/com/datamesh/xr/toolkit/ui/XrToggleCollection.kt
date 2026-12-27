// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType

/** How an [XrToggleCollection] lays out its items. */
public enum class XrToggleLayout {
    /** A row of joined segments; the selected one is lit. */
    SEGMENTED,

    /** A column of rows, each with a radio dot before its label. */
    RADIO,
}

/** The selection rule of [XrToggleCollection], pure. */
public object XrToggleSelection {
    /**
     * The selection after [clicked] is activated while [current] is selected: [clicked], or nothing when it was
     * already selected and [allowNone] is set.
     */
    public fun next(current: Int?, clicked: Int, allowNone: Boolean): Int? =
        if (clicked == current) (if (allowNone) null else current) else clicked
}

private val SegmentCorner = CornerSize(12.dp)

/**
 * A group of mutually exclusive choices: [labels] as a segmented row or a radio column ([layout]), [selected] being
 * the chosen index (null: none). Activating an item calls [onSelect] with [XrToggleSelection.next]: with [allowNone],
 * activating the selected item clears the choice.
 *
 * [states] are the items' [InteractionState]s from poke, a far pointer, dwell or voice (for example from an
 * `InteractionRegistry`), by index: hover glows, a press sinks, and a `disabled` state disables that item. The
 * collection decides which item is on; `toggled` in [states] is ignored. Touch and the system pointer work as usual.
 *
 * TalkBack: a selectable group of radio buttons, each named by its visible label and read as selected or not.
 * [itemModifier] is applied to each item (for example `Modifier.xrPokeTarget(...)` to record its bounds).
 */
@Composable
public fun XrToggleCollection(
    labels: List<String>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    layout: XrToggleLayout = XrToggleLayout.SEGMENTED,
    allowNone: Boolean = false,
    icons: List<ImageVector?> = emptyList(),
    states: List<InteractionState> = emptyList(),
    enabled: Boolean = true,
    itemModifier: (Int) -> Modifier = { Modifier },
) {
    val theme = LocalXrTheme.current
    val item: @Composable (Int, Modifier) -> Unit = { i, m ->
        val state = states.getOrElse(i) { InteractionState.IDLE }
        ToggleItem(labels[i], icons.getOrNull(i), i == selected, enabled && !state.disabled, state, layout,
            onClick = { onSelect(XrToggleSelection.next(selected, i, allowNone)) }, modifier = m.then(itemModifier(i)))
    }
    when (layout) {
        XrToggleLayout.SEGMENTED -> Row(
            modifier.selectableGroup().height(IntrinsicSize.Min)
                .xrGlass(theme.colors.panel, theme.shapes.panel, theme.colors, theme.shapes.edgeWidth).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) { labels.indices.forEach { item(it, Modifier.weight(1f).fillMaxHeight()) } }
        XrToggleLayout.RADIO -> Column(modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            labels.indices.forEach { item(it, Modifier) }
        }
    }
}

@Composable
private fun ToggleItem(
    label: String,
    icon: ImageVector?,
    on: Boolean,
    enabled: Boolean,
    state: InteractionState,
    layout: XrToggleLayout,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val theme = LocalXrTheme.current
    val colors = theme.colors
    val look = theme.controlLook(on)
    val interaction = remember { MutableInteractionSource() }
    val focused = focusedOf(interaction, enabled, state.focused())
    val v = controlVisual(state.toPressVisual(), interaction, enabled, focused = focused)
    val glow = glowOf(v)
    val depth = depthOf(v)
    val base = modifier.xrMinTargetSize()
        .graphicsLayer { alpha = if (enabled) 1f else theme.button.disabledAlpha }
        .selectable(on, interaction, indication = null, enabled = enabled, role = Role.RadioButton, onClick = onClick)
        .proximityGlow(glow, colors.nearGlow, theme.button.ring, SegmentCorner)
        .focusRing(focused, colors.accent, theme.button.ring, SegmentCorner)
    when (layout) {
        XrToggleLayout.SEGMENTED -> {
            val shape = RoundedCornerShape(SegmentCorner)
            Box(
                base.drawWithContent {
                    val r = CornerRadius(12.dp.toPx())
                    if (on) drawRoundRect(look.fill, cornerRadius = r)
                    if (depth > 0f) drawRoundRect(colors.pressedFill.copy(alpha = colors.pressedFill.alpha * depth), cornerRadius = r)
                    if (on) {
                        // The "on" bar: small and bright, never a bright face.
                        val w = size.width * 0.3f; val h = 3.dp.toPx()
                        drawRoundRect(look.mark, Offset((size.width - w) / 2, size.height - h - 4.dp.toPx()), Size(w, h), CornerRadius(h / 2))
                    }
                    drawContent()
                }.then(if (on || glow > 0f) Modifier.border(theme.edge(1.dp), glowEdge(look.edge, colors.nearGlow, glow), shape) else Modifier)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    icon?.let { Icon(it, contentDescription = null, tint = if (on) colors.accent else colors.meta, modifier = Modifier.size(20.dp)) }
                    Text(label, style = XrType.Body, color = look.content, textAlign = TextAlign.Center)
                }
            }
        }
        XrToggleLayout.RADIO -> Row(
            base.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(22.dp).background(look.fill, CircleShape)
                    .border(theme.edge(1.5.dp), glowEdge(look.edge, colors.nearGlow, glow), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                val dot = if (depth > 0f) 8.dp else 10.dp
                if (on) Box(Modifier.size(dot).background(look.mark, CircleShape))
                else if (depth > 0f) Box(Modifier.size(dot).background(colors.pressedFill, CircleShape))
            }
            icon?.let { Icon(it, contentDescription = null, tint = if (on) colors.accent else colors.meta, modifier = Modifier.size(20.dp)) }
            Text(label, style = XrType.Body, color = look.content)
        }
    }
}
