// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.datamesh.xr.toolkit.commands.CommandBar
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.theme.AdditiveColors
import com.datamesh.xr.toolkit.theme.AdditiveShapes
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.buttonLook

/*
 * The Additive preset's card surface (Modifier.glass, always the Additive colours) and the fixed command dock (Dock and
 * DockButton, which follow LocalXrTheme). For a card surface that follows the current theme use Modifier.xrGlass.
 */

/**
 * The Additive card surface: a near-black [color] fill and a 1.5 dp luminous edge, brighter at the top (white 34 % to
 * 16 % to 6 %). On an optical see-through display the fill is all but transparent; the edge and the text carry the card.
 */
public fun Modifier.glass(color: Color, shape: RoundedCornerShape = AdditiveShapes.Panel): Modifier =
    background(color, shape).border(
        BorderStroke(1.5.dp, Brush.verticalGradient(0f to AdditiveColors.EdgeHighlight, 0.18f to AdditiveColors.Edge, 1f to AdditiveColors.EdgeLow)), shape)

/**
 * The dock behind the buttons: the current theme's backplate ([LocalXrTheme]: its `backplate` colour and shape and its
 * luminous edge; radius 28 dp in the Additive preset), 8 dp padding and gap, [width] wide. TalkBack visits its buttons
 * as one group.
 */
@Composable
public fun Dock(width: Dp, content: @Composable RowScope.() -> Unit) {
    val theme = LocalXrTheme.current
    Row(
        Modifier.width(width).xrGlass(theme.colors.backplate, theme.shapes.backplate, theme.colors, theme.shapes.edgeWidth)
            .semantics { isTraversalGroup = true }
            .padding(CommandBar.Padding.dp),
        horizontalArrangement = Arrangement.spacedBy(CommandBar.Gap.dp, Alignment.CenterHorizontally),
        content = content,
    )
}

/** Every dock label: 14 sp semibold, 18 sp lines, centred, whether it takes one line or two. */
public val DockLabel: TextStyle = TextStyle(
    fontSize = CommandBar.LabelSp.sp, lineHeight = CommandBar.LabelLineHeight.sp, fontWeight = FontWeight.SemiBold,
    textAlign = TextAlign.Center,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

/**
 * One dock button, [width] x [height], [icon] (24 dp) above [label], drawn in the current theme ([LocalXrTheme]): the
 * theme's button shape and [buttonLook] for [style]. In the Additive preset (the default) it is radius 22 dp with no
 * light fill (a bright block glares on an additive display and its dark text reads as a hole): the main action (FILLED)
 * is an accent outline over a 16 % accent tint with accent text; TONAL is a white 16 % hairline over a 6 % fill; TEXT is
 * an outline only; DANGER is a red outline. When [heard] (just said) it shows a 2 dp inner outline in the theme's
 * `textHi`, the theme's pressed fill and a glow ring in its `nearGlow`. With keyboard, D-pad or touchpad focus it shows
 * the same heard look with the ring in the full accent; Enter or the D-pad centre clicks it. Disabled at the theme's
 * disabled opacity (38 % in the presets). The label (a voice command) is never cut: it wraps to a second line if it must. TalkBack reads it
 * as a button named by [label] (disabled when not [enabled]); the button inside the glow ring is never smaller than
 * [XrTargetSize.Minimum].
 */
@Composable
public fun DockButton(
    label: String,
    icon: ImageVector?,
    style: CommandStyle,
    enabled: Boolean,
    heard: Boolean,
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
): Unit = DockButtonFace(label, icon, style, enabled, heard, width, height, onClick, focusedState = false)

/** [DockButton]'s drawing; [focusedState] (a FOCUS state from the caller) draws as the button's own focus. */
@Composable
internal fun DockButtonFace(
    label: String,
    icon: ImageVector?,
    style: CommandStyle,
    enabled: Boolean,
    heard: Boolean,
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
    focusedState: Boolean,
) {
    val theme = LocalXrTheme.current
    val colors = theme.colors
    val look = theme.buttonLook(style)
    val a = if (enabled) 1f else theme.button.disabledAlpha
    val ring = theme.button.ring
    val min = XrTargetSize.Minimum + ring * 2
    val interaction = remember { MutableInteractionSource() }
    val focused = focusedOf(interaction, enabled, focusedState)
    val lit = heard || focused
    Box(Modifier.width(width.coerceAtLeast(min)).height(height.coerceAtLeast(min))
        .then(if (lit) Modifier.border(ring, if (focused) colors.accent else colors.nearGlow, theme.shapes.buttonRing) else Modifier)
        .padding(ring)) {
        Button(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interaction,
            shape = theme.shapes.button,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (lit) colors.pressedFill else look.fill, contentColor = look.content,
                disabledContainerColor = look.fill.copy(alpha = look.fill.alpha * a), disabledContentColor = look.content.copy(alpha = a),
            ),
            border = if (lit) BorderStroke(2.dp, colors.textHi) else BorderStroke(look.edgeWidth.dp, look.edge.copy(alpha = look.edge.alpha * a)),
            contentPadding = PaddingValues(horizontal = (CommandBar.LabelInset.dp - ring).coerceAtLeast(0.dp), vertical = 0.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(24.dp)) }
                // One explicit style (not merged with the button's), so a wrapped label has the same size and weight.
                Text(label, style = DockLabel, maxLines = 2, softWrap = true)
            }
        }
    }
}

/**
 * [DockButton] driven by an [InteractionState]: disabled when [state] is, and drawn heard (the inner outline, pressed
 * fill and glow ring) while [state] is heard or hovered. Hovered by
 * [com.datamesh.xr.toolkit.interaction.InteractorKind.FOCUS] (see [xrFocusState]) it draws as the button's own focus,
 * the ring in the accent. The button's own input focus shows without a state.
 */
@Composable
public fun DockButton(
    label: String,
    icon: ImageVector?,
    style: CommandStyle,
    state: InteractionState,
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
): Unit = DockButtonFace(label, icon, style, enabled = !state.disabled, heard = state.heard || state.hovered, width = width,
    height = height, onClick = onClick, focusedState = state.focused())

/**
 * The Additive preset's dock look for each [CommandStyle], the same as `XrThemes.Additive.buttonLook(style)`.
 * [DockButton] now follows the current theme through [buttonLook]; this stays for code that draws its own dock in the
 * Additive colours.
 *
 * @property fill the face colour.
 * @property edge the outline colour.
 * @property edgeWidth the outline width, dp.
 * @property content the icon and label colour.
 */
public data class DockLook(val fill: Color, val edge: Color, val edgeWidth: Float, val content: Color) {
    /** Constants and the look per style. */
    public companion object {
        /** The opacity of a disabled dock button. */
        public const val DISABLED: Float = 0.38f

        /** Room kept around each button for the "heard" glow ring, dp. */
        public const val RING: Float = 3f

        /** The look of a [style] button. */
        public fun of(style: CommandStyle): DockLook = when (style) {
            CommandStyle.FILLED -> DockLook(AdditiveColors.Accent.copy(alpha = 0.16f), AdditiveColors.Accent, 1.5f, AdditiveColors.Accent)
            CommandStyle.TONAL -> DockLook(Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.16f), 1f, AdditiveColors.Text)
            CommandStyle.TEXT -> DockLook(Color.Transparent, Color.White.copy(alpha = 0.16f), 1f, AdditiveColors.Meta)
            CommandStyle.DANGER -> DockLook(AdditiveColors.Fail.copy(alpha = 0.12f), AdditiveColors.Fail, 1.5f, AdditiveColors.Fail)
        }
    }
}
