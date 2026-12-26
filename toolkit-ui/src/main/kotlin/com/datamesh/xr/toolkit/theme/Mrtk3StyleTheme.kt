// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

package com.datamesh.xr.toolkit.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/*
 * The MRTK3-style preset: MRTK3's look (a translucent blue-grey backplate, square buttons with a slightly lighter face,
 * icon above label, a proximity glow that grows as the fingertip nears, a face that sinks when pressed), retuned for
 * additive optical see-through displays. MRTK3's backplate (a dark blue-grey at high alpha, after MRTK3's UX theme)
 * would light up as a glowing fog on such a display, so the plate here is a very dark blue-grey at no more than 55 %
 * and the button faces only a faint lift above it. Text tones are the Additive preset's (legible against a lit wall).
 * The toolkit ships no Microsoft fonts or icons (no Segoe UI, no Fluent icons).
 */

internal fun mrtk3StyleTheme() = XrTheme(
    name = "mrtk3-style",
    colors = XrColors(
        textHi = AdditiveColors.TextHi, text = AdditiveColors.Text, meta = AdditiveColors.Meta, faint = AdditiveColors.Faint,
        // MRTK3's proximity-light blue, kept pale (a saturated blue is dim and fringes on additive displays).
        accent = Color(0xFF86BEFF),
        pass = AdditiveColors.Pass, warn = AdditiveColors.Warn, fail = AdditiveColors.Fail,
        panel = Mrtk3Palette.Plate.copy(alpha = 0.55f),
        backplate = Mrtk3Palette.Plate.copy(alpha = 0.50f),
        edgeHigh = Color.White.copy(alpha = 0.22f),
        edge = Color.White.copy(alpha = 0.10f),
        // Also the TONAL button face (see buttonLook): a faint lift of blue-grey over the plate.
        edgeLow = Mrtk3Palette.Face.copy(alpha = 0.13f),
        hairline = Color.White.copy(alpha = 0.08f),
        nearGlow = Color(0xFF86BEFF).copy(alpha = 0.70f),
        // Pressed: the face darkens (sinks) instead of lighting up.
        pressedFill = Color(0xFF020306).copy(alpha = 0.55f),
    ),
    // Squarer than the Additive card: MRTK3's slates and buttons have small radii.
    shapes = XrShapes(RoundedCornerShape(20.dp), RoundedCornerShape(20.dp), RoundedCornerShape(14.dp), RoundedCornerShape(17.dp)),
    // 96 dp buttons, 8 dp gap, 12 dp padding: the hand-menu layout's numbers. 6 dp travel on 96 dp is a scale of 0.94.
    button = XrButtonTokens(size = 96.dp, gap = 8.dp, padding = 12.dp, iconSize = 28.dp, pressDepth = 6.dp, ring = 3.dp, disabledAlpha = 0.38f),
)

/** The MRTK3-style preset's base colours before alpha. */
internal object Mrtk3Palette {
    /** Backplate / slate: a very dark blue-grey (luminance about 4 %). */
    val Plate = Color(0xFF141A24)

    /** Button face lift. */
    val Face = Color(0xFFA9BCD6)
}
