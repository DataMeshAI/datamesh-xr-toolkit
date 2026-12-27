// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.diagnostics

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The diagnostics readout: its lines, TalkBack semantics, the hoisted toggle, and the collecting state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class XrDiagnosticsPanelTest {
    @get:Rule val rule = createComposeRule()

    private val labels = XrDiagnosticsLabels(
        fps = "FPS", frame = "Frame", p95 = "p95", heap = "Heap", native = "Native", thermal = "Thermal",
        milliseconds = "ms", megabytes = "MB", expanded = "expanded", collapsed = "collapsed",
        thermalLevel = { it.name.lowercase() },
    )
    private val mb = 1024L * 1024L
    private val sample = XrDiagnostics(
        FrameTimes(fps = 59.94f, meanFrameMs = 16.68f, p95FrameMs = 21.04f, maxFrameMs = 33f, frames = 120),
        MemoryStats(javaHeapUsedBytes = 42 * mb, javaHeapMaxBytes = 256 * mb, nativeHeapBytes = 12 * mb),
        ThermalLevel.MODERATE,
    )

    @Test fun linesAreFormattedWithoutLocale() {
        assertEquals(listOf("FPS 59.9"), diagnosticsLines(sample, labels, expanded = false).map { it.text })
        val lines = diagnosticsLines(sample, labels, expanded = true)
        assertEquals(
            listOf("FPS 59.9", "Frame 16.7 ms", "p95 21.0 ms", "Heap 42/256 MB", "Native 12 MB", "Thermal moderate"),
            lines.map { it.text },
        )
        assertEquals(ThermalLevel.MODERATE, lines.last().thermal)
        val noNative = diagnosticsLines(sample.copy(memory = sample.memory.copy(nativeHeapBytes = null)), labels, true)
        assertTrue(noNative.none { it.text.startsWith("Native") })
    }

    @Test fun toggleIsAButtonWithItsState() {
        var expanded by mutableStateOf(false)
        rule.setContent { XrDiagnosticsPanel(sample, labels, expanded, { expanded = it }) }
        val node = rule.onNodeWithText("FPS 59.9")
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assert(hasStateDescription("collapsed"))
            .assertHeightIsAtLeast(48.dp)
        node.performClick()
        rule.waitForIdle()
        assertTrue(expanded)
        rule.onNodeWithText("Thermal moderate", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("FPS 59.9").assert(hasStateDescription("expanded"))
    }

    @Test fun rememberXrDiagnosticsReadsTheProbe() {
        var started = 0
        var stopped = 0
        val probe = object : DiagnosticsProbe {
            override fun memory() = MemoryStats(1 * mb, 2 * mb, null)
            override fun thermal() = ThermalLevel.SEVERE
            override fun start() { started++ }
            override fun stop() { stopped++ }
        }
        // The collector asks for every frame, so Compose never idles on its own: drive the clock by hand.
        rule.mainClock.autoAdvance = false
        var show by mutableStateOf(true)
        var seen: XrDiagnostics? = null
        rule.setContent { if (show) { seen = rememberXrDiagnostics(probe, sampleMs = 0L).value } }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        assertEquals(ThermalLevel.SEVERE, seen?.thermal)
        assertEquals(1 * mb, seen?.memory?.javaHeapUsedBytes)
        assertTrue("frames counted", (seen?.frames?.frames ?: 0) > 0)
        show = false
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
        assertEquals(1, started)
        assertEquals(1, stopped)
    }
}
