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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.solvers.CardPlacement
import com.datamesh.xr.toolkit.solvers.DirectionalIndicator
import com.datamesh.xr.toolkit.solvers.EntityHighlight
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import com.datamesh.xr.toolkit.theme.XrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.ui.XrDirectionalArrow
import com.datamesh.xr.toolkit.ui.XrEntityHighlight
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The entity highlight in its styles and confidences (outline and glow, locked and approximate), with the edge arrow,
 * written as `render-entity-highlight-<theme>.png` next to the pump views. Checks that the locked and approximate
 * highlights differ; it does not compare with golden images.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w600dp-h900dp-hdpi")
class EntityHighlightShotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun additive() = shoot(XrThemes.Additive)
    @Test fun passthrough() = shoot(XrThemes.Passthrough)

    private fun shoot(theme: XrTheme) {
        val backdrop = if (theme == XrThemes.Passthrough) {
            Modifier.background(Brush.verticalGradient(listOf(Color(0xFFB9B2A6), Color(0xFF6F7377), Color(0xFF3E4246))))
        } else Modifier.background(Color.Black)
        rule.setContent {
            XrThemeProvider(theme) {
                Box(backdrop.padding(24.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                        for (style in listOf(HighlightStyle.OUTLINE, HighlightStyle.GLOW)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                for (c in listOf(FixConfidence.LOCKED, FixConfidence.APPROXIMATE)) {
                                    XrEntityHighlight(EntityHighlight.of(style, c), Modifier.size(220.dp, 260.dp))
                                }
                            }
                        }
                        Box(Modifier.size(464.dp, 120.dp)) {
                            XrDirectionalArrow(DirectionalIndicator.edge(CardPlacement.Offset(-60f, 0f), true), Modifier.size(464.dp, 120.dp))
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500)
        val root: View = rule.activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        val density = root.resources.displayMetrics.density
        // The locked outline is solid along its top edge; the approximate one has gaps, where the backdrop shows.
        fun near(a: Int, b: Int) = (0..2).all { k -> kotlin.math.abs((a shr (8 * k) and 0xFF) - (b shr (8 * k) and 0xFF)) < 16 }
        fun gaps(leftDp: Int): Int {
            val y = ((24 + 1) * density).toInt()
            val inside = ((24 + 8) * density).toInt()
            return ((leftDp + 30)..(leftDp + 190)).count { x -> val px = (x * density).toInt(); near(bmp.getPixel(px, y), bmp.getPixel(px, inside)) }
        }
        val name = "render-entity-highlight-${theme.name}.png"
        File(dir, name).outputStream().use { crop(bmp).compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("the locked outline must be solid", gaps(24) == 0)
        assertTrue("the approximate outline must be dashed", gaps(24 + 220 + 24) > 10)
    }

    /** The content wraps; cut off the empty (transparent) rest of the window. */
    private fun crop(bmp: Bitmap): Bitmap {
        var right = 0; var bottom = 0
        for (y in 0 until bmp.height step 4) for (x in 0 until bmp.width step 4) {
            if (bmp.getPixel(x, y) ushr 24 != 0) { if (x > right) right = x; if (y > bottom) bottom = y }
        }
        return Bitmap.createBitmap(bmp, 0, 0, (right + 4).coerceAtMost(bmp.width), (bottom + 4).coerceAtMost(bmp.height))
    }
}
