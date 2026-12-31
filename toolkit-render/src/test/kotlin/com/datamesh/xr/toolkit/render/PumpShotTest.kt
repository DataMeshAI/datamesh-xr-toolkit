// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiLevel
import com.datamesh.xr.toolkit.theme.XrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The pump views of conformance/ui (and the fixture with every core node) as the renderer draws them, in the two
 * see-through presets: Additive on black (optical see-through) and Passthrough over a stand-in room (video
 * see-through). Written as `render-<view>-<theme>.png` to the `screenshots.dir` directory. Like the sample's gallery,
 * it checks that something rendered; it does not compare with golden images.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w600dp-h1400dp-hdpi")
class PumpShotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun overviewAdditive() = shoot("pump-overview", XrThemes.Additive)
    @Test fun overviewPassthrough() = shoot("pump-overview", XrThemes.Passthrough)
    @Test fun sensorAdditive() = shoot("pump-sensor", XrThemes.Additive)
    @Test fun sensorPassthrough() = shoot("pump-sensor", XrThemes.Passthrough)
    @Test fun recordAdditive() = shoot("pump-record", XrThemes.Additive)
    @Test fun recordPassthrough() = shoot("pump-record", XrThemes.Passthrough)
    @Test fun allNodesAdditive() = shoot("all-nodes", XrThemes.Additive)
    @Test fun allNodesPassthrough() = shoot("all-nodes", XrThemes.Passthrough)

    private fun shoot(view: String, theme: XrTheme) {
        val doc = XrUiDoc.parse(Pump.json(view)).orThrow()
        val actions = XrActionRegistry()
        for (id in doc.actionIds()) {
            actions.register(if (id == "record.submit") XrAction(id, XrUiConfirm.HOLD, "Submit record") {} else XrAction(id, XrUiConfirm.NONE) {})
        }
        val data = Pump.data().apply {
            set("line.updated", "09:41")
            set("filter.level", "82 %")
            set("line.flow", "12.5")
            set("line.mode", XrUiDatum("Manual", XrUiLevel.WARNING))
            set("line.speed", "1,450")
            set("lights.on", XrUiDatum.of(true))
        }
        lateinit var host: XrUiHost
        val backdrop = if (theme == XrThemes.Passthrough) {
            Modifier.background(Brush.verticalGradient(listOf(Color(0xFFB9B2A6), Color(0xFF6F7377), Color(0xFF3E4246))))
        } else Modifier.background(Color.Black)
        rule.setContent {
            host = rememberTestHost(actions, data)
            XrThemeProvider(theme) {
                Box(backdrop.padding(24.dp)) { XrUiHostContent(host, Modifier.width(420.dp)) }
            }
        }
        rule.runOnIdle { host.submit(doc) }
        rule.waitUntil(5_000) { host.doc != null }
        rule.waitForIdle()
        val root: View = rule.activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        val out = crop(bmp)
        val name = "render-$view-${theme.name}.png"
        assertTrue("$name rendered nothing", out.width > 200 && out.height > 200)
        File(dir, name).outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The content wraps; cut off the empty (transparent) rest of the window. */
    private fun crop(bmp: Bitmap): Bitmap {
        var right = 0; var bottom = 0
        for (y in 0 until bmp.height step 4) for (x in 0 until bmp.width step 4) {
            if (bmp.getPixel(x, y) ushr 24 != 0) { if (x > right) right = x; if (y > bottom) bottom = y }
        }
        return Bitmap.createBitmap(bmp, 0, 0, (right + 4).coerceAtMost(bmp.width), (bottom + 4).coerceAtMost(bmp.height))
    }
}
