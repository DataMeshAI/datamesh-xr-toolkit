// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.perf

import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.InputModality
import com.datamesh.xr.toolkit.input.InputModalityTracker
import com.datamesh.xr.toolkit.interaction.InputArbiter
import com.datamesh.xr.toolkit.testing.Allocations.assertAtMost
import com.datamesh.xr.toolkit.testing.Allocations.perFrame
import com.datamesh.xr.toolkit.testing.Recordings
import org.junit.Test

/**
 * Allocation budgets of [InputModalityTracker.report] and [InputArbiter], which run every frame. Reporting the active
 * modality and claiming or releasing a hand allocate nothing; [InputArbiter.frameFor] allocates nothing unless it
 * takes a hand away (then one [HandsFrame] copy: measured plus 10 %).
 */
class ModalityArbiterAllocationTest {
    private val frames = Recordings.frames("pinch-basic")
    private var sink: Any? = null
    private var flag = false
    private val owner = "engine"
    private val other = "other engine"

    @Test fun reportingTheActiveModality() {
        assertAtMost("InputModalityTracker.report (active)", perFrame(frames, {
            InputModalityTracker { 0L }.also { it.report(InputModality.HAND_POKE) }
        }) { t, _ -> t.report(InputModality.HAND_POKE) }, 0.0)
    }

    @Test fun claimAndRelease() {
        assertAtMost("InputArbiter.claim / release / owner", perFrame(frames, { InputArbiter() }) { a, f ->
            flag = a.claim(HandSide.RIGHT, owner, 0, f.timeMs * 0.001f, engaged = f.right?.tracked == true)
            flag = a.claim(HandSide.RIGHT, other, 10, 1f)
            sink = a.owner(HandSide.RIGHT)
            a.release(HandSide.RIGHT, other)
            a.release(HandSide.RIGHT, owner)
        }, 0.0)
    }

    @Test fun frameFor() {
        assertAtMost("InputArbiter.frameFor (nothing taken)", perFrame(frames, {
            InputArbiter().also { it.claim(HandSide.RIGHT, owner, 0, 1f) }
        }, warmupFrames = 60_000) { a, f -> sink = a.frameFor(owner, f) }, 0.0)
        assertAtMost("InputArbiter.frameFor (a hand taken)", perFrame(frames.filter { it.right != null }, {
            InputArbiter().also { it.claim(HandSide.RIGHT, other, 0, 1f) }
        }) { a, f -> sink = a.frameFor(owner, f) }, 44.0)
    }
}
