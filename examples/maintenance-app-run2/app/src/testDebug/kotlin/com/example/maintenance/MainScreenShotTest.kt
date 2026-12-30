// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders [MainScreen] on the JVM (Robolectric, native graphics) with the hand menu raised by simulated hands, and
 * writes `main-screen.png` (and the step shots) to build/screenshots (or -Pscreenshots=<dir>). Open the image after changing the UI.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1000dp-h480dp-hdpi")
class MainScreenShotTest {
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    // tutorial:k1-shot begin
    @Test fun dockAndHandMenu() {
        val sim = SimHands(buttonCount = 3)
        sim.command("palm_up:left")
        sim.step(1_000)
        assertTrue(sim.menu.shown)

        val withMenu = render("main-screen.png") { Screen(sim.menu, procedure()) }
        val dockOnly = render(null) { Screen(HandMenuEngine.HandMenuState(), procedure()) }
        val changed = withMenu.pixels().zip(dockOnly.pixels()).count { (a, b) -> a != b }
        assertTrue("the hand menu is not drawn ($changed pixels differ)", changed > 5_000)
    }

    /** Two steps confirmed and the third shown, as after two Confirms. */
    @Test fun aStepConfirmed() {
        val procedure = procedure().apply { confirm(); confirm(); back() }
        render("step-confirmed.png") { Screen(HandMenuEngine.HandMenuState(), procedure) }
    }

    /** Every step confirmed. */
    @Test fun procedureComplete() {
        val procedure = procedure().apply { repeat(steps.size) { confirm() } }
        render("procedure-complete.png") { Screen(HandMenuEngine.HandMenuState(), procedure) }
    }

    private fun procedure() = MaintenanceProcedure(benchViceSteps(RuntimeEnvironment.getApplication().resources))
    // tutorial:k1-shot end

    @Composable
    private fun Screen(menu: HandMenuEngine.HandMenuState, procedure: MaintenanceProcedure) {
        // A dark backdrop for viewing the image only; the app itself draws no full-screen background.
        Box(Modifier.fillMaxSize().background(Color(0xFF202020))) {
            StarterTheme {
                MainScreen(
                    appCommands(procedure), menu, procedure, ModelStatus.NO_XR,
                    listening = false, voiceAvailable = true, onListen = {},
                )
            }
        }
    }

    private fun render(save: String?, content: @Composable () -> Unit): Bitmap {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controller.get().setContent { content() }
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = controller.get().findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        save?.let { name -> File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        controller.pause().stop().destroy()
        return bmp
    }

    private fun Bitmap.pixels(): List<Int> =
        IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }.toList()
}
