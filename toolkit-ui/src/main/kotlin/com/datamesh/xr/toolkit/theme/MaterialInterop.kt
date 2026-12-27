// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/*
 * Material 3 interop: an XrTheme as a ColorScheme (for Material components in the same panels) and back. The role
 * mapping is accent <-> primary, textHi <-> onSurface, meta <-> onSurfaceVariant, fail <-> error and
 * edge <-> outlineVariant. Panels are translucent in the presets while Material surfaces are opaque, so the panel only
 * goes one way: toColorScheme writes its opaque colour, fromColorScheme always keeps the base theme's panel.
 */

/**
 * This theme as a Material 3 dark colour scheme, so Material components (Material XR, a Material `Button` or `Card`)
 * drawn next to the toolkit's look the same. `primary` is the accent, `onSurface` [XrColors.textHi],
 * `onSurfaceVariant` [XrColors.meta], `error` [XrColors.fail], `outline` [XrColors.faint] and `outlineVariant` and
 * `surfaceVariant` [XrColors.edge]. `surface`, `background` and the main surface containers are the panel colour made
 * opaque (Material surfaces are opaque; the panels are translucent). Roles with no token keep fixed neutral values.
 * For the Additive preset this is exactly [AdditiveColors.scheme].
 */
public fun XrTheme.toColorScheme(): ColorScheme {
    val c = colors
    val plate = c.panel.copy(alpha = 1f)
    return darkColorScheme(
        primary = c.accent, onPrimary = plate, primaryContainer = c.accent.copy(alpha = 0.16f), onPrimaryContainer = c.accent,
        inversePrimary = Color(0xFF0061A4),
        secondary = Color(0xFFBBC7DB), onSecondary = Color(0xFF253140),
        secondaryContainer = c.tonalFill, onSecondaryContainer = c.text,
        tertiary = Color(0xFFD6BEE4), onTertiary = Color(0xFF3B2948),
        tertiaryContainer = Color(0xFF523F5F), onTertiaryContainer = Color(0xFFF2DAFF),
        background = plate, onBackground = c.textHi,
        surface = plate, onSurface = c.textHi,
        surfaceVariant = c.edge, onSurfaceVariant = c.meta,
        surfaceTint = c.accent,
        inverseSurface = c.textHi, inverseOnSurface = Color(0xFF2E3135),
        error = c.fail, onError = Color(0xFF690005), errorContainer = Color(0xFF93000A), onErrorContainer = c.fail,
        outline = c.faint, outlineVariant = c.edge, scrim = Color.Black,
        surfaceBright = Color(0xFF37393E), surfaceDim = Color(0xFF111418),
        surfaceContainerLowest = Color(0xFF0C0E11), surfaceContainerLow = Color(0xFF191C20),
        surfaceContainer = plate, surfaceContainerHigh = plate,
        surfaceContainerHighest = Color(0xFF32353A),
    )
}

/**
 * A theme that follows an app's Material 3 [scheme], built on [base] and named [name].
 *
 * From a dark scheme (a dark `surface`) it takes the accent from `primary`, [XrColors.textHi] from `onSurface`,
 * [XrColors.meta] from `onSurfaceVariant`, [XrColors.fail] from `error` and [XrColors.edge] from `outlineVariant`.
 * Everything else comes from [base], in particular the panel and backplate (Material surfaces are opaque; the toolkit's
 * panels are translucent on purpose) and the pass and warn colours (Material has no role for them). The proximity glow
 * and pressed fill follow the new accent as [withAccent] does.
 *
 * From a light scheme it keeps [base]'s dark panel and text and takes only the accent and the error colour. On an
 * additive (optical see-through) display light is the ink: a light surface would be a bright, opaque, glaring block,
 * and a light scheme's dark text would read as holes. A light scheme's `primary` is a dark tone meant for light
 * surfaces, so the accent comes from `inversePrimary` (Material's primary for dark surfaces), and its `error` is used
 * only when it reaches 4.5:1 on [base]'s panel; otherwise [base]'s fail colour stays.
 */
public fun XrThemes.fromColorScheme(scheme: ColorScheme, base: XrTheme = XrThemes.Additive, name: String = "material"): XrTheme {
    val light = scheme.surface.luminance() > 0.5f
    if (light) {
        val fail = if (contrastRatio(scheme.error, base.colors.panel) >= 4.5f) scheme.error else base.colors.fail
        val t = base.withAccent(scheme.inversePrimary, name)
        return t.copy(colors = t.colors.copy(fail = fail))
    }
    val t = base.withAccent(scheme.primary, name)
    return t.copy(colors = t.colors.copy(textHi = scheme.onSurface, meta = scheme.onSurfaceVariant, fail = scheme.error,
        edge = scheme.outlineVariant))
}

/**
 * Provides [theme] both to the toolkit's components ([LocalXrTheme]) and, as [toColorScheme], to Material components
 * ([MaterialTheme]) in [content], so the two kinds look alike side by side.
 */
@Composable
public fun XrMaterialTheme(theme: XrTheme, content: @Composable () -> Unit) {
    val scheme = remember(theme) { theme.toColorScheme() }
    MaterialTheme(colorScheme = scheme) { XrThemeProvider(theme, content) }
}
