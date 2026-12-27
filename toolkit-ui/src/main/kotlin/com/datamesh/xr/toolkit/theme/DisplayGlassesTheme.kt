// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/*
 * The Display-glasses preset: a style close to Google's Jetpack Compose Glimmer (the design language for display
 * glasses), not its official tokens. Black is transparent; panels and button faces are an opaque dark grey surface;
 * there is no outline, so focus and the current item show as the accent. Values and their sources are on
 * XrThemes.DisplayGlasses; check them against each new Glimmer release.
 */

internal fun displayGlassesTheme() = XrTheme(
    name = "display-glasses",
    colors = XrColors(
        textHi = Color(0xFFF5F5F5), text = Color(0xFFE3E3E3), meta = Color(0xFFBDBDBD), faint = Color(0xFF8A8A8A),
        accent = DisplayGlassesPalette.Primary,
        pass = DisplayGlassesPalette.Positive, warn = Color(0xFFF2C24E), fail = DisplayGlassesPalette.Negative,
        panel = DisplayGlassesPalette.Surface,
        // No backplate: buttons float as surfaces over the transparent black, as in Glimmer.
        backplate = Color.Transparent,
        // No outline.
        edgeHigh = Color.Transparent, edge = Color.Transparent, edgeLow = Color.Transparent,
        hairline = Color.White.copy(alpha = 0.12f),
        nearGlow = DisplayGlassesPalette.Primary.copy(alpha = 0.35f),
        pressedFill = DisplayGlassesPalette.Primary.copy(alpha = 0.26f),
        tonalFill = DisplayGlassesPalette.Surface,
    ),
    shapes = XrShapes(RoundedCornerShape(32.dp), RoundedCornerShape(28.dp), RoundedCornerShape(22.dp), RoundedCornerShape(25.dp)),
    button = XrButtonTokens(size = 96.dp, gap = 8.dp, padding = 8.dp, iconSize = 24.dp, pressDepth = 0.dp, ring = 3.dp, disabledAlpha = 0.38f),
)

/** The Display-glasses preset's base colours (see [XrThemes.DisplayGlasses] for the sources). */
internal object DisplayGlassesPalette {
    /** Glimmer's "focal" primary in Google's skill table: a light blue. */
    val Primary = Color(0xFF9BBFFF)

    /** Glimmer's positive ("confirmation") colour in the same table. */
    val Positive = Color(0xFF7AD48F)

    /** Glimmer's negative ("alert") colour in the same table. */
    val Negative = Color(0xFFF57082)

    /** Glimmer's surface in the same table: an opaque dark grey (black is the transparent background). */
    val Surface = Color(0xFF262626)
}
