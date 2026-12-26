// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/*
 * Theming: the tokens the toolkit's components read through LocalXrTheme. Two presets ship: Additive (optical
 * see-through displays) and MRTK3-style. Build your own by constructing an XrTheme, or by copying a preset with
 * different colors, shapes or button tokens.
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
}
