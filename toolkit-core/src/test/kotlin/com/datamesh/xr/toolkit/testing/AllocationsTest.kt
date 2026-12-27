// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.testing

import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The allocation harness itself: it reads 0 for nothing and the size of what a step makes. */
class AllocationsTest {
    private val frames = Recordings.frames("pinch-tap")
    private var sink: Any? = null

    @Test fun escapeAnalysisIsOff() {
        assertTrue("the unit-test JVM must run with -XX:-DoEscapeAnalysis", Allocations.escapeAnalysisOff)
    }

    @Test fun emptyStepReadsZero() {
        assertEquals(0.0, Allocations.perFrame(frames) { }.bytesPerFrame, 0.0)
    }

    @Test fun oneObjectPerFrameIsCounted() {
        // A Vec3 is a 12-byte header and three floats: 24 bytes with compressed references, 32 without.
        val m = Allocations.perFrame(frames) { f -> sink = Vec3(f.timeMs.toFloat(), 0f, 0f) }
        assertTrue("one Vec3 per frame read $m", m.bytesPerFrame in 23.9..32.1)
    }

    @Test fun shortLivedObjectsAreCountedToo() {
        // An object that never leaves the step: escape analysis would remove it; ART allocates it.
        val m = Allocations.perFrame(frames) { f -> if (Vec3(f.timeMs.toFloat(), 0f, 0f).x < 0f) sink = f }
        assertTrue("a short-lived Vec3 per frame read $m", m.bytesPerFrame >= 23.9)
    }
}
