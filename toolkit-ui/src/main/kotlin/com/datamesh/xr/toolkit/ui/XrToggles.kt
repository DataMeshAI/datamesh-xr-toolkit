// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType

/*
 * Two-state controls. Each is one Compose `toggleable` (so touch, the system pointer and TalkBack work, and TalkBack
 * reads the checked state from the role) and draws a PressVisual from poke or a far pointer with the pressable
 * button's glow. The whole control (glyph AND label) is the target, at least XrTargetSize.Minimum tall.
 *
 * Roles: an on/off control (XrToggleButton, XrSwitch, the near menu's pin) is Role.Switch; a choice that is ticked
 * (XrCheckbox) is Role.Checkbox. There is no tri-state checkbox.
 */

private val RowCorner = CornerSize(12.dp)

/**
 * A toggle button: a [size] x [size] pressable button, [icon] above [label], that stays lit while [checked] (accent
 * edge, dim accent face, a short accent bar at the bottom). [visual] comes from the poke state machine or a far
 * pointer; touch and the system pointer press it too. TalkBack: a switch named [label] (it turns something on or off).
 */
@Composable
public fun XrToggleButton(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    visual: PressVisual = PressVisual.IDLE,
    size: Dp = LocalXrTheme.current.button.size,
) {
    val theme = LocalXrTheme.current
    val colors = theme.colors
    val look = theme.controlLook(checked)
    val interaction = remember { MutableInteractionSource() }
    val focused = focusedOf(interaction, enabled)
    val v = controlVisual(visual, interaction, enabled, focused = focused)
    val glow = glowOf(v)
    val depth = depthOf(v)
    val faceShape = theme.shapes.button
    // The target is at least XrTargetSize.Minimum; a smaller face is drawn centred in it.
    Box(
        modifier.xrMinTargetSize()
            .graphicsLayer { alpha = if (enabled) 1f else theme.button.disabledAlpha }
            .toggleable(checked, interaction, indication = null, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(size)
                .proximityGlow(glow, colors.nearGlow, theme.button.ring, theme.shapes.buttonRing.topStart)
                .focusRing(focused, colors.accent, theme.button.ring, theme.shapes.buttonRing.topStart)
                .padding(theme.button.ring),
        ) {
            val sink = 1f - depth * (theme.button.pressDepth / theme.button.size)
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer { scaleX = sink; scaleY = sink }
                    .clip(faceShape)
                    .drawWithContent {
                        drawRect(look.fill)
                        if (glow > 0f && depth < 1f) drawRect(Brush.radialGradient(
                            listOf(colors.nearGlow.copy(alpha = 0.22f * glow * (1f - depth)), Color.Transparent),
                            center = center, radius = this.size.minDimension * 0.75f))
                        if (depth > 0f) drawRect(colors.pressedFill.copy(alpha = colors.pressedFill.alpha * depth))
                        if (checked) {
                            // The "on" bar: small and bright, never a bright face.
                            val w = this.size.width * 0.32f; val h = 3.dp.toPx()
                            drawRoundRect(look.mark, topLeft = Offset((this.size.width - w) / 2, this.size.height - h - 6.dp.toPx()),
                                size = Size(w, h), cornerRadius = CornerRadius(h / 2))
                        }
                        drawContent()
                    }
                    .border(theme.edge(if (checked) 1.5.dp else 1.dp), glowEdge(if (checked) look.edge else colors.edge, colors.nearGlow, glow), faceShape)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                val tint = if (checked) colors.accent else colors.text
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    icon?.let { Icon(it, contentDescription = null, tint = tint, modifier = Modifier.size(theme.button.iconSize)) }
                    Text(label, style = XrType.ButtonLabel, color = tint, maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/**
 * A checkbox: a 22 dp box (a tick when [checked]) beside [label]. The whole row is the target, at least
 * [XrTargetSize.Minimum] tall; [visual] glows around the row. TalkBack: a checkbox named [label].
 */
@Composable
public fun XrCheckbox(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    visual: PressVisual = PressVisual.IDLE,
) {
    val theme = LocalXrTheme.current
    val look = theme.controlLook(checked)
    ToggleRow(label, checked, onCheckedChange, modifier, enabled, visual, Role.Checkbox, glyphFirst = true) { glow, depth ->
        val shape = RoundedCornerShape(6.dp)
        Box(
            Modifier.size(22.dp).clip(shape)
                .drawWithContent {
                    drawRect(look.fill)
                    if (depth > 0f) drawRect(theme.colors.pressedFill.copy(alpha = theme.colors.pressedFill.alpha * depth))
                    if (checked) {
                        val s = size.width
                        val tick = Path().apply { moveTo(s * 0.24f, s * 0.52f); lineTo(s * 0.43f, s * 0.70f); lineTo(s * 0.77f, s * 0.32f) }
                        drawPath(tick, look.mark, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                    drawContent()
                }
                .border(theme.edge(1.5.dp), glowEdge(look.edge, theme.colors.nearGlow, glow), shape),
        )
    }
}

/**
 * A switch: [label], then a 44 x 26 dp track whose thumb sits right (accent) when [checked]. The whole row is the
 * target, at least [XrTargetSize.Minimum] tall; give it a width and the track goes to the right end. TalkBack: a
 * switch named [label].
 */
@Composable
public fun XrSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    visual: PressVisual = PressVisual.IDLE,
) {
    val theme = LocalXrTheme.current
    val look = theme.controlLook(checked)
    ToggleRow(label, checked, onCheckedChange, modifier, enabled, visual, Role.Switch, glyphFirst = false) { glow, depth ->
        Box(
            Modifier.width(44.dp).height(26.dp).background(look.fill, CircleShape)
                .border(theme.edge(1.5.dp), glowEdge(look.edge, theme.colors.nearGlow, glow), CircleShape)
                .padding(4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            val thumb = if (depth > 0f) 16.dp else 18.dp
            Box(Modifier.offset(x = if (checked) 36.dp - 18.dp else 0.dp, y = 0.dp).size(18.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(thumb).background(look.mark, CircleShape))
            }
        }
    }
}

/**
 * [XrToggleButton] driven by an [InteractionState]: checked while [InteractionState.toggled], disabled while
 * [InteractionState.disabled], and hover and press drawn from [InteractionState.toPressVisual].
 */
@Composable
public fun XrToggleButton(
    label: String,
    state: InteractionState,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    size: Dp = LocalXrTheme.current.button.size,
): Unit = XrToggleButton(label, state.toggled, onCheckedChange, modifier, icon, !state.disabled, state.toPressVisual(), size)

/**
 * [XrCheckbox] driven by an [InteractionState]: ticked while [InteractionState.toggled], disabled while
 * [InteractionState.disabled], and the glow drawn from [InteractionState.toPressVisual].
 */
@Composable
public fun XrCheckbox(
    label: String,
    state: InteractionState,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
): Unit = XrCheckbox(label, state.toggled, onCheckedChange, modifier, !state.disabled, state.toPressVisual())

/**
 * [XrSwitch] driven by an [InteractionState]: on while [InteractionState.toggled], disabled while
 * [InteractionState.disabled], and the glow drawn from [InteractionState.toPressVisual].
 */
@Composable
public fun XrSwitch(
    label: String,
    state: InteractionState,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
): Unit = XrSwitch(label, state.toggled, onCheckedChange, modifier, !state.disabled, state.toPressVisual())

/** The shared row of [XrCheckbox] and [XrSwitch]: one toggleable target, the glyph and the label, the glow around it. */
@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    visual: PressVisual,
    role: Role,
    glyphFirst: Boolean,
    glyph: @Composable (glow: Float, depth: Float) -> Unit,
) {
    val theme = LocalXrTheme.current
    val interaction = remember { MutableInteractionSource() }
    val focused = focusedOf(interaction, enabled)
    val v = controlVisual(visual, interaction, enabled, focused = focused)
    val glow = glowOf(v)
    Row(
        modifier.xrMinTargetSize()
            .graphicsLayer { alpha = if (enabled) 1f else theme.button.disabledAlpha }
            .toggleable(checked, interaction, indication = null, enabled = enabled, role = role, onValueChange = onCheckedChange)
            .proximityGlow(glow, theme.colors.nearGlow, theme.button.ring, RowCorner)
            .focusRing(focused, theme.colors.accent, theme.button.ring, RowCorner)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (glyphFirst) Arrangement.spacedBy(12.dp) else Arrangement.SpaceBetween,
    ) {
        if (glyphFirst) glyph(glow, depthOf(v))
        // The label is the voice phrase's subject: never shrunk, wrapped instead.
        Text(label, style = XrType.Body, color = theme.controlLook(checked).content,
            modifier = if (glyphFirst) Modifier else Modifier.weight(1f, fill = false).padding(end = 16.dp))
        if (!glyphFirst) glyph(glow, depthOf(v))
    }
}
