// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

/**
 * The colours of the Additive preset ([XrThemes.Additive]), tuned for additive (optical see-through) displays, where
 * light is the ink and black is transparent: near-black fills (they vanish on an optical see-through display and only
 * help on passthrough headsets), a thin luminous edge as the one "material", hierarchy from luminance and weight, one
 * desaturated accent, status colours at high tone, and never a light block with dark text.
 */
public object AdditiveColors {
    /** Titles and values (about RGB 235, never pure white). */
    public val TextHi: Color = Color(0xFFEEF2F6)

    /** Body text. */
    public val Text: Color = Color(0xFFD5DCE4)

    /** Labels, counts, hints: kept bright, as a dim grey vanishes in front of a lit wall. */
    public val Meta: Color = Color(0xFFA9B6C4)

    /** Idle progress segments, page dots. */
    public val Faint: Color = Color(0xFF6F7C8A)

    /** The one accent: the main action, the current item, progress, listening. */
    public val Accent: Color = Color(0xFF8CCBFF)

    /** Positive status. */
    public val Pass: Color = Color(0xFF7AD48F)

    /** Warning status. */
    public val Warn: Color = Color(0xFFF2C24E)

    /** Negative status. */
    public val Fail: Color = Color(0xFFF57082)

    /** A recording indicator. */
    public val Recording: Color = Color(0xFFFF5A5A)

    /** Material primary. */
    public val Primary: Color = Accent

    /** Material on-primary. */
    public val OnPrimary: Color = Color(0xFF0A0D11)

    /** Material primary container. */
    public val PrimaryContainer: Color = Accent.copy(alpha = 0.16f)

    /** Material on-primary-container. */
    public val OnPrimaryContainer: Color = Accent

    /** Material secondary container. */
    public val SecondaryContainer: Color = Color.White.copy(alpha = 0.06f)

    /** Material on-secondary-container. */
    public val OnSecondaryContainer: Color = Text

    /** Material surface container. */
    public val SurfaceContainer: Color = Color(0xFF0A0D11)

    /** Material surface container (high). */
    public val SurfaceContainerHigh: Color = Color(0xFF0A0D11)

    /** Material on-surface. */
    public val OnSurface: Color = TextHi

    /** Material on-surface-variant. */
    public val OnSurfaceVariant: Color = Meta

    /** Material outline. */
    public val Outline: Color = Faint

    /** Material outline variant. */
    public val OutlineVariant: Color = Color.White.copy(alpha = 0.16f)

    /** A destructive action's container. */
    public val DangerContainer: Color = Fail.copy(alpha = 0.16f)

    /** Content on [DangerContainer]. */
    public val OnDangerContainer: Color = Fail

    /** Card fill: near black at 78 %. */
    public val Panel: Color = Color(0xFF0A0D11).copy(alpha = 0.78f)

    /** Dock fill, the same as [Panel]. */
    public val Dock: Color = Panel

    /** The top of the 1.5 dp luminous edge (white 34 %). */
    public val EdgeHighlight: Color = Color.White.copy(alpha = 0.34f)

    /** The middle of the edge (white 16 %). */
    public val Edge: Color = Color.White.copy(alpha = 0.16f)

    /** The bottom of the edge (white 6 %). */
    public val EdgeLow: Color = Color.White.copy(alpha = 0.06f)

    /** A hairline divider. */
    public val Hairline: Color = Color.White.copy(alpha = 0.10f)

    /** A Material 3 dark colour scheme mapped onto these colours, for Material components inside XR panels. */
    public val scheme: ColorScheme = darkColorScheme(
        primary = Primary, onPrimary = OnPrimary, primaryContainer = PrimaryContainer, onPrimaryContainer = OnPrimaryContainer,
        inversePrimary = Color(0xFF0061A4),
        secondary = Color(0xFFBBC7DB), onSecondary = Color(0xFF253140),
        secondaryContainer = SecondaryContainer, onSecondaryContainer = OnSecondaryContainer,
        tertiary = Color(0xFFD6BEE4), onTertiary = Color(0xFF3B2948),
        tertiaryContainer = Color(0xFF523F5F), onTertiaryContainer = Color(0xFFF2DAFF),
        background = Color(0xFF0A0D11), onBackground = OnSurface,
        surface = Color(0xFF0A0D11), onSurface = OnSurface,
        surfaceVariant = OutlineVariant, onSurfaceVariant = OnSurfaceVariant,
        surfaceTint = Primary,
        inverseSurface = OnSurface, inverseOnSurface = Color(0xFF2E3135),
        error = Fail, onError = Color(0xFF690005), errorContainer = Color(0xFF93000A), onErrorContainer = OnDangerContainer,
        outline = Outline, outlineVariant = OutlineVariant, scrim = Color.Black,
        surfaceBright = Color(0xFF37393E), surfaceDim = Color(0xFF111418),
        surfaceContainerLowest = Color(0xFF0C0E11), surfaceContainerLow = Color(0xFF191C20),
        surfaceContainer = SurfaceContainer, surfaceContainerHigh = SurfaceContainerHigh,
        surfaceContainerHighest = Color(0xFF32353A),
    )
}
