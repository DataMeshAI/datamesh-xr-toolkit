// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import com.datamesh.xr.toolkit.theme.XrTheme
import com.datamesh.xr.toolkit.theme.XrThemes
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
 * One gallery image per theme preset (Robolectric native graphics, no emulator): `theme-<name>.png` in the
 * `screenshots.dir` directory, plus `theme-material.png` with Material 3 components beside the toolkit's. Passthrough
 * is shown over a stand-in room, the others on black. Like [GalleryShotTest], it checks that something rendered; it
 * does not compare with golden images.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h2300dp-hdpi")
class ThemesShotTest {
    @get:Rule val activities = ShotActivities()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun additive() = shoot(XrThemes.Additive, backdrop = 0)
    @Test fun mrtk3Style() = shoot(XrThemes.Mrtk3Style, backdrop = 0)
    @Test fun highContrast() = shoot(XrThemes.HighContrast, backdrop = 0)
    @Test fun passthrough() = shoot(XrThemes.Passthrough, backdrop = 2)
    @Test fun displayGlasses() = shoot(XrThemes.DisplayGlasses, backdrop = 0)

    /** `theme-material.png`: Material 3 components beside a PressableButton, one row per preset. */
    @Test fun besideMaterial() = render("theme-material.png") {
        Column { XrThemes.all.forEach { t -> MaterialSideBySide(t, backdrop = if (t == XrThemes.Passthrough) 2 else 0) } }
    }

    private fun shoot(theme: XrTheme, backdrop: Int) = render("theme-${theme.name}.png") { ThemeOnBackdrop(theme, backdrop) }

    private fun render(name: String, content: @Composable () -> Unit) {
        val activity = activities.launch()
        activity.setContent { content() }
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        val out = crop(bmp)
        assertTrue("$name rendered nothing", out.width > 200 && out.height > 200)
        File(dir, name).outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The gallery wraps its content; cut off the empty (transparent) rest of the window. */
    private fun crop(bmp: Bitmap): Bitmap {
        var right = 0; var bottom = 0
        for (y in 0 until bmp.height step 4) for (x in 0 until bmp.width step 4) {
            if (bmp.getPixel(x, y) ushr 24 != 0) { if (x > right) right = x; if (y > bottom) bottom = y }
        }
        return Bitmap.createBitmap(bmp, 0, 0, (right + 4).coerceAtMost(bmp.width), (bottom + 4).coerceAtMost(bmp.height))
    }
}
