// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.solvers.CardPlacement
import com.datamesh.xr.toolkit.solvers.IndicatorState
import com.datamesh.xr.toolkit.theme.XrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.ui.HighlightTone
import com.datamesh.xr.toolkit.ui.XrDirectionalArrow
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The edge arrow in its two tones, side by side: the default (the theme's accent) and [HighlightTone.ALERT] (the
 * theme's failure colour), written as `render-directional-arrow-<theme>.png`. Checks each arrow's fill colour.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w600dp-h900dp-hdpi")
class DirectionalArrowToneShotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    /** An arrow in the middle of its box, pointing right. */
    private val centred = IndicatorState(true, 0f, 0f, 0f, CardPlacement.Offset(60f, 0f))

    @Test fun additive() = shoot(XrThemes.Additive)
    @Test fun passthrough() = shoot(XrThemes.Passthrough)

    private fun shoot(theme: XrTheme) {
        val backdrop = if (theme == XrThemes.Passthrough) {
            Modifier.background(Brush.verticalGradient(listOf(Color(0xFFB9B2A6), Color(0xFF6F7377), Color(0xFF3E4246))))
        } else Modifier.background(Color.Black)
        rule.setContent {
            XrThemeProvider(theme) {
                Row(backdrop.padding(PadDp.dp), horizontalArrangement = Arrangement.spacedBy(GapDp.dp)) {
                    Box(Modifier.size(BoxDp.dp)) { XrDirectionalArrow(centred, Modifier.size(BoxDp.dp), size = ArrowDp.dp, fadeMs = 0) }
                    Box(Modifier.size(BoxDp.dp)) {
                        XrDirectionalArrow(centred, HighlightTone.ALERT, Modifier.size(BoxDp.dp), size = ArrowDp.dp, fadeMs = 0)
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500)
        val root: View = rule.activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        File(dir, "render-directional-arrow-${theme.name}.png").outputStream().use { crop(bmp).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val density = root.resources.displayMetrics.density
        // Inside each arrowhead, a little ahead of its centre: the fill, away from the outline.
        fun fillAt(boxLeftDp: Float): Int =
            bmp.getPixel(((boxLeftDp + BoxDp / 2 + ArrowDp * 0.1f) * density).toInt(), ((PadDp + BoxDp / 2) * density).toInt())
        fun near(p: Int, c: Color): Boolean {
            val rgb = intArrayOf((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())
            return (0..2).all { k -> kotlin.math.abs((p shr (8 * (2 - k)) and 0xFF) - rgb[k]) < 24 }
        }
        val normal = fillAt(PadDp)
        val alert = fillAt(PadDp + BoxDp + GapDp)
        assertTrue("the default arrow is filled with the accent (${Integer.toHexString(normal)})", near(normal, theme.colors.accent))
        assertTrue("the alert arrow is filled with the failure colour (${Integer.toHexString(alert)})", near(alert, theme.colors.fail))
    }

    /** The content wraps; cut off the empty (transparent) rest of the window. */
    private fun crop(bmp: Bitmap): Bitmap {
        var right = 0; var bottom = 0
        for (y in 0 until bmp.height step 4) for (x in 0 until bmp.width step 4) {
            if (bmp.getPixel(x, y) ushr 24 != 0) { if (x > right) right = x; if (y > bottom) bottom = y }
        }
        return Bitmap.createBitmap(bmp, 0, 0, (right + 4).coerceAtMost(bmp.width), (bottom + 4).coerceAtMost(bmp.height))
    }

    private companion object {
        const val PadDp = 24f
        const val GapDp = 24f
        const val BoxDp = 120f
        const val ArrowDp = 80f
    }
}
