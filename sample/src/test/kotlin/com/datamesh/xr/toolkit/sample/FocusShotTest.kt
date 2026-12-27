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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.theme.XrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.ui.PressableButton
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
 * `focus-<preset>.png`: three pressable buttons in each preset, the first with real keyboard / D-pad focus (the window
 * leaves touch mode as on the first key press, and focuses its first focusable). Checks that focus changed the look.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w600dp-h400dp-hdpi")
class FocusShotTest {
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
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        // The focused one first: TONAL, as FILLED already has an accent edge.
                        PressableButton(cmd("Edit", Icons.Rounded.Edit, CommandStyle.TONAL), PressVisual.IDLE)
                        PressableButton(cmd("Confirm", Icons.Rounded.Check, CommandStyle.FILLED), PressVisual.IDLE)
                        PressableButton(cmd("Back", Icons.Rounded.Close, CommandStyle.TEXT), PressVisual.IDLE)
                    }
                }
            }
        }
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        val root: View = activity.findViewById(android.R.id.content)
        val before = draw(root)
        // The window starts in touch mode, where clickables never take focus.
        assertTrue(root.isInTouchMode)
        // What the window does on the first key press: leave touch mode (which focuses the first focusable).
        val impl = View::class.java.getMethod("getViewRootImpl").invoke(root)
        impl.javaClass.getDeclaredMethod("ensureTouchMode", Boolean::class.javaPrimitiveType).apply { isAccessible = true }.invoke(impl, false)
        looper.idle()
        val after = draw(root)
        assertTrue("${theme.name}: focus did not change the look", !before.sameAs(after))
        File(dir, "focus-${theme.name}.png").outputStream().use { crop(after).compress(Bitmap.CompressFormat.PNG, 100, it) }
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
