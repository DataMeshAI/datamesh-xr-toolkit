// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.interaction.InteractorKind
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

/** The Own controls demo: its scripted loop over the registry, and screenshots at two moments of it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h900dp-hdpi")
class OwnControlsShotTest {
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun theLoopPokesHoversPinchesAndSpeaks() {
        val s = OwnControlsScript()
        val r = s.registry
        s.advanceTo(800)
        assertTrue(r.state(OwnControls.Desk).hoveredBy(InteractorKind.POKE))
        assertTrue(r.state(OwnControls.Desk).pressed)
        s.advanceTo(1_700)
        assertTrue("the poke toggled the desk lamp on", r.state(OwnControls.Desk).toggled)
        assertFalse(r.state(OwnControls.Desk).hovered)
        s.advanceTo(2_800)
        assertTrue(r.state(OwnControls.Hall).selectedBy(InteractorKind.FAR_RAY))
        s.advanceTo(3_200)
        assertFalse("the pinch toggled the hall lamp off", r.state(OwnControls.Hall).toggled)
        s.advanceTo(4_000)
        assertEquals("the disabled porch lamp ignores the ray", setOf<Any>(), r.state(OwnControls.Porch).hoveredBy)
        assertTrue(r.state(OwnControls.Porch).disabled)
        s.advanceTo(5_000)
        assertTrue(r.state(OwnControls.AllOff).heard)
        s.advanceTo(5_500)
        assertFalse(r.state(OwnControls.AllOff).heard)
        assertFalse("all off", r.state(OwnControls.Desk).toggled || r.state(OwnControls.Hall).toggled)
        s.advanceTo(OwnControls.LoopMs + 1_700)
        assertTrue("the loop repeats", r.state(OwnControls.Desk).toggled)
    }

    @Test fun pokeMoment() = shoot("own-controls-poke.png", 800)

    @Test fun pinchMoment() = shoot("own-controls-pinch.png", 2_800)

    private fun shoot(name: String, atMs: Long) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { OwnControlsDemo(Modifier.size(800.dp, 900.dp), atMs = atMs) }
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        assertTrue("rendered nothing", bmp.width > 600 && bmp.height > 600)
        File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
