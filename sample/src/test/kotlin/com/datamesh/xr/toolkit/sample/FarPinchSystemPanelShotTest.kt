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
import com.datamesh.xr.toolkit.input.FarPointer
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * `far-pinch-system-panel.png`: [FarPinchDemo] with the system panel stand-in, 5.1 s into the loop: the script has
 * dragged the pinched ray off the third button (cancelling the press) and the ray stops at the stand-in. Also checks the
 * stand-in's geometry: it stops a ray aimed at the drag-off point and none aimed at the buttons.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w720dp-h900dp-hdpi")
class FarPinchSystemPanelShotTest {
    @get:Rule val activities = ShotActivities()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun standInStopsTheDraggedRayAndNoButton() {
        val from = Vec3(0.2f, 1.3f, -0.35f)
        fun hit(to: Vec3) = FarPointer().update(Ray3(from, (to - from).normalized()), false,
            listOf(FarPanel.target { true }, SystemPanelStandIn.target), 0L).hit
        for (i in 0 until FarPanel.Count) assertEquals(i, hit(FarPanel.centre(i))!!.button)
        val dragged = hit(SystemPanelStandIn.dragOff)!!
        assertEquals(1, dragged.target)
        assertNull(dragged.button)
    }

    @Test fun shot() {
        val activity = activities.launch()
        activity.setContent { Box(Modifier.size(720.dp, 900.dp).background(Color.Black)) { FarPinchDemo(systemPanel = true) } }
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        var t = 0L
        fun runTo(ms: Long) { while (t < ms) { Thread.sleep(33); looper.idleFor(Duration.ofMillis(33)); t += 33 } }
        val root: View = activity.findViewById(android.R.id.content)
        runTo(5_100)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) }
        File(dir, "far-pinch-system-panel.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
