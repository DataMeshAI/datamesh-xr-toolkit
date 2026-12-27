// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.ui.diagnostics.DiagnosticsProbe
import com.datamesh.xr.toolkit.ui.diagnostics.ThermalLevel
import com.datamesh.xr.toolkit.ui.diagnostics.XrDiagnosticsLabels
import com.datamesh.xr.toolkit.ui.diagnostics.XrDiagnosticsPanel
import com.datamesh.xr.toolkit.ui.diagnostics.rememberXrDiagnostics

/** The sample's words for the diagnostics panel. */
@Composable
internal fun sampleDiagnosticsLabels(): XrDiagnosticsLabels {
    val levels = mapOf(
        ThermalLevel.UNKNOWN to stringResource(R.string.diag_thermal_unknown),
        ThermalLevel.NONE to stringResource(R.string.diag_thermal_none),
        ThermalLevel.LIGHT to stringResource(R.string.diag_thermal_light),
        ThermalLevel.MODERATE to stringResource(R.string.diag_thermal_moderate),
        ThermalLevel.SEVERE to stringResource(R.string.diag_thermal_severe),
        ThermalLevel.CRITICAL to stringResource(R.string.diag_thermal_critical),
        ThermalLevel.EMERGENCY to stringResource(R.string.diag_thermal_emergency),
        ThermalLevel.SHUTDOWN to stringResource(R.string.diag_thermal_shutdown),
    )
    return XrDiagnosticsLabels(
        fps = stringResource(R.string.diag_fps),
        frame = stringResource(R.string.diag_frame),
        p95 = stringResource(R.string.diag_p95),
        heap = stringResource(R.string.diag_heap),
        native = stringResource(R.string.diag_native),
        thermal = stringResource(R.string.diag_thermal),
        milliseconds = stringResource(R.string.diag_ms),
        megabytes = stringResource(R.string.diag_mb),
        expanded = stringResource(R.string.diag_expanded),
        collapsed = stringResource(R.string.diag_collapsed),
        thermalLevel = { levels.getValue(it) },
    )
}

/**
 * The diagnostics readout the sample draws over every tab while the Diagnostics switch is on: tap it for every line.
 *
 * @param probe where memory and thermal status come from, or null for the device's (tests pass a fake).
 */
@Composable
internal fun SampleDiagnosticsOverlay(modifier: Modifier = Modifier, probe: DiagnosticsProbe? = null) {
    var expanded by rememberSaveable { mutableStateOf(true) }
    val diagnostics by rememberXrDiagnostics(probe)
    XrThemeProvider(XrThemes.Additive) {
        XrDiagnosticsPanel(diagnostics, sampleDiagnosticsLabels(), expanded, { expanded = it }, modifier)
    }
}
