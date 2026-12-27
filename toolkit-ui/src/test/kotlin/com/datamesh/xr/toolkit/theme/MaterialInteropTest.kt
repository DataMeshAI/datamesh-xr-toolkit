// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** XrTheme <-> Material 3 ColorScheme: the Additive scheme is unchanged, and the mapped roles survive a round trip. */
class MaterialInteropTest {
    /** Every colour role of [s] by name (ColorScheme has no value equality). */
    private fun roles(s: ColorScheme): Map<String, Color> = ColorScheme::class.java.methods
        .filter { it.name.startsWith("get") && it.parameterCount == 0 && it.returnType == Long::class.javaPrimitiveType }
        .associate { it.name.removePrefix("get").substringBefore('-') to Color((it.invoke(s) as Long).toULong()) }

    @Test fun additiveSchemeIsTheOneMainShipped() {
        // The literal scheme AdditiveColors.scheme was before it came from toColorScheme.
        val before = darkColorScheme(
            primary = AdditiveColors.Primary, onPrimary = AdditiveColors.OnPrimary, primaryContainer = AdditiveColors.PrimaryContainer,
            onPrimaryContainer = AdditiveColors.OnPrimaryContainer, inversePrimary = Color(0xFF0061A4),
            secondary = Color(0xFFBBC7DB), onSecondary = Color(0xFF253140),
            secondaryContainer = AdditiveColors.SecondaryContainer, onSecondaryContainer = AdditiveColors.OnSecondaryContainer,
            tertiary = Color(0xFFD6BEE4), onTertiary = Color(0xFF3B2948),
            tertiaryContainer = Color(0xFF523F5F), onTertiaryContainer = Color(0xFFF2DAFF),
            background = Color(0xFF0A0D11), onBackground = AdditiveColors.OnSurface,
            surface = Color(0xFF0A0D11), onSurface = AdditiveColors.OnSurface,
            surfaceVariant = AdditiveColors.OutlineVariant, onSurfaceVariant = AdditiveColors.OnSurfaceVariant,
            surfaceTint = AdditiveColors.Primary,
            inverseSurface = AdditiveColors.OnSurface, inverseOnSurface = Color(0xFF2E3135),
            error = AdditiveColors.Fail, onError = Color(0xFF690005), errorContainer = Color(0xFF93000A),
            onErrorContainer = AdditiveColors.OnDangerContainer,
            outline = AdditiveColors.Outline, outlineVariant = AdditiveColors.OutlineVariant, scrim = Color.Black,
            surfaceBright = Color(0xFF37393E), surfaceDim = Color(0xFF111418),
            surfaceContainerLowest = Color(0xFF0C0E11), surfaceContainerLow = Color(0xFF191C20),
            surfaceContainer = AdditiveColors.SurfaceContainer, surfaceContainerHigh = AdditiveColors.SurfaceContainerHigh,
            surfaceContainerHighest = Color(0xFF32353A),
        )
        val expected = roles(before)
        assertTrue("found only ${expected.size} roles", expected.size >= 30)
        assertEquals(expected, roles(XrThemes.Additive.toColorScheme()))
        assertEquals(expected, roles(AdditiveColors.scheme))
    }

    @Test fun mappedRolesAndOpaquePanel() {
        for (t in XrThemes.all) {
            val s = t.toColorScheme()
            assertEquals(t.colors.accent, s.primary)
            assertEquals(t.colors.textHi, s.onSurface)
            assertEquals(t.colors.meta, s.onSurfaceVariant)
            assertEquals(t.colors.fail, s.error)
            assertEquals(t.colors.edge, s.outlineVariant)
            // Material surfaces are opaque even where the panel is translucent.
            assertEquals(1f, s.surface.alpha)
            assertEquals(1f, s.surfaceContainer.alpha)
            assertEquals(t.colors.panel.copy(alpha = 1f), s.surfaceContainer)
        }
    }

    /** Through a scheme and back onto a different base: accent, text and status colours survive; the panel is the base's. */
    @Test fun roundTripKeepsAccentTextAndStatus() {
        for (t in XrThemes.all) for (base in XrThemes.all) {
            val back = XrThemes.fromColorScheme(t.toColorScheme(), base, name = "back")
            val c = back.colors
            assertEquals("back", back.name)
            assertEquals(t.colors.accent, c.accent)
            assertEquals(t.colors.textHi, c.textHi)
            assertEquals(t.colors.meta, c.meta)
            assertEquals(t.colors.fail, c.fail)
            assertEquals(t.colors.edge, c.edge)
            // Material has no role for these: they come from the base, as does the (translucent) panel.
            assertEquals(base.colors.pass, c.pass)
            assertEquals(base.colors.warn, c.warn)
            assertEquals(base.colors.panel, c.panel)
            assertEquals(base.colors.backplate, c.backplate)
            assertEquals(base.shapes, back.shapes)
        }
        // With the source as its own base, everything survives.
        for (t in XrThemes.all) assertEquals(t, XrThemes.fromColorScheme(t.toColorScheme(), t, t.name))
    }

    @Test fun derivedTokensFollowTheAccent() {
        val scheme = darkColorScheme(primary = Color(0xFFFFB0C8))
        val t = XrThemes.fromColorScheme(scheme)
        assertEquals("material", t.name)
        assertEquals(Color(0xFFFFB0C8).copy(alpha = 0.35f), t.colors.nearGlow)
        assertEquals(Color(0xFFFFB0C8).copy(alpha = 0.26f), t.colors.pressedFill)
        assertEquals(XrThemes.Additive.colors.tonalFill, t.colors.tonalFill)
    }

    /** A light scheme gives only its accent (inversePrimary) and a readable error; the dark panel and text stay. */
    @Test fun lightSchemeKeepsTheDarkPanel() {
        val light = lightColorScheme()
        val t = XrThemes.fromColorScheme(light)
        val a = XrThemes.Additive.colors
        assertEquals(light.inversePrimary, t.colors.accent)
        assertNotEquals(light.primary, t.colors.accent)
        assertEquals(a.panel, t.colors.panel)
        assertEquals(a.textHi, t.colors.textHi)
        assertEquals(a.meta, t.colors.meta)
        assertEquals(a.edge, t.colors.edge)
        // The default light error (a dark red) is below 4.5:1 on the dark panel, so the base's fail stays.
        assertTrue(contrastRatio(light.error, a.panel) < 4.5f)
        assertEquals(a.fail, t.colors.fail)
        assertTrue(contrastRatio(t.colors.accent, a.panel) >= 4.5f)
        // A light error that is readable on the panel is taken.
        val pink = Color(0xFFFF9CA8)
        assertEquals(pink, XrThemes.fromColorScheme(lightColorScheme(error = pink)).colors.fail)
    }
}
