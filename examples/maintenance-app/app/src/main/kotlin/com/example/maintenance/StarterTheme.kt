// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import androidx.compose.runtime.Composable
import com.datamesh.xr.toolkit.theme.XrMaterialTheme
import com.datamesh.xr.toolkit.theme.XrThemes

/**
 * This app's theme. The Additive preset suits optical see-through displays, where black is transparent and light is
 * the ink; `XrThemes.Passthrough` suits video see-through headsets. Change it here only.
 *
 * `XrMaterialTheme` provides the toolkit theme and a matching Material 3 `MaterialTheme`, so Material components
 * (including Material Design for XR) used next to the toolkit's take the same colours.
 */
@Composable
fun StarterTheme(content: @Composable () -> Unit) {
    XrMaterialTheme(XrThemes.Additive, content)
}
