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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders [SolversDemo] at points of its script to PNGs and checks the script's states on the plain scene. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w720dp-h1000dp-hdpi")
class SolversShotTest {
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun startOfTheLoop() = shoot("solvers-start.png", 200)

    @Test fun farLabelArrowRightAndTable() = shoot("solvers-far.png", 2_850)

    @Test fun targetBehind() = shoot("solvers-behind.png", 9_200)

    @Test fun dwellRingFilling() = shoot("solvers-dwell.png", 1_100)

    @Test fun dwellSelectsTheButtonsLookedAtLongEnough() {
        fun sceneAt(ms: Long) = SolversScene().also { it.reset(); it.runScript(ms) }
        val filling = sceneAt(1_100)
        assertEquals(0 to 0, filling.dwellResult.dwelling)
        assertTrue(filling.dwellResult.progress in 0.3f..0.9f)
        assertEquals(null, filling.selected)
        assertEquals(0, sceneAt(2_000).selected)
        // A glance at the middle button (0.5 s) does not select it.
        val glance = sceneAt(3_300)
        assertEquals(0, glance.selected)
        assertEquals(2, sceneAt(5_000).selected)
        assertEquals(1, sceneAt(9_300).selected)
    }

    @Test fun scriptReachesEachState() {
        fun sceneAt(ms: Long) = SolversScene().also { it.reset(); it.runScript(ms) }
        val start = sceneAt(200)
        assertFalse(start.arrow.outOfView)
        assertEquals(1f, start.size.scale, 0.05f)
        assertEquals(0f, start.magnet.surface!!.normal.z, 1e-4f) // the floor

        val mid = sceneAt(SolversLoopMs / 2)
        assertEquals(4f, mid.size.scale, 0.1f) // 4 m away, four times the authored size
        assertEquals(1f, mid.magnet.surface!!.normal.z, 1e-4f) // the wall

        val right = sceneAt(2_600)
        assertTrue(right.arrow.outOfView)
        assertTrue(right.arrow.x < 0f) // the head turned right, so the target is to the left
        val table = sceneAt(2_850)
        assertNotNull(table.magnet.surface)
        assertEquals(0.75f, table.magnet.surface!!.point.y, 1e-3f)

        // Behind (the head turned left round to 170 degrees): the target is on the right, and stays there.
        val behind = sceneAt(9_200)
        assertTrue(behind.arrow.outOfView)
        assertTrue(behind.arrow.x > 0f)
    }

    private fun shoot(name: String, atMs: Long) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            Box(Modifier.size(720.dp, 1000.dp).background(Color.Black)) { SolversDemo(startAtMs = atMs, autoPlay = false) }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        assertTrue("the demo rendered nothing", bmp.width > 200 && bmp.height > 200)
        File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
