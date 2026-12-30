// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The whole app off Android XR (no session: the cards alone), on the JVM. Each view passes the pre-display check for
 * industrial glasses on the Aura profile and is drawn with the synthetic data; the buttons move between the views.
 * Writes `pump-alarm*.png` to build/screenshots (or -Pscreenshots=<dir>): open them after changing the UI.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w600dp-h900dp-hdpi")
class PumpAppTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    private fun showApp() {
        rule.setContent {
            // A dark backdrop for viewing the image only: on the glasses black is transparent.
            Box(Modifier.background(Color.Black)) { PumpAlarmApp(clock = { 10L * 60_000L }, updateMs = null) }
        }
        rule.waitUntil(10_000) { rule.onAllNodes(hasText("Pump B temperature high", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun theOverviewIsShownWithTheSyntheticData() {
        showApp()
        // The placeholder is filled from the data: pump B at ten minutes.
        val celsius = FakeDataSource(10L * 60_000L).sample(10L * 60_000L).getValue(Pump.B.temp).text
        rule.onNodeWithText("Pump B temperature high: $celsius °C").assertExists()
        rule.onNodeWithText("Details").assertExists()
        rule.onNodeWithText("Device: not Android XR").assertExists()
        shoot("pump-alarm.png")
    }

    @Test fun theButtonsMoveBetweenTheViews() {
        showApp()
        go("Details", "Outlet temperature")
        rule.onNodeWithText("Rising for the last 30 minutes").assertExists()   // the trend's fallback
        shoot("pump-alarm-details.png")
        go("Sensor location", "Temperature sensor")
        rule.onNodeWithText("Position is indicative").assertExists()
        shoot("pump-alarm-sensor.png")
        go("Back", "Details")
        go("Fill in record", "Add note")
        shoot("pump-alarm-record.png")
        go("Add note", "Done")
        go("Done", "Add note")
        go("Back", "Details")
    }

    @Test fun aTapDoesNotSubmitTheRecord() {
        showApp()
        go("Fill in record", "Submit")
        rule.onNodeWithText("Submit").performClick()   // held to confirm: a tap does nothing
        rule.waitForIdle()
        rule.onAllNodes(hasText("submitted", substring = true)).assertCountEquals(0)
    }

    /** Presses the button labelled [label] and waits for a view that shows [expect]. */
    private fun go(label: String, expect: String) {
        rule.onNodeWithText(label).performClick()
        rule.waitUntil(10_000) { rule.onAllNodes(hasText(expect, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun shoot(name: String) {
        rule.waitForIdle()
        val root: View = rule.activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        var right = 0; var bottom = 0
        for (y in 0 until bmp.height step 4) for (x in 0 until bmp.width step 4) {
            if (bmp.getPixel(x, y) ushr 24 != 0) { if (x > right) right = x; if (y > bottom) bottom = y }
        }
        val out = Bitmap.createBitmap(bmp, 0, 0, (right + 4).coerceAtMost(bmp.width), (bottom + 4).coerceAtMost(bmp.height))
        assertTrue("$name rendered nothing", out.width > 200 && out.height > 200)
        File(dir, name).outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
