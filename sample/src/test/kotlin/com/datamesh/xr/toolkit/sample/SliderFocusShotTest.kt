// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.ui.XrSlider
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
 * `slider-focused.png`: two sliders, the first with real keyboard / D-pad focus (the window leaves touch mode as on the
 * first key press, and focuses its first focusable). Checks that focus changed the look.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w600dp-h400dp-hdpi")
class SliderFocusShotTest {
    @get:Rule val activities = ShotActivities()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun focusedSlider() {
        val activity = activities.launch()
        activity.setContent {
            XrThemeProvider(XrThemes.Additive) {
                Column(Modifier.background(Color.Black).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    var volume by remember { mutableFloatStateOf(0.4f) }
                    var level by remember { mutableFloatStateOf(0.6f) }
                    XrSlider("Volume", volume, { volume = it }, Modifier.width(360.dp), valueText = "${(volume * 100).toInt()} %")
                    XrSlider("Level", level, { level = it }, Modifier.width(360.dp), steps = 4)
                }
            }
        }
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        val root: View = activity.findViewById(android.R.id.content)
        val before = draw(root)
        assertTrue(root.isInTouchMode)
        val impl = View::class.java.getMethod("getViewRootImpl").invoke(root)
        impl.javaClass.getDeclaredMethod("ensureTouchMode", Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(impl, false)
        looper.idle()
        val after = draw(root)
        assertTrue("focus did not change the look", !before.sameAs(after))
        File(dir, "slider-focused.png").outputStream().use { crop(after).compress(Bitmap.CompressFormat.PNG, 100, it) }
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
