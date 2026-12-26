// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders [ControlsGallery] (every control in every state, both presets) to `controls.png` on the JVM, as
 * [GalleryShotTest] does for the component gallery. Checks that it renders content; no golden-image comparison.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1500dp-h2300dp-hdpi")
class ControlsShotTest {
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun everyControlInBothThemes() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { ControlsGallery() }
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        val out = cropToContent(bmp)
        assertTrue("the controls rendered nothing", out.width > 600 && out.height > 600)
        File(dir, "controls.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The gallery wraps its content; cut off the empty (transparent) rest of the window. */
    private fun cropToContent(bmp: Bitmap): Bitmap {
        var right = 0; var bottom = 0
        for (y in 0 until bmp.height step 4) for (x in 0 until bmp.width step 4) {
            if (bmp.getPixel(x, y) ushr 24 != 0) { if (x > right) right = x; if (y > bottom) bottom = y }
        }
        return Bitmap.createBitmap(bmp, 0, 0, (right + 4).coerceAtMost(bmp.width), (bottom + 4).coerceAtMost(bmp.height))
    }
}
