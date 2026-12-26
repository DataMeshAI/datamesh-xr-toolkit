// Copyright 2026 DataMesh Inc.
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/*
 * The Passthrough preset, for video see-through headsets: there black is black, not transparent, and a bright camera
 * feed sits behind every panel. Plates are a dark blue-grey at 94 %, so text stays readable over a white wall (the
 * worst case) without hiding the room completely; the edge is a quiet hairline rather than the luminous rim additive
 * displays need. Text tones and the accent are the Additive preset's; the red is a little lighter. Captions with no
 * plate under them get a lighter scrim (XrColors.scrim, drawn by Modifier.xrScrim).
 */

internal fun passthroughTheme() = XrTheme(
    name = "passthrough",
    colors = XrColors(
        textHi = AdditiveColors.TextHi, text = AdditiveColors.Text, meta = AdditiveColors.Meta, faint = AdditiveColors.Faint,
        accent = AdditiveColors.Accent, pass = AdditiveColors.Pass, warn = AdditiveColors.Warn,
        // A lighter red than the Additive preset's, so a DANGER label on its red tint stays above 4.5:1 over a white feed.
        fail = PassthroughPalette.Fail,
        panel = PassthroughPalette.Plate.copy(alpha = PassthroughPalette.PlateAlpha),
        backplate = PassthroughPalette.Plate.copy(alpha = PassthroughPalette.PlateAlpha),
        edgeHigh = Color.White.copy(alpha = 0.22f),
        edge = Color.White.copy(alpha = 0.12f),
        edgeLow = Color.White.copy(alpha = 0.05f),
        hairline = Color.White.copy(alpha = 0.12f),
        nearGlow = AdditiveColors.Accent.copy(alpha = 0.45f),
        pressedFill = AdditiveColors.Accent.copy(alpha = 0.22f),
        // A visible lift over the plate (white 10 %), as a passthrough plate is not transparent.
        tonalFill = Color.White.copy(alpha = 0.10f),
        // A button floating on its own (no backplate) still gets an opaque-enough plate under its face.
        buttonBase = PassthroughPalette.Plate.copy(alpha = PassthroughPalette.PlateAlpha),
        // Behind captions and hints drawn straight over the feed (Modifier.xrScrim): lighter than a plate.
        scrim = PassthroughPalette.Plate.copy(alpha = PassthroughPalette.ScrimAlpha),
    ),
    shapes = XrShapes(RoundedCornerShape(28.dp), RoundedCornerShape(24.dp), RoundedCornerShape(20.dp), RoundedCornerShape(23.dp),
        edgeWidth = 1.dp),
    button = XrButtonTokens(size = 96.dp, gap = 8.dp, padding = 8.dp, iconSize = 24.dp, pressDepth = 4.dp, ring = 3.dp, disabledAlpha = 0.38f),
)

/** The Passthrough preset's base colours. */
internal object PassthroughPalette {
    /** The plate: a dark blue-grey. */
    val Plate = Color(0xFF1B2027)

    /** Negative status and DANGER buttons. */
    val Fail = Color(0xFFFF8A96)

    /** The plate's opacity: enough for 4.5:1 text over a white camera feed. */
    const val PlateAlpha = 0.94f

    /** The caption scrim's opacity: enough for 4.5:1 secondary text over a mid-grey feed, lighter than a plate. */
    const val ScrimAlpha = 0.72f
}
