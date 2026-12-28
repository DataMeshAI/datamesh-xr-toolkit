// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.datamesh.xr.toolkit.theme.AdditiveColors
import java.io.File
import java.time.Duration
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
 * The sample's frame ([SampleShell]) with every tab, as a headset's main panel lays it out: landscape, about 1100 x 690 dp
 * (a headset panel at its content scale, [xrContentScale]). `shell-<n>.png` in the `screenshots.dir` directory; open them
 * to check that the tab rail shows every tab and no content is cut off. Checks that something rendered.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1100dp-h690dp-mdpi")
class ShellShotTest {
    @get:Rule val activities = ShotActivities()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun everyTab() {
        for (i in SampleTabs.indices) shoot(i, "shell-%02d.png".format(i))
    }

    /** A phone held upright keeps the tab row on top. */
    @Config(qualifiers = "w411dp-h891dp-hdpi")
    @Test fun phone() = shoot(4, "shell-phone.png")

    private fun shoot(tab: Int, name: String) {
        // Frames only as the clock moves (as in FeedbackShotTest), so the demos' auto-play loops cannot spin the looper.
        ShadowChoreographer.setPaused(true)
        val activity = activities.launch()
        activity.setContent {
            MaterialTheme(colorScheme = AdditiveColors.scheme) {
                SampleShell(tab, {}, Modifier.fillMaxSize().background(Color.Black), modeBar = { Text("Simulated · Device · Diagnostics") }) { t, m ->
                    t.content(m)
                }
            }
        }
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        repeat(30) { Thread.sleep(33); looper.idleFor(Duration.ofMillis(33)) }
        val root: View = activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        assertTrue("$name rendered nothing", bmp.width > 300 && bmp.height > 300)
        File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        ShadowChoreographer.setPaused(false)
    }
}
