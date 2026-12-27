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
import com.datamesh.xr.toolkit.math.Vec3
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** [SolversDemo]'s chain view: follow, snap to a wall, face the user. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w720dp-h1000dp-hdpi")
class SolverChainShotTest {
    @get:Rule val activities = ShotActivities()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private fun sceneAt(ms: Long) = SolversScene().also { it.reset(); it.runScript(ms) }

    @Test fun headTurnedRightContentOnTheSideWall() {
        val activity = activities.launch()
        activity.setContent {
            Box(Modifier.size(720.dp, 1000.dp).background(Color.Black)) {
                SolversDemo(startAtMs = 2_400, autoPlay = false, chainToggle = true, showChain = true)
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        assertTrue("the demo rendered nothing", bmp.width > 200 && bmp.height > 200)
        File(dir, "solvers-chain.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun theChainSnapsToTheWallsAndFloatsWhereThereAreNone() {
        // Looking straight ahead: on the wall ahead, facing back at the eye.
        val ahead = sceneAt(16).chainPose
        assertEquals(-1.58f, ahead.position.z, 0.01f)
        assertEquals(1f, ahead.rotation.rotate(Vec3(0f, 0f, 1f)).z, 1e-3f)
        // Turned well to the right (and held long enough to settle): on the right-hand wall.
        val right = sceneAt(3_000)
        assertTrue(right.headYawDeg < -70f)
        assertEquals(0.98f, right.chainPose.position.x, 0.03f)
        // Turned round behind (no wall there): 1.2 m from the eye at the follow spot.
        val behind = sceneAt(8_000)
        assertTrue(behind.headYawDeg > 100f)
        assertEquals(1.2f, behind.chainPose.position.distanceTo(Vec3(0f, 1.6f, 0f)), 0.05f)
    }
}
