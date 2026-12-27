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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.input.InputModality
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer

/**
 * Renders [ModalityDemo] on the frame clock: `modality-mouse.png` 4.0 s in (the mouse took over from the hand after
 * the hold, so the hand-menu screen shows the dock). Follows the active modality through the script: the hand, the
 * mouse, no switch for the single voice command, the controller, the D-pad.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w720dp-h560dp-hdpi")
class ModalityShotTest {
    @get:Rule val activities = ShotActivities()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun script() {
        ShadowChoreographer.setPaused(true)
        var active: InputModality? = null
        val activity = activities.launch()
        activity.setContent { Box(Modifier.size(720.dp, 560.dp).background(Color.Black)) { ModalityDemo(onActive = { active = it }) } }
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        var t = 0L
        fun runTo(ms: Long) { while (t < ms) { Thread.sleep(16); looper.idleFor(Duration.ofMillis(33)); t += 33 } }
        val root: View = activity.findViewById(android.R.id.content)
        runTo(2_000); assertEquals(InputModality.HAND_POKE, active)
        runTo(3_000); assertEquals("still within the hold", InputModality.HAND_POKE, active)
        runTo(4_000); assertEquals(InputModality.MOUSE, active)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) }
        File(dir, "modality-mouse.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        runTo(5_450); assertEquals("one voice command does not switch", InputModality.MOUSE, active)
        runTo(7_000); assertEquals(InputModality.CONTROLLER, active)
        runTo(9_500); assertEquals(InputModality.FOCUS, active)
        ShadowChoreographer.setPaused(false)
    }
}
