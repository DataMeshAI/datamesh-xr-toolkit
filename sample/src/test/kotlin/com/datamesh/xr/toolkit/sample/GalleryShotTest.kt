// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import com.datamesh.xr.toolkit.theme.XrThemes
import java.io.File
import java.time.Duration
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders [ComponentGallery] to PNGs on the JVM (Robolectric native graphics), with no emulator: the README
 * screenshots. Images go to the `screenshots.dir` system property (build/screenshots by default). The test checks
 * that rendering works and produces content; it does not compare against golden images, which differ across hosts.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1500dp-h2300dp-hdpi")
class GalleryShotTest {
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun bothThemesOnBlack() = shoot("gallery.png") { ComponentGallery() }

    @Test fun mrtk3StyleOnGrey() = shoot("mrtk3-style-grey.png") {
        ComponentGallery(background = Color(0xFF808080), themes = listOf(XrThemes.Mrtk3Style))
    }

    @Test fun handMenuDemo() = shoot("hand-menu-demo.png", settleMs = 1_500) {
        Box(Modifier.size(720.dp, 900.dp).background(Color.Black)) { HandMenuDemo(startWithPalmUp = true) }
    }

    private fun shoot(name: String, settleMs: Long = 0, crop: Boolean = true, content: @Composable () -> Unit) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { content() }
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        // Let time-based logic (the simulated hand's animation, the palm-up dwell) run. The simulator's ticker waits on
        // the main looper (startSimHands) and its clock reads the looper's virtual uptime, so idling the looper drives
        // both; the short sleep only keeps other real-time work (Compose's) from falling behind.
        var t = 0L
        while (t < settleMs) { Thread.sleep(33); looper.idleFor(Duration.ofMillis(33)); t += 33 }
        val root: View = activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        val out = if (crop) cropToContent(bmp) else bmp
        assertTrue("the gallery rendered nothing", out.width > 200 && out.height > 200)
        File(dir, name).outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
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
