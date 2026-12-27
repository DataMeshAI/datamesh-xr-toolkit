// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.commands

import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.testing.Allocations.assertAtMost
import com.datamesh.xr.toolkit.testing.Allocations.perFrame
import com.datamesh.xr.toolkit.testing.Recordings
import org.junit.Test

/** Allocation budget of [HandMenuEngine.update] (docs/performance.md): measured plus 10 %. */
class HandMenuAllocationTest {
    private val metresPerDp = ArPlacement.MmPerDpAt1m / 1000f * HandMenuEngine.HandMenuScale
    private val enabled = { _: Int -> true }
    private var sink: Any? = null

    @Test fun handMenuEngine() {
        // The sample's bundled recording: palm up, then a poke clicks the second button.
        val frames = Recordings.sample("hand-menu-poke")
        assertAtMost("HandMenuEngine.update", perFrame(frames, { HandMenuEngine() }) { e, f -> sink = e.update(f, 8, enabled, metresPerDp) }, 2727.0)
        val noHands = List(90) { HandsFrame(timeMs = it * 33L) }
        assertAtMost("HandMenuEngine.update, no hand", perFrame(noHands, { HandMenuEngine() }) { e, f -> sink = e.update(f, 8, enabled, metresPerDp) }, 361.0)
    }
}
