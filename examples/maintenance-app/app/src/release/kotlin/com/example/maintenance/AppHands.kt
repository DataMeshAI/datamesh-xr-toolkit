// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import androidx.compose.runtime.Composable
import com.datamesh.xr.toolkit.commands.HandMenuEngine

/**
 * Release builds: the device's hands ([rememberDeviceHands]: `ArCoreHandSource` after the hand-tracking permission),
 * never simulated ones. [simulated], [menu] and [buttonCount] are for the debug version and are ignored here.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun rememberAppHands(
    xr: AppXr,
    simulated: Boolean,
    menu: () -> HandMenuEngine.HandMenuState,
    buttonCount: Int,
): AppHands = AppHands(rememberDeviceHands(xr), simulated = false)
