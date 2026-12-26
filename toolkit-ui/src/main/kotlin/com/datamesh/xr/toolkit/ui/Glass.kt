// Copyright 2026 DataMesh Inc.
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.theme.XrColors

/**
 * A theme's surface: [fill] in [shape] with a luminous edge [edgeWidth] wide (the theme's `shapes.edgeWidth`; 1.5 dp
 * by default), brighter at the top (edgeHigh to edge to edgeLow from [colors]). On an additive display the dark fill
 * all but vanishes and the edge carries the shape. Purely visual: it adds no semantics.
 */
public fun Modifier.xrGlass(fill: Color, shape: Shape, colors: XrColors, edgeWidth: Dp = 1.5.dp): Modifier =
    background(fill, shape).border(
        BorderStroke(edgeWidth, Brush.verticalGradient(0f to colors.edgeHigh, 0.18f to colors.edge, 1f to colors.edgeLow)), shape)

/**
 * The theme's caption scrim ([XrColors.scrim]) behind this element, for secondary text that sits straight over what is
 * behind the panels (a caption or a hint with no plate under it). The scrim reaches [outset] beyond the element on
 * every side with [corner] rounding; it changes neither the layout nor the semantics. Draws nothing when the scrim is
 * transparent (the Additive, MRTK3-style and High-contrast presets), so it is safe to apply in any theme.
 */
public fun Modifier.xrScrim(colors: XrColors, outset: Dp = 6.dp, corner: Dp = 8.dp): Modifier =
    if (colors.scrim.alpha == 0f) this else drawBehind {
        val o = outset.toPx()
        drawRoundRect(colors.scrim, Offset(-o, -o), Size(size.width + 2 * o, size.height + 2 * o), CornerRadius(corner.toPx()))
    }
