// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import com.datamesh.xr.toolkit.theme.AdditiveColors
import com.datamesh.xr.toolkit.theme.AdditiveShapes

/*
 * The Additive preset's card surface and the fixed command dock. These always use the Additive preset's colours;
 * for a surface that follows the current theme use Modifier.xrGlass.
 */

/**
 * The Additive card surface: a near-black [color] fill and a 1.5 dp luminous edge, brighter at the top (white 34 % to
 * 16 % to 6 %). On an optical see-through display the fill is all but transparent; the edge and the text carry the card.
 */
public fun Modifier.glass(color: Color, shape: RoundedCornerShape = AdditiveShapes.Panel): Modifier =
    background(color, shape).border(
        BorderStroke(1.5.dp, Brush.verticalGradient(0f to AdditiveColors.EdgeHighlight, 0.18f to AdditiveColors.Edge, 1f to AdditiveColors.EdgeLow)), shape)

/**
 * The dock behind the buttons: the card surface, radius 28 dp, 8 dp padding and gap, [width] wide. TalkBack visits
 * its buttons as one group.
 */
@Composable
public fun Dock(width: Dp, content: @Composable RowScope.() -> Unit): Unit =
    Row(
        Modifier.width(width).glass(AdditiveColors.Dock, AdditiveShapes.Dock).semantics { isTraversalGroup = true }
            .padding(CommandBar.Padding.dp),
        horizontalArrangement = Arrangement.spacedBy(CommandBar.Gap.dp, Alignment.CenterHorizontally),
        content = content,
    )

/** Every dock label: 14 sp semibold, 18 sp lines, centred, whether it takes one line or two. */
public val DockLabel: TextStyle = TextStyle(
    fontSize = CommandBar.LabelSp.sp, lineHeight = CommandBar.LabelLineHeight.sp, fontWeight = FontWeight.SemiBold,
    textAlign = TextAlign.Center,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

/**
 * One dock button, [width] x [height], radius 22 dp, [icon] (24 dp) above [label]. No light fill (a bright block glares
 * on an additive display and its dark text reads as a hole): the main action (FILLED) is an accent outline over a 16 %
 * accent tint with accent text; TONAL is a white 16 % hairline over a 6 % fill; TEXT is an outline only; DANGER is a
 * red outline. When [heard] (just said, or focused) it shows a 2 dp light inner outline and an accent glow ring.
 * Disabled at 38 %. The label (a voice command) is never cut: it wraps to a second line if it must. TalkBack reads it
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
) {
    val look = DockLook.of(style)
    val a = if (enabled) 1f else DockLook.DISABLED
    val ring = DockLook.RING.dp
    val min = XrTargetSize.Minimum + ring * 2
    Box(Modifier.width(width.coerceAtLeast(min)).height(height.coerceAtLeast(min))
        .then(if (heard) Modifier.border(3.dp, AdditiveColors.Accent.copy(alpha = 0.35f), AdditiveShapes.ButtonRing) else Modifier)
        .padding(ring)) {
        Button(
            onClick = onClick,
            enabled = enabled,
            shape = AdditiveShapes.Button,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (heard) AdditiveColors.Accent.copy(alpha = 0.26f) else look.fill, contentColor = look.content,
                disabledContainerColor = look.fill.copy(alpha = look.fill.alpha * a), disabledContentColor = look.content.copy(alpha = a),
            ),
            border = if (heard) BorderStroke(2.dp, AdditiveColors.TextHi) else BorderStroke(look.edgeWidth.dp, look.edge.copy(alpha = look.edge.alpha * a)),
            contentPadding = PaddingValues(horizontal = (CommandBar.LabelInset - DockLook.RING).coerceAtLeast(0f).dp, vertical = 0.dp),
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
 * How each [CommandStyle] is drawn on the dock (always the Additive preset's colours).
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
