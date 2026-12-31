// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import androidx.compose.runtime.Composable

/** Release builds: nothing. The adb hooks for device checks exist in debug builds only (src/debug). */
@Composable
@Suppress("UNUSED_PARAMETER")
fun DebugHooks(onSwapLater: () -> Unit, onRuleProfile: (String?) -> Unit) = Unit
