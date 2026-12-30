// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.input.NoHandSource
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.solvers.manipulation.OrientedBox

/**
 * Release builds: the device's hands ([deviceHands], an `ArCoreHandSource` from [XrDevice] once the session exists and
 * hand tracking is granted), or no hands, in which case the commands run from the dock and by voice. The other
 * parameters are for the debug version's simulated hands.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun rememberAppHands(
    menu: () -> HandMenuEngine.HandMenuState,
    buttonCount: Int,
    deviceHands: HandSource? = null,
    simHead: () -> Pose3? = { null },
    vice: () -> OrientedBox? = { null },
): AppHands {
    val none = remember { NoHandSource() }
    return AppHands(deviceHands ?: none, simulated = false)
}
