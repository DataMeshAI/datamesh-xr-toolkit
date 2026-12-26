// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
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
