// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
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
 * The whole debug app: [MainActivity] starts, takes an adb command through its broadcast receiver, and its simulated
 * hands raise the hand menu (more of the screen is drawn than before the command).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1000dp-h480dp-hdpi")
class MainActivityTest {
    @Test fun palmUpOverAdbRaisesTheHandMenu() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val looper = shadowOf(Looper.getMainLooper())
        looper.idleFor(Duration.ofMillis(500))
        val before = activity.drawn()

        activity.sendBroadcast(Intent("${activity.packageName}.SIM_HAND").putExtra("cmd", "palm_up:left"))
        repeat(30) { looper.idleFor(Duration.ofMillis(50)) }
        val after = activity.drawn()
        controller.pause().stop().destroy()

        val changed = before.indices.count { before[it] != after[it] }
        assertTrue("the hand menu did not appear ($changed pixels changed)", changed > 5_000)
    }

    private fun android.app.Activity.drawn(): IntArray {
        val root: View = findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        return IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
    }
}
