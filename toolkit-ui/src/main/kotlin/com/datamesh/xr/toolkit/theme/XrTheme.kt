// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/*
 * Theming: the tokens the toolkit's components read through LocalXrTheme. Five presets ship: Additive (optical
 * see-through displays), MRTK3-style, High contrast, Passthrough (video see-through) and Display glasses. Build your own by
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

    /**
     * Display glasses: a style close to Google's Jetpack Compose Glimmer, not its official tokens. A black (that is,
     * transparent) background, opaque dark grey surfaces (#262626) with no outline, a light blue accent (#9BBFFF), a
     * green positive (#7AD48F) and a red negative (#F57082) colour; focus and the current item show in the accent.
     *
     * Sources, as of 2026-12-27: the colour table in Google's public Glimmer skill for display glasses
     * (github.com/android/skills, `xr/display-glasses-with-jetpack-compose-glimmer`, last changed 2026-12-24), which
     * these values follow. Glimmer's own `Colors` defaults in androidx (changed 2026-12-08, released in 1.0.0-alpha24)
     * differ: primary #79ACFE, positive #58FFA5, negative #FF8981, surface #303030. Glimmer is in alpha and its
     * defaults still change, so check this preset against each release. Text and status colours reach WCAG AA (4.5:1)
     * on the surface (ThemeContrastTest).
     */
    public val DisplayGlasses: XrTheme by lazy { displayGlassesTheme() }

    /** Every preset, in the order above. */
    public val all: List<XrTheme> get() = listOf(Additive, Mrtk3Style, HighContrast, Passthrough, DisplayGlasses)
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
