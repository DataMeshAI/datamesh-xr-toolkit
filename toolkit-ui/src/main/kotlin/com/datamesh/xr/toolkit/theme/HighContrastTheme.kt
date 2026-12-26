// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/*
 * The High-contrast preset: opaque black plates, white text, a solid white 2.5 dp edge, button outlines twice as
 * thick, a bright cyan accent and no translucency that lowers contrast. Every text colour reaches WCAG AAA (7:1) on
 * its own fill; see docs/themes.md and ThemeContrastTest for the numbers. A press darkens the face and sinks it, so
 * text keeps its contrast while pressed.
 */

internal fun highContrastTheme() = XrTheme(
    name = "high-contrast",
    colors = XrColors(
        textHi = Color.White, text = Color(0xFFF2F2F2), meta = Color(0xFFD9D9D9), faint = Color(0xFF9E9E9E),
        accent = HighContrastPalette.Accent,
        pass = Color(0xFF6BF09A), warn = Color(0xFFFFD23F), fail = Color(0xFFFF7A8A),
        panel = Color.Black, backplate = Color.Black,
        edgeHigh = Color.White, edge = Color.White, edgeLow = Color.White,
        hairline = Color(0xFF8A8A8A),
        nearGlow = HighContrastPalette.Accent,
        pressedFill = Color.Black.copy(alpha = 0.6f),
        tonalFill = HighContrastPalette.Face,
        // Faces are opaque even where a button floats without a backplate (over a bright room on passthrough).
        buttonBase = Color.Black,
    ),
    shapes = XrShapes(RoundedCornerShape(24.dp), RoundedCornerShape(24.dp), RoundedCornerShape(18.dp), RoundedCornerShape(21.dp),
        edgeWidth = 2.5.dp),
    button = XrButtonTokens(size = 96.dp, gap = 8.dp, padding = 12.dp, iconSize = 28.dp, pressDepth = 6.dp, ring = 3.dp,
        disabledAlpha = 0.5f, edgeScale = 2f),
)

/** The High-contrast preset's base colours. */
internal object HighContrastPalette {
    /** The accent: a light cyan, 14:1 on black. */
    val Accent = Color(0xFF6FE3FF)

    /** The TONAL button face: an opaque dark grey, so a white outline and white text both stand out. */
    val Face = Color(0xFF1F1F1F)
}
