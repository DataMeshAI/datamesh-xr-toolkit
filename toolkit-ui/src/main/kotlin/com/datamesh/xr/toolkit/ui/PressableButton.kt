// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.theme.buttonLook

/*
 * Adapted from MRTK3's PressableButton: a square button, icon above label, that shows a fingertip's approach (a
 * proximity glow growing to a full ring) and its press (the face sinks: scaled down by the theme's press depth,
 * darkened, with an inner shadow at the top). Sinking and glow are drawn (graphicsLayer / drawBehind), never laid out,
 * so the button's rectangle stays exactly where HandMenuLayout says it is.
 */

/**
 * One [command] as a [size] x [size] pressable button. [visual] comes from the poke state machine; the button is also
 * clickable with the system pointer (gaze and pinch, touch), which presses it too. Disabled: the theme's alpha, no
 * glow, not clickable. [XrCommand.heard]: the accent ring and a light inner outline (as on the dock). With keyboard,
 * D-pad or touchpad focus it shows the hovered look and a full accent outline; Enter or the D-pad centre clicks it.
 *
 * Accessibility: TalkBack reads it as a button named by its label, and as disabled when the command is. [size] is
 * never less than [XrTargetSize.Minimum].
 */
@Composable
public fun PressableButton(
    command: XrCommand,
    visual: PressVisual,
    modifier: Modifier = Modifier,
    size: Dp = LocalXrTheme.current.button.size,
): Unit = ButtonFace(command, visual, modifier.size(size.coerceAtLeast(XrTargetSize.Minimum)), vertical = true)

/**
 * [PressableButton] driven by an [InteractionState]: [state] is drawn as [InteractionState.toPressVisual]. A disabled
 * [state] disables the button, and [InteractionState.heard] shows the heard ring, as [XrCommand.enabled] and
 * [XrCommand.heard] do (either one is enough). A state hovered by
 * [com.datamesh.xr.toolkit.interaction.InteractorKind.FOCUS] (see [xrFocusState]) shows the focus outline, as the
 * button's own focus does.
 */
@Composable
public fun PressableButton(
    command: XrCommand,
    state: InteractionState,
    modifier: Modifier = Modifier,
    size: Dp = LocalXrTheme.current.button.size,
): Unit = ButtonFace(command.withState(state), state.toPressVisual(), modifier.size(size.coerceAtLeast(XrTargetSize.Minimum)),
    vertical = true, focusedState = state.focused())

/**
 * The shared face of [PressableButton] and the dialog's action buttons: [vertical] puts the icon above the label,
 * otherwise beside it. [modifier] sets the size. Semantics come from `clickable` (role Button, disabled state) merged
 * with the label text; the icon is decorative. Input focus (its own, or [focusedState]) draws the hovered look and the
 * focus outline.
 */
@Composable
internal fun ButtonFace(command: XrCommand, visual: PressVisual, modifier: Modifier, vertical: Boolean, focusedState: Boolean = false) {
    val theme = LocalXrTheme.current
    val colors = theme.colors
    val look = theme.buttonLook(command.style)
    val interaction = remember { MutableInteractionSource() }
    val touched by interaction.collectIsPressedAsState()
    val focused = focusedOf(interaction, command.enabled, focusedState)
    val v = when {
        !command.enabled -> PressVisual.IDLE
        touched -> PressVisual(PressPhase.PRESSED, 1f, 1f)
        else -> visual.withFocus(focused)
    }
    val proximity = if (v.phase == PressPhase.IDLE) 0f else v.proximity.coerceIn(0f, 1f).let { if (v.phase == PressPhase.PRESSED) 1f else it }
    val depth = if (v.phase == PressPhase.PRESSED) v.depth.coerceIn(0f, 1f) else 0f
    val ring = theme.button.ring
    val faceShape = theme.shapes.button
    val ringShape = theme.shapes.buttonRing

    Box(
        modifier
            .graphicsLayer { alpha = if (command.enabled) 1f else theme.button.disabledAlpha }
            .clickable(interaction, indication = null, enabled = command.enabled, role = Role.Button, onClick = command.onClick)
            // Proximity glow: a soft halo, then a ring that thickens as the fingertip nears.
            .drawBehind {
                if (proximity > 0f) {
                    val r = ringShape.topStart.toPx(size, this)
                    drawRoundRect(colors.nearGlow.copy(alpha = colors.nearGlow.alpha * 0.35f * proximity), cornerRadius = CornerRadius(r))
                    val w = ring.toPx() * (0.4f + 0.6f * proximity)
                    drawRoundRect(colors.nearGlow.copy(alpha = colors.nearGlow.alpha * proximity),
                        topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w),
                        cornerRadius = CornerRadius(r - w / 2), style = Stroke(w))
                }
            }
            .then(if (command.heard) Modifier.border(ring, colors.accent.copy(alpha = 0.35f), ringShape) else Modifier)
            .focusRing(focused, colors.accent, ring, ringShape.topStart)
            .padding(ring),
    ) {
        val sink = if (theme.button.pressDepth > 0.dp) 1f - depth * (theme.button.pressDepth / theme.button.size) * 1f else 1f
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { scaleX = sink; scaleY = sink }
                .clip(faceShape)
                .drawWithContent {
                    drawRect(look.fill)
                    // Proximity light on the face (after MRTK3's fingertip gradient), centred: the tip's exact spot is not known.
                    // It fades as the face sinks, so a pressed face reads darker than a hovered one.
                    if (proximity > 0f && depth < 1f) drawRect(Brush.radialGradient(
                        listOf(colors.nearGlow.copy(alpha = 0.22f * proximity * (1f - depth)), Color.Transparent),
                        center = center, radius = size.minDimension * 0.75f))
                    if (depth > 0f) {
                        drawRect(colors.pressedFill.copy(alpha = colors.pressedFill.alpha * depth))
                        // Inner shadow along the top edge: the face is below the rim.
                        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f * depth), Color.Transparent),
                            startY = 0f, endY = 12.dp.toPx()))
                    }
                    drawContent()
                }
                .border(
                    if (command.heard) 2.dp else look.edgeWidth.dp,
                    if (command.heard) colors.textHi else if (proximity > 0f) lerpColor(look.edge, colors.nearGlow, proximity) else look.edge,
                    faceShape,
                )
                .padding(horizontal = 6.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            val tint = look.content
            val icon: @Composable () -> Unit = {
                command.icon?.let { Icon(it, contentDescription = null, tint = tint, modifier = Modifier.size(theme.button.iconSize)) }
            }
            // The label is a voice command: never shrunk, wrapped to a second line if it must be.
            val label: @Composable () -> Unit = {
                Text(command.label, style = XrType.ButtonLabel, color = tint, maxLines = 2, softWrap = true, overflow = TextOverflow.Ellipsis)
            }
            if (vertical) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) { icon(); label() }
            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { icon(); label() }
        }
    }
}

private fun lerpColor(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t.coerceIn(0f, 1f))
