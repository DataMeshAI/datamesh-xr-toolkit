// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CornerSize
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
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType

/**
 * A scrollable list on the theme's panel: a `LazyColumn` of [content] (usually [XrListItem]s) with a thin scroll
 * indicator at the right edge while it can scroll. Give it a height. Touch and the system pointer scroll it; for voice,
 * see [listScrollCommands].
 */
@Composable
public fun XrList(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    val theme = LocalXrTheme.current
    LazyColumn(
        modifier.xrGlass(theme.colors.panel, theme.shapes.panel, theme.colors, theme.shapes.edgeWidth)
            .drawWithContent {
                drawContent()
                val info = state.layoutInfo
                val total = info.totalItemsCount
                val shown = info.visibleItemsInfo.size
                if (total == 0 || shown >= total) return@drawWithContent
                val inset = 12.dp.toPx(); val w = 3.dp.toPx()
                val track = size.height - 2 * inset
                val len = (track * shown / total).coerceAtLeast(24.dp.toPx())
                val top = inset + (track - len) * state.firstVisibleItemIndex / (total - shown).coerceAtLeast(1)
                drawRoundRect(theme.colors.meta.copy(alpha = 0.6f), Offset(size.width - inset / 2 - w, top.coerceAtMost(inset + track - len)),
                    Size(w, len), CornerRadius(w / 2))
            },
        state = state,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

/**
 * [XrList] with flick scrolling by hand: it scrolls [flick]'s list ([XrFlickState.list]) and draws its overscroll, so
 * a list dragged past an end follows the hand and springs back. Make [flick] with [rememberXrFlick] and feed it the
 * poke or far-pinch drag each frame ([XrFlickState.feed]). Touch and the system pointer scroll it as before.
 */
@Composable
public fun XrList(
    modifier: Modifier = Modifier,
    flick: XrFlickState,
    content: LazyListScope.() -> Unit,
): Unit = XrList(modifier.xrFlickOverscroll(flick), flick.list, content)

/**
 * One row of an [XrList]: optional [icon], [label] and a [supporting] line. The row is one target (at least
 * [XrTargetSize.Minimum] tall) that runs [onClick]; [selected] marks it with an accent bar and a dim accent fill.
 * [visual] (from poke or a far pointer) glows around the row. TalkBack: a button named [label], read as selected.
 */
@Composable
public fun XrListItem(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    icon: ImageVector? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    visual: PressVisual = PressVisual.IDLE,
) {
    val theme = LocalXrTheme.current
    val colors = theme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused = focusedOf(interaction, enabled)
    val v = controlVisual(visual, interaction, enabled, focused = focused)
    val glow = glowOf(v)
    val depth = depthOf(v)
    val look = theme.controlLook(selected)
    Row(
        modifier.fillMaxWidth().heightIn(min = XrTargetSize.Minimum + 8.dp)
            .graphicsLayer { alpha = if (enabled) 1f else theme.button.disabledAlpha }
            .selectable(selected, interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .proximityGlow(glow, colors.nearGlow, theme.button.ring, ItemCorner)
            .focusRing(focused, colors.accent, theme.button.ring, ItemCorner)
            .drawWithContent {
                val r = CornerRadius(12.dp.toPx())
                if (selected) drawRoundRect(look.fill, cornerRadius = r)
                if (depth > 0f) drawRoundRect(colors.pressedFill.copy(alpha = colors.pressedFill.alpha * depth), cornerRadius = r)
                if (selected) drawRoundRect(look.mark, Offset(4.dp.toPx(), size.height * 0.25f), Size(3.dp.toPx(), size.height * 0.5f), CornerRadius(1.5.dp.toPx()))
                drawContent()
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        icon?.let { Icon(it, contentDescription = null, tint = if (selected) colors.accent else colors.meta, modifier = Modifier.size(22.dp)) }
        Column(Modifier.weight(1f)) {
            Text(label, style = XrType.Body, color = if (selected) colors.textHi else colors.text)
            supporting?.let { Text(it, style = XrType.Meta, color = colors.meta) }
        }
    }
}

/**
 * [XrListItem] driven by an [InteractionState]: selected while [InteractionState.toggled], disabled while
 * [InteractionState.disabled], and the glow and press drawn from [InteractionState.toPressVisual].
 */
@Composable
public fun XrListItem(
    label: String,
    state: InteractionState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    icon: ImageVector? = null,
): Unit = XrListItem(label, onClick, modifier, supporting, icon, state.toggled, !state.disabled, state.toPressVisual())

private val ItemCorner = CornerSize(12.dp)
