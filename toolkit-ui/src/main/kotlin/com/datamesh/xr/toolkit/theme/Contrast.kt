// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance

/**
 * The WCAG 2 contrast ratio (1 to 21) of [foreground] on [background], after compositing each over what is behind
 * it: [background] over [behind], then [foreground] over the result. Use it to check a custom theme: WCAG AA asks
 * 4.5:1 for body text, AAA 7:1. [behind] is what shows through translucent fills: black (transparent) on an additive
 * display, the camera feed on a passthrough headset (test white as the worst case).
 */
public fun contrastRatio(foreground: Color, background: Color, behind: Color = Color.Black): Float {
    val bg = background.compositeOver(behind.copy(alpha = 1f))
    val fg = foreground.compositeOver(bg)
    val a = fg.luminance() + 0.05f
    val b = bg.luminance() + 0.05f
    return if (a > b) a / b else b / a
}
