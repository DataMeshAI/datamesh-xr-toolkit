// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.input.PanelMapping
import com.datamesh.xr.toolkit.input.PokeStateMachine
import com.datamesh.xr.toolkit.math.RectDp
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.theme.XrThemes
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer

/**
 * Renders [ControlsGallery] (every control in every state, both presets) to `controls.png` on the JVM, as
 * [GalleryShotTest] does for the component gallery. Checks that it renders content; no golden-image comparison.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1500dp-h2300dp-hdpi")
class ControlsShotTest {
    @get:Rule val activities = ShotActivities()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun everyControlInBothThemes() = shoot("controls.png") { ControlsGallery() }

    @Test fun highContrastAndPassthrough() = shoot("controls-high-contrast.png") {
        ControlsGallery(background = Color(0xFF6E6A64), themes = listOf(XrThemes.HighContrast, XrThemes.Passthrough))
    }

    /** The whole demo screen (live controls, voice field, poke button) composes and draws; not used by the docs. */
    @Test fun liveDemo() = shoot("controls-demo.png") {
        Box(Modifier.size(1400.dp, 2200.dp).background(Color.Black)) { ControlsDemo() }
    }

    /** The scripted fingertip clicks the poked control exactly once. */
    @Test fun simulatedPokeClicksOnce() {
        val mapping = PanelMapping(0f, 0f, metresPerDp = 0.001f)
        val rect = RectDp(10f, 10f, 106f, 106f)
        val centre = mapping.toLocal(rect.centerX, rect.centerY)
        val poke = PokeStateMachine()
        val clicks = (0..60).count { f -> poke.update(Vec3(centre.x, centre.y, pokeDepthAt(f / 60f)), mapping.buttons(listOf(rect)), f * 20L).clicked == 0 }
        assertEquals(1, clicks)
    }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        // The indeterminate progress bar animates forever. With the choreographer running free, idle() kept drawing
        // frames for hours of virtual time (minutes of real time per shot); paused, frames run only as the test moves
        // the clock, and the bar is drawn [SweepMs] into its sweep.
        ShadowChoreographer.setPaused(true)
        val activity = activities.launch()
        activity.setContent { content() }
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        // The short sleep lets Compose's work on other threads keep up with the clock, as in FeedbackShotTest.
        var t = 0L
        while (t < SweepMs) { Thread.sleep(5); looper.idleFor(Duration.ofMillis(10)); t += 10 }
        val root: View = activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        val out = cropToContent(bmp)
        assertTrue("the controls rendered nothing", out.width > 600 && out.height > 600)
        File(dir, name).outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        /** How far into its 1.4 s sweep the indeterminate progress bar is drawn. */
        const val SweepMs = 300L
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
