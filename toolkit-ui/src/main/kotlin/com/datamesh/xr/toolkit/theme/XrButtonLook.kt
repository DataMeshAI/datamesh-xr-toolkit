// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.datamesh.xr.toolkit.commands.CommandStyle

/**
 * How a button of one [CommandStyle] is drawn. Derived from a theme's tokens by [buttonLook], so it needs no extra
 * token.
 *
 * @property fill the face colour.
 * @property edge the outline colour.
 * @property edgeWidth the outline width, dp.
 * @property content the icon and label colour.
 */
public data class XrButtonLook(val fill: Color, val edge: Color, val edgeWidth: Float, val content: Color)

/**
 * The look of a [style] button in this theme. TONAL uses [XrColors.tonalFill] as its face (by default
 * [XrColors.edgeLow]: white 6 % in the Additive preset, a faint blue-grey lift in the MRTK3-style preset) and
 * [XrColors.edge] as its outline. Outline widths are multiplied by [XrButtonTokens.edgeScale]. Every face is drawn
 * over [XrColors.buttonBase] when that is not transparent.
 */
public fun XrTheme.buttonLook(style: CommandStyle): XrButtonLook {
    val k = button.edgeScale
    val base = colors.buttonBase
    fun face(c: Color) = if (base.alpha == 0f) c else c.compositeOver(base)
    return when (style) {
        CommandStyle.FILLED -> XrButtonLook(face(colors.accent.copy(alpha = 0.16f)), colors.accent, 1.5f * k, colors.accent)
        CommandStyle.TONAL -> XrButtonLook(face(colors.tonalFill), colors.edge, 1f * k, colors.text)
        CommandStyle.TEXT -> XrButtonLook(face(Color.Transparent), colors.edge, 1f * k, colors.meta)
        CommandStyle.DANGER -> XrButtonLook(face(colors.fail.copy(alpha = 0.12f)), colors.fail, 1.5f * k, colors.fail)
    }
}

/** Text styles the components share. 14 sp is Android XR's minimum; labels wrap, they never shrink. */
public object XrType {
    /** A button's label: 14 sp semibold on 18 sp lines, centred. */
    public val ButtonLabel: TextStyle = TextStyle(
        fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )

    /** A title: 22 sp bold. */
    public val Title: TextStyle = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)

    /** Body text: 17 sp medium. */
    public val Body: TextStyle = TextStyle(fontSize = 17.sp, lineHeight = 25.sp, fontWeight = FontWeight.Medium)

    /** Labels and hints: 14 sp medium. */
    public val Meta: TextStyle = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
}
