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
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationPhase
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

/** [ManipulationDemo] with its constraint checkboxes: Slide flat and Face me on during the near grab. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w720dp-h1000dp-hdpi")
class ManipulationConstraintsShotTest {
    @get:Rule val activities = ShotActivities()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val on = setOf(SampleConstraint.SLIDE_FLAT, SampleConstraint.FACE_ME)

    @Test fun slideFlatAndFaceMe() {
        val activity = activities.launch()
        activity.setContent {
            Box(Modifier.size(720.dp, 1000.dp).background(Color.Black)) {
                ManipulationDemo(startAtMs = 2_600, autoPlay = false, constraintToggles = true, constraints = on)
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        assertTrue("the demo rendered nothing", bmp.width > 200 && bmp.height > 200)
        File(dir, "manipulation-constraints.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun theCubeSlidesAtItsHeightAndFacesTheEye() {
        val scene = ManipulationScene().also { it.constraints = on; it.reset(); it.runScript(2_600) }
        val s = scene.state
        assertEquals(ManipulationPhase.NEAR, s.phase)
        val home = scene.home.pose.position
        val p = s.transform.pose.position
        assertEquals(home.y, p.y, 1e-4f)
        assertTrue(p.distanceTo(home) > 0.03f)
        val face = s.transform.pose.rotation.rotate(Vec3(0f, 0f, 1f))
        val toEye = Vec3(-p.x, 0f, -p.z).normalized()
        assertEquals(1f, face dot toEye, 1e-3f)
    }
}
