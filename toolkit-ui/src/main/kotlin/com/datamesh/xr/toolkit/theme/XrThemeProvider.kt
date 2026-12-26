// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/** Provides [theme] to the toolkit components in [content] (they read [LocalXrTheme]). */
@Composable
public fun XrThemeProvider(theme: XrTheme, content: @Composable () -> Unit): Unit =
    CompositionLocalProvider(LocalXrTheme provides theme, content = content)
