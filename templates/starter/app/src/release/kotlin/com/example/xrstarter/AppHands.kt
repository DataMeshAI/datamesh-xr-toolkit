// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.xrstarter

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.input.NoHandSource

/**
 * Release builds: no hand tracking yet, so the commands run from the dock and by voice. To use the device's hands,
 * create a Jetpack XR session, ask for `android.permission.HAND_TRACKING`, turn device tracking on with
 * `ArCoreHandSource.enableDeviceTracking(session)` (without it there is no head pose and the palm-up menu never
 * appears) and return an `ArCoreHandSource` here (see the toolkit's docs/core.md and the sample's DeviceXr.kt). [menu]
 * and [buttonCount] are for the debug version.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun rememberAppHands(menu: () -> HandMenuEngine.HandMenuState, buttonCount: Int): HandSource =
    remember { NoHandSource() }
