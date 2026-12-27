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
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.manipulation.BoundsHandleKind
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationPhase
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders [ManipulationDemo] at points of its script to PNGs (Robolectric native graphics, as [GalleryShotTest] does),
 * and checks the script's states on the plain scene.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w720dp-h1000dp-hdpi")
class ManipulationShotTest {
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private fun sceneAt(ms: Long) = ManipulationScene().also { it.reset(); it.runScript(ms) }

    @Test fun oneHandMovesAndTurns() = shoot("manipulation-near.png", 2_600)

    @Test fun cornerHandleScales() = shoot("manipulation-scale-handle.png", 7_000)

    @Test fun edgeHandleTurns() = shoot("manipulation-rotate-handle.png", 10_200)

    @Test fun twoHandsScale() = shoot("manipulation-two-hands.png", 15_200)

    @Test fun scriptReachesEachState() {
        val home = ManipulationScene().home
        sceneAt(2_600).state.let {
            assertEquals(ManipulationPhase.NEAR, it.phase)
            assertTrue(it.transform.pose.position.distanceTo(home.pose.position) > 0.03f)
        }
        val moved = sceneAt(4_000)
        assertEquals(ManipulationPhase.IDLE, moved.state.phase)
        assertFalse(moved.adjusting)
        assertTrue(sceneAt(4_700).adjusting)
        sceneAt(7_000).state.let {
            assertEquals(ManipulationPhase.HANDLE, it.phase)
            assertEquals(BoundsHandleKind.SCALE, it.handle?.kind)
        }
        val scaled = sceneAt(7_900).state.transform.scale
        assertEquals(0.75f, scaled, 0.05f)
        sceneAt(10_200).state.let { assertEquals(BoundsHandleKind.ROTATE, it.handle?.kind) }
        val turned = sceneAt(11_000).state.transform
        val before = sceneAt(8_800).state.transform
        val f0 = before.pose.rotation.rotate(Vec3.FORWARD); val f1 = turned.pose.rotation.rotate(Vec3.FORWARD)
        assertEquals(Math.cos(Math.toRadians(50.0)).toFloat(), f0 dot f1, 0.05f)
        assertEquals(scaled, turned.scale, 1e-3f)
        assertFalse(sceneAt(12_300).adjusting)
        sceneAt(15_200).state.let { assertEquals(ManipulationPhase.TWO_HANDED, it.phase) }
        assertTrue(sceneAt(15_900).state.transform.scale > scaled * 1.2f)
        assertEquals(ManipulationPhase.IDLE, sceneAt(17_500).state.phase)
    }

    private fun shoot(name: String, atMs: Long) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            Box(Modifier.size(720.dp, 1000.dp).background(Color.Black)) { ManipulationDemo(startAtMs = atMs, autoPlay = false) }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        assertTrue("the demo rendered nothing", bmp.width > 200 && bmp.height > 200)
        File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
