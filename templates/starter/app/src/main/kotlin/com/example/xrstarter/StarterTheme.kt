// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.xrstarter

import androidx.compose.runtime.Composable
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes

/**
 * This app's theme. The Additive preset suits optical see-through displays, where black is transparent and light is
 * the ink; `XrThemes.Passthrough` suits video see-through headsets. Change it here only.
 */
@Composable
fun StarterTheme(content: @Composable () -> Unit) {
    XrThemeProvider(XrThemes.Additive, content)
}
