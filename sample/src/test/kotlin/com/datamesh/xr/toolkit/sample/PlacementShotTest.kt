// Copyright 2026 The DataMesh XR Toolkit Authors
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
import com.datamesh.xr.toolkit.anchors.AnchorTracking
import com.datamesh.xr.toolkit.solvers.TapToPlace
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders [PlacementDemo] at points of its script to PNGs (Robolectric native graphics, as [GalleryShotTest] does),
 * and checks the script's states on the plain scene.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w720dp-h1000dp-hdpi")
class PlacementShotTest {
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun pinnedMenuWhileTheHeadWalksAway() = shoot("placement-pinned.png", 6_500)

    @Test fun placingAlongTheRay() = shoot("placement-placing.png", 11_500)

    @Test fun anchoredContentStaysAsTheHeadMoves() = shoot("placement-anchored.png", 15_500)

    @Test fun scriptReachesEachState() {
        fun sceneAt(ms: Long) = PlacementScene().also { it.reset(); it.runScript(ms) }
        sceneAt(6_500).let { assertTrue(it.menu.pinned) }
        sceneAt(11_500).let { assertEquals(TapToPlace.Phase.PLACING, it.tap.phase) }
        val placed = sceneAt(13_000)
        assertEquals(TapToPlace.Phase.PLACED, placed.tap.phase)
        val at = placed.tap.pose!!.position
        val later = sceneAt(16_000)
        assertEquals(at.x, later.tap.pose!!.position.x, 1e-4f)
        assertEquals(at.z, later.tap.pose!!.position.z, 1e-4f)
        assertEquals(AnchorTracking.PAUSED, sceneAt(17_000).tap.tracking)
        assertEquals(AnchorTracking.TRACKING, sceneAt(18_000).tap.tracking)
    }

    private fun shoot(name: String, atMs: Long) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            Box(Modifier.size(720.dp, 1000.dp).background(Color.Black)) { PlacementDemo(startAtMs = atMs, autoPlay = false) }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        assertTrue("the demo rendered nothing", bmp.width > 200 && bmp.height > 200)
        File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
