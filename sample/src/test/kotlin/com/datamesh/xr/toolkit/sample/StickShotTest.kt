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
 * Renders [StickDemo] to PNGs on the JVM (Robolectric native graphics), like [FeedbackShotTest]: the scripted loop on
 * the frame clock, captured 2.0 s in (the stick dragged right and up) and 5.0 s in (the hold button about two thirds
 * held, its face and ring filling). Checks that it renders content and that by 7.5 s the hold fired once (the second,
 * shorter press cancels); no golden images.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w720dp-h900dp-hdpi")
class StickShotTest {
    @get:Rule val activities = ShotActivities()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun stickAndHold() {
        // With the choreographer paused, frames (and so the script's clock) run only as the test advances the clock.
        ShadowChoreographer.setPaused(true)
        var fired = 0
        val activity = activities.launch()
        activity.setContent { Box(Modifier.size(720.dp, 900.dp).background(Color.Black)) { StickDemo(onConfirm = { fired++ }) } }
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        // The short sleep only keeps other real-time work from falling behind.
        var t = 0L
        fun runTo(ms: Long) { while (t < ms) { Thread.sleep(33); looper.idleFor(Duration.ofMillis(33)); t += 33 } }
        val root: View = activity.findViewById(android.R.id.content)
        runTo(2_000); shoot(root, "stick-drag.png")
        runTo(5_000); shoot(root, "stick-hold.png")
        runTo(7_500)
        assertEquals("the hold fires once per loop, for the long press only", 1, fired)
        ShadowChoreographer.setPaused(false)
    }

    private fun shoot(root: View, name: String) {
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        var lit = 0
        for (y in 0 until bmp.height step 8) for (x in 0 until bmp.width step 8) if (bmp.getPixel(x, y) and 0xFFFFFF > 0x202020) lit++
        assertTrue("$name rendered nothing", lit > 100)
        File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
