// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.theme.XrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.ui.XrFocusRow
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * `focus-row-<preset>.png`: an [XrFocusRow] of four equal-width commands (one disabled) in each preset, the third
 * focused by `initialFocus` (the row takes focus on its own, in touch mode too).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w720dp-h300dp-hdpi")
class FocusRowShotTest {
    @get:Rule val activities = ShotActivities()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun additive() = shoot(XrThemes.Additive)
    @Test fun mrtk3Style() = shoot(XrThemes.Mrtk3Style)
    @Test fun highContrast() = shoot(XrThemes.HighContrast)
    @Test fun passthrough() = shoot(XrThemes.Passthrough)
    @Test fun displayGlasses() = shoot(XrThemes.DisplayGlasses)

    private fun shoot(theme: XrTheme) {
        val activity = activities.launch()
        activity.setContent {
            XrThemeProvider(theme) {
                Column(Modifier.background(if (theme == XrThemes.Passthrough) Color(0xFF808080) else Color.Black).padding(24.dp)) {
                    XrFocusRow(listOf(
                        cmd("Previous", Icons.AutoMirrored.Rounded.KeyboardArrowLeft, CommandStyle.TONAL),
                        cmd("Disabled", Icons.Rounded.Warning, CommandStyle.TONAL, enabled = false),
                        cmd("Repeat", Icons.Rounded.Refresh, CommandStyle.TONAL),
                        cmd("Next", Icons.AutoMirrored.Rounded.KeyboardArrowRight, CommandStyle.FILLED),
                    ), Modifier.width(560.dp), initialFocus = 2)
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.findViewById(android.R.id.content)
        // Nothing left touch mode: the row took focus itself.
        assertTrue(root.isInTouchMode)
        File(dir, "focus-row-${theme.name}.png").outputStream().use { crop(draw(root)).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun draw(root: View): Bitmap =
        Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) }

    /** Cut off the empty (transparent) rest of the window. */
    private fun crop(bmp: Bitmap): Bitmap {
        var right = 0; var bottom = 0
        for (y in 0 until bmp.height step 4) for (x in 0 until bmp.width step 4) {
            if (bmp.getPixel(x, y) ushr 24 != 0) { if (x > right) right = x; if (y > bottom) bottom = y }
        }
        return Bitmap.createBitmap(bmp, 0, 0, (right + 4).coerceAtMost(bmp.width), (bottom + 4).coerceAtMost(bmp.height))
    }
}
