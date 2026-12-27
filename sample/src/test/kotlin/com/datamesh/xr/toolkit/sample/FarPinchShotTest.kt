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
import java.time.Duration
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders [FarPinchDemo] to PNGs on the JVM (Robolectric native graphics), as [GalleryShotTest] does: the auto-play
 * loop runs on the simulator's clock and is captured about 2.85 s in ("Confirm" selected, the second panel button
 * pinched), 7.15 s in (the ray pinching a hand-menu button) and 8.7 s in (after the loop wrapped: the hand-menu
 * command selected, the first panel button about to be pinched again). One activity for all three: when this class
 * built a second activity, that one rendered without simulated hands (observed; likely the first one's ticker still
 * running). Checks that
 * it renders content; no golden images.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w720dp-h900dp-hdpi")
class FarPinchShotTest {
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun panelAndHandMenu() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        activity.setContent { Box(Modifier.size(720.dp, 900.dp).background(Color.Black)) { FarPinchDemo() } }
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        // The simulator's ticker waits on the main looper (startSimHands) and its clock reads the looper's virtual
        // uptime, so idling the looper drives both; the short sleep only keeps other real-time work from falling behind.
        var t = 0L
        fun runTo(ms: Long) { while (t < ms) { Thread.sleep(33); looper.idleFor(Duration.ofMillis(33)); t += 33 } }
        val root: View = activity.findViewById(android.R.id.content)
        runTo(2_850); shoot(root, "far-pinch-demo.png")
        runTo(7_150); shoot(root, "far-pinch-hand-menu.png")
        runTo(8_700); shoot(root, "far-pinch-loop.png")
        // Stop the simulator's ticker and let its last resumptions run, so no work is left in flight for the next test
        // class in this JVM (a dispatch cut off by Robolectric's reset stalls later Compose effects).
        controller.pause().stop().destroy()
        repeat(5) { Thread.sleep(50); looper.idleFor(Duration.ofMillis(50)) }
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
