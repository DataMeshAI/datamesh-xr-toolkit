// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.plus

/**
 * Starts [source]'s ticker on the main thread's handler ([Dispatchers.Main]) within this scope. Its waits then run on
 * the same clock as the source's `SystemClock.uptimeMillis`: real time on a device, the looper's virtual time in the
 * Robolectric screenshot tests, which keeps those shots the same from run to run.
 */
internal fun CoroutineScope.startSimHands(source: SimulatedHandSource) {
    source.start(this + Dispatchers.Main)
}
