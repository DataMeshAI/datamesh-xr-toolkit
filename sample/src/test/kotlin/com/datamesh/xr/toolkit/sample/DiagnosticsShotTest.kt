// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.ui.diagnostics.FrameTimes
import com.datamesh.xr.toolkit.ui.diagnostics.MemoryStats
import com.datamesh.xr.toolkit.ui.diagnostics.ThermalLevel
import com.datamesh.xr.toolkit.ui.diagnostics.XrDiagnostics
import com.datamesh.xr.toolkit.ui.diagnostics.XrDiagnosticsPanel
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the diagnostics panel the sample overlays on every tab (the Diagnostics switch) to a PNG on the JVM: fixed
 * values, expanded and collapsed, in each theme preset, with the thermal line in the warning and failure colours.
 * Checks that it renders content; no golden images.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w720dp-h900dp-hdpi")
class DiagnosticsShotTest {
    @get:Rule val activities = ShotActivities()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }
    private val mb = 1024L * 1024L

    @Test fun panelInEveryPreset() {
        val activity = activities.launch()
        activity.setContent {
            val labels = sampleDiagnosticsLabels()
            Column(Modifier.size(720.dp, 900.dp).background(Color.Black).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // The four presets this shot has always shown (one thermal level each).
                listOf(XrThemes.Additive, XrThemes.Mrtk3Style, XrThemes.HighContrast, XrThemes.Passthrough).forEachIndexed { i, theme ->
                    val d = XrDiagnostics(
                        FrameTimes(fps = 89.6f - i * 15, meanFrameMs = 11.2f + i * 2, p95FrameMs = 14.9f + i * 4, maxFrameMs = 40f, frames = 120),
                        MemoryStats(javaHeapUsedBytes = (38 + i) * mb, javaHeapMaxBytes = 512 * mb, nativeHeapBytes = 61 * mb),
                        listOf(ThermalLevel.NONE, ThermalLevel.LIGHT, ThermalLevel.MODERATE, ThermalLevel.SEVERE)[i],
                    )
                    XrThemeProvider(theme) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            XrDiagnosticsPanel(d, labels, expanded = true, onExpandedChange = {})
                            XrDiagnosticsPanel(d, labels, expanded = false, onExpandedChange = {})
                        }
                    }
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        var lit = 0
        for (y in 0 until bmp.height step 8) for (x in 0 until bmp.width step 8) if (bmp.getPixel(x, y) and 0xFFFFFF > 0x202020) lit++
        assertTrue("diagnostics panel rendered nothing", lit > 100)
        File(dir, "diagnostics-panel.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
