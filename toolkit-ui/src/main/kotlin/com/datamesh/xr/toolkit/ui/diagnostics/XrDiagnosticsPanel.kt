// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.diagnostics

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrColors
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.xrGlass
import com.datamesh.xr.toolkit.ui.xrMinTargetSize
import java.util.Locale

/**
 * What the diagnostics overlay shows at one moment.
 *
 * @property frames frame timing ([FrameStats]).
 * @property memory memory use.
 * @property thermal the thermal status.
 */
@Immutable
public data class XrDiagnostics(
    val frames: FrameTimes = FrameTimes(),
    val memory: MemoryStats = MemoryStats(),
    val thermal: ThermalLevel = ThermalLevel.UNKNOWN,
)

/**
 * The caller's words for [XrDiagnosticsPanel] (the library ships no user-visible strings). Numbers are formatted by
 * the panel; units follow the number after a space.
 *
 * @property fps the frame-rate label, for example "FPS".
 * @property frame the frame-time label, for example "Frame".
 * @property p95 the 95th-percentile label, for example "p95".
 * @property heap the Java heap label, for example "Heap".
 * @property native the native heap label, for example "Native".
 * @property thermal the thermal label, for example "Thermal".
 * @property milliseconds the millisecond unit, for example "ms".
 * @property megabytes the megabyte unit, for example "MB".
 * @property expanded the state description read out while the panel shows every line, for example "expanded".
 * @property collapsed the state description read out while it shows the frame rate only, for example "collapsed".
 * @property thermalLevel the name of each thermal level, for example "none", "light", "severe".
 */
@Immutable
public data class XrDiagnosticsLabels(
    val fps: String,
    val frame: String,
    val p95: String,
    val heap: String,
    val native: String,
    val thermal: String,
    val milliseconds: String,
    val megabytes: String,
    val expanded: String,
    val collapsed: String,
    val thermalLevel: (ThermalLevel) -> String,
)

/**
 * Collects [XrDiagnostics] while in the composition: every frame's timestamp (`withFrameNanos`) goes into a
 * [FrameStats] of [window] intervals, and every [sampleMs] the state is refreshed with the frame times, [probe]'s
 * memory and its thermal status. While collecting it asks for every frame, so the app keeps rendering at the display
 * rate: show the overlay when you need it, not always.
 *
 * @param probe where memory and thermal status come from, or null for an [AndroidDiagnosticsProbe] on this context.
 * @param sampleMs how often the state changes, milliseconds.
 * @param window how many frame intervals the statistics cover.
 */
@Composable
public fun rememberXrDiagnostics(probe: DiagnosticsProbe? = null, sampleMs: Long = 500L, window: Int = 120): State<XrDiagnostics> {
    val context = LocalContext.current
    val source = probe ?: remember(context) { AndroidDiagnosticsProbe(context) }
    val state = remember { mutableStateOf(XrDiagnostics()) }
    LaunchedEffect(source, sampleMs, window) {
        val stats = FrameStats(window)
        val sampleNanos = sampleMs * 1_000_000L
        var lastSample = Long.MIN_VALUE
        source.start()
        try {
            while (true) {
                withFrameNanos { t ->
                    stats.add(t)
                    if (lastSample == Long.MIN_VALUE || t - lastSample >= sampleNanos) {
                        lastSample = t
                        state.value = XrDiagnostics(stats.snapshot(), source.memory(), source.thermal())
                    }
                }
            }
        } finally {
            source.stop()
        }
    }
    return state
}

/**
 * A small diagnostics readout: frame rate, mean and 95th-percentile frame time, Java and native heap, and thermal
 * status, in monospace digits on the theme's panel. Tapping (or selecting) it toggles between every line and the
 * frame rate alone; the state is hoisted in [expanded]. Thermal status is drawn in the theme's warning colour from
 * MODERATE and its failure colour from SEVERE. Works in every preset, including Additive (light on black).
 *
 * @param diagnostics what to show (see [rememberXrDiagnostics]).
 * @param labels the caller's words.
 * @param expanded whether every line shows, or the frame rate only.
 * @param onExpandedChange called with the new value when the panel is tapped.
 * @param modifier modifier for the panel.
 */
@Composable
public fun XrDiagnosticsPanel(
    diagnostics: XrDiagnostics,
    labels: XrDiagnosticsLabels,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val theme = LocalXrTheme.current
    val colors = theme.colors
    val lines = diagnosticsLines(diagnostics, labels, expanded)
    val style = XrType.Meta.copy(fontFamily = FontFamily.Monospace)
    Column(
        modifier
            .xrMinTargetSize()
            .xrGlass(colors.panel, theme.shapes.button, colors, theme.shapes.edgeWidth)
            .clickable(role = Role.Button) { onExpandedChange(!expanded) }
            .semantics { stateDescription = if (expanded) labels.expanded else labels.collapsed }
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .width(if (expanded) 220.dp else 120.dp),
    ) {
        for (line in lines) Text(line.text, style = style, color = lineColor(line.thermal, colors))
    }
}

/** One line of the readout; [thermal] is set on the thermal line, for its colour. */
internal data class DiagnosticsLine(val text: String, val thermal: ThermalLevel? = null)

/** The readout's lines: the frame rate only, or every line when [expanded]. Locale-independent digits. */
internal fun diagnosticsLines(d: XrDiagnostics, l: XrDiagnosticsLabels, expanded: Boolean): List<DiagnosticsLine> {
    fun f1(v: Float) = String.format(Locale.ROOT, "%.1f", v)
    fun mb(bytes: Long) = (bytes + 512 * 1024) / (1024 * 1024)
    val fps = DiagnosticsLine("${l.fps} ${f1(d.frames.fps)}")
    if (!expanded) return listOf(fps)
    val m = d.memory
    return listOfNotNull(
        fps,
        DiagnosticsLine("${l.frame} ${f1(d.frames.meanFrameMs)} ${l.milliseconds}"),
        DiagnosticsLine("${l.p95} ${f1(d.frames.p95FrameMs)} ${l.milliseconds}"),
        DiagnosticsLine("${l.heap} ${mb(m.javaHeapUsedBytes)}/${mb(m.javaHeapMaxBytes)} ${l.megabytes}"),
        m.nativeHeapBytes?.let { DiagnosticsLine("${l.native} ${mb(it)} ${l.megabytes}") },
        DiagnosticsLine("${l.thermal} ${l.thermalLevel(d.thermal)}", d.thermal),
    )
}

private fun lineColor(thermal: ThermalLevel?, c: XrColors): Color = when {
    thermal == null -> c.textHi
    thermal >= ThermalLevel.SEVERE -> c.fail
    thermal >= ThermalLevel.MODERATE -> c.warn
    else -> c.textHi
}
