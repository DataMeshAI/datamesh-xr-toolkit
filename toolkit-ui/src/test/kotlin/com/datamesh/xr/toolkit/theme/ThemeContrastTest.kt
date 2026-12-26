// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Measured WCAG contrast of each preset's text on its own fills. Prints a table (the numbers in docs/themes.md) and
 * enforces AAA (7:1) for High contrast and AA (4.5:1) for Passthrough over a white, grey or black camera feed.
 */
class ThemeContrastTest {
    private val white = Color.White
    private val grey = Color(0xFF808080)
    private val black = Color.Black

    /** (name, ratio) for every text colour on the panel and every button style's label on its face. */
    private fun ratios(t: XrTheme, behind: Color): List<Pair<String, Float>> {
        val c = t.colors
        val text = listOf("textHi" to c.textHi, "text" to c.text, "meta" to c.meta, "accent" to c.accent,
            "pass" to c.pass, "warn" to c.warn, "fail" to c.fail)
            .map { (n, fg) -> "$n on panel" to contrastRatio(fg, c.panel, behind) }
        val buttons = CommandStyle.entries.flatMap { s ->
            val look = t.buttonLook(s)
            // A face drawn on the backplate, and one floating on its own over whatever is behind.
            listOf("$s label" to contrastRatio(look.content, look.fill, c.backplate.compositeOverOpaque(behind)),
                "$s label alone" to contrastRatio(look.content, look.fill, behind))
        }
        return text + buttons
    }

    private fun Color.compositeOverOpaque(behind: Color) = compositeOver(behind.copy(alpha = 1f))

    private fun check(t: XrTheme, behind: Color, label: String, min: Float) {
        val r = ratios(t, behind)
        println("${t.name} over $label: " + r.joinToString { (n, v) -> "$n %.1f".format(v) })
        r.forEach { (n, v) -> assertTrue("${t.name} $n over $label is %.2f, needs %.1f".format(v, min), v >= min) }
    }

    @Test fun highContrastIsAaaOverAnything() {
        check(XrThemes.HighContrast, black, "black", 7f)
        check(XrThemes.HighContrast, grey, "grey", 7f)
        check(XrThemes.HighContrast, white, "white", 7f)
    }

    /** For reference only (docs/themes.md): the additive presets are meant to be seen over black. */
    @Test fun printAdditivePresets() {
        for (t in listOf(XrThemes.Additive, XrThemes.Mrtk3Style)) println("${t.name} over black: " + ratios(t, black).joinToString { (n, v) -> "$n %.1f".format(v) })
    }

    @Test fun passthroughIsAaOverAnyFeed() {
        check(XrThemes.Passthrough, white, "white", 4.5f)
        check(XrThemes.Passthrough, grey, "grey", 4.5f)
        check(XrThemes.Passthrough, black, "black", 4.5f)
    }

    @Test fun highContrastHasNoTranslucentPlatesAndThickerEdges() {
        val t = XrThemes.HighContrast
        assertEquals(1f, t.colors.panel.alpha)
        assertEquals(1f, t.colors.backplate.alpha)
        assertEquals(1f, t.colors.tonalFill.alpha)
        assertTrue(t.shapes.edgeWidth > XrThemes.Additive.shapes.edgeWidth)
        assertTrue(t.buttonLook(CommandStyle.TONAL).edgeWidth >= 2f)
    }

    /** The new tokens' defaults keep Additive and MRTK3-style exactly as before. */
    @Test fun existingPresetsAreUnchanged() {
        for (t in listOf(XrThemes.Additive, XrThemes.Mrtk3Style)) {
            assertEquals(t.colors.edgeLow, t.colors.tonalFill)
            assertEquals(1.5.dp, t.shapes.edgeWidth)
            assertEquals(1f, t.button.edgeScale)
            assertEquals(Color.Transparent, t.colors.buttonBase)
        }
        assertEquals(XrButtonLook(Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.16f), 1f, AdditiveColors.Text),
            XrThemes.Additive.buttonLook(CommandStyle.TONAL))
    }

    @Test fun contrastRatioMatchesWcag() {
        assertEquals(21f, contrastRatio(white, black), 0.01f)
        assertEquals(1f, contrastRatio(grey, grey), 0.01f)
        // #777777 on white is the classic 4.48:1.
        assertEquals(4.48f, contrastRatio(Color(0xFF777777), white), 0.01f)
        // A half-transparent black plate over white lets the white through: about 4:1, below AA.
        assertEquals(4f, contrastRatio(white, black.copy(alpha = 0.5f), behind = white), 0.05f)
    }

    @Test fun withAccentFollowsGlowAndPressedTint() {
        val pink = Color(0xFFFFA0D0)
        val t = XrThemes.Additive.withAccent(pink)
        assertEquals(pink, t.colors.accent)
        assertEquals(pink.copy(alpha = 0.35f), t.colors.nearGlow)
        assertEquals(pink.copy(alpha = 0.26f), t.colors.pressedFill)
        // The High-contrast pressed fill is black, not an accent tint: it stays.
        assertEquals(XrThemes.HighContrast.colors.pressedFill, XrThemes.HighContrast.withAccent(pink).colors.pressedFill)
    }
}
