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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.theme.XrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.ui.XrFocusList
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
 * `focus-list-<preset>.png`: an [XrFocusList] of four commands (one disabled) in each preset, the second focused by
 * `initialFocus` (the list takes focus on its own, in touch mode too). `focus-list-demo.png`: [FocusListDemo] 3.5 s
 * into its script, after it moved down twice and ran the third command once (the row of step commands above has no
 * focus). `focus-row-demo.png`: 11.5 s in, after focus moved up to the row and ran its third command.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w600dp-h640dp-hdpi")
class FocusListShotTest {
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
                    XrFocusList(listOf(
                        cmd("Confirm", Icons.Rounded.Check, CommandStyle.FILLED),
                        cmd("Edit", Icons.Rounded.Edit, CommandStyle.TONAL),
                        cmd("Disabled", Icons.Rounded.Warning, CommandStyle.TONAL, enabled = false),
                        cmd("Back", Icons.Rounded.Close, CommandStyle.TEXT),
                    ), Modifier.width(280.dp), initialFocus = 1)
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.findViewById(android.R.id.content)
        // Nothing left touch mode: the list took focus itself.
        assertTrue(root.isInTouchMode)
        File(dir, "focus-list-${theme.name}.png").outputStream().use { crop(draw(root)).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun demo() {
        ShadowChoreographer.setPaused(true)
        val runs = mutableListOf<String>()
        val activity = activities.launch()
        activity.setContent { Box(Modifier.size(600.dp, 640.dp).background(Color.Black)) { FocusListDemo(onRun = { runs += it }) } }
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        var t = 0L
        fun runTo(ms: Long) { while (t < ms) { Thread.sleep(33); looper.idleFor(Duration.ofMillis(33)); t += 33 } }
        val root: View = activity.findViewById(android.R.id.content)
        runTo(3_500)
        assertEquals(listOf("Edit"), runs)
        File(dir, "focus-list-demo.png").outputStream().use { draw(root).compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Up past the list's start moved focus to the row; there, right twice and confirm ran its third command.
        runTo(11_500)
        assertEquals(listOf("Edit", "Next step"), runs)
        File(dir, "focus-row-demo.png").outputStream().use { draw(root).compress(Bitmap.CompressFormat.PNG, 100, it) }
        runTo(17_500)
        assertEquals("one confirm of each per loop", listOf("Edit", "Next step", "Edit"), runs)
        ShadowChoreographer.setPaused(false)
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
