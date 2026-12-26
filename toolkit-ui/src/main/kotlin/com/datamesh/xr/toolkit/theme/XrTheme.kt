// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/*
 * Theming: the tokens the toolkit's components read through LocalXrTheme. Four presets ship: Additive (optical
 * see-through displays), MRTK3-style, High contrast and Passthrough (video see-through). Build your own by
 * constructing an XrTheme, by copying a preset with different colors, shapes or button tokens, or with withAccent.
 */

/**
 * A complete theme.
 *
 * @property name a short identifier, for logs and galleries.
 * @property colors colour tokens.
 * @property shapes shape tokens.
 * @property button pressable button tokens.
 */
@Immutable
public data class XrTheme(
    val name: String,
    val colors: XrColors,
    val shapes: XrShapes,
    val button: XrButtonTokens,
)

/** The theme the toolkit's components read. Defaults to [XrThemes.Additive]; set it with [XrThemeProvider]. */
public val LocalXrTheme: ProvidableCompositionLocal<XrTheme> = staticCompositionLocalOf { XrThemes.Additive }

/** The built-in theme presets. */
public object XrThemes {
    /**
     * Additive (optical see-through): for displays where black is transparent and light is the ink. Near-black fills,
     * a luminous edge, bright text, one pale accent.
     */
    public val Additive: XrTheme by lazy { additiveTheme() }

    /** MRTK3-style: MRTK3's slate-and-button look, retuned so it does not fog on additive displays. */
    public val Mrtk3Style: XrTheme by lazy { mrtk3StyleTheme() }

    /**
     * High contrast: opaque black plates, white text, solid white edges, thicker outlines, a bright cyan accent. Text
     * meets WCAG AAA (7:1) on its own fills. For low vision, bright surroundings, or as a user setting.
     */
    public val HighContrast: XrTheme by lazy { highContrastTheme() }

    /**
     * Passthrough (video see-through): black is black on these displays, so plates are an opaque-enough dark
     * blue-grey (94 %) that keeps text at 4.5:1 or better even over a white camera feed.
     */
    public val Passthrough: XrTheme by lazy { passthroughTheme() }

    /** Every preset, in the order above. */
    public val all: List<XrTheme> get() = listOf(Additive, Mrtk3Style, HighContrast, Passthrough)
}

/**
 * This theme with a different [accent] (main action, current item, progress, listening). The proximity glow follows
 * it at its current opacity, and so does the pressed fill when it was a tint of the old accent. Check the new
 * accent's contrast against the theme's fills (see docs/themes.md).
 */
public fun XrTheme.withAccent(accent: Color, name: String = this.name): XrTheme {
    val old = colors.accent
    fun follow(c: Color) = if (c.copy(alpha = 1f) == old.copy(alpha = 1f)) accent.copy(alpha = c.alpha) else c
    return copy(name = name, colors = colors.copy(accent = accent, nearGlow = follow(colors.nearGlow), pressedFill = follow(colors.pressedFill)))
}
