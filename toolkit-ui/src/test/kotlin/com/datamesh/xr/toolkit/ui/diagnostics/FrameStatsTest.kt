// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameStatsTest {
    private val ms = 1_000_000L

    @Test fun steadySixtyHertz() {
        val s = FrameStats()
        for (k in 0..120) s.add(k * 16_666_667L)
        val t = s.snapshot()
        assertEquals(120, t.frames)
        assertEquals(60f, t.fps, 0.01f)
        assertEquals(16.67f, t.meanFrameMs, 0.01f)
        assertEquals(16.67f, t.p95FrameMs, 0.01f)
    }

    @Test fun p95AndMaxSeeTheSlowFrames() {
        val s = FrameStats(window = 20)
        var t = 0L
        s.add(t)
        repeat(18) { t += 10 * ms; s.add(t) }
        t += 30 * ms; s.add(t)
        t += 50 * ms; s.add(t)
        val r = s.snapshot()
        assertEquals(20, r.frames)
        // Nearest rank: ceil(0.95 * 20) = 19th of the sorted intervals.
        assertEquals(30f, r.p95FrameMs, 0.001f)
        assertEquals(50f, r.maxFrameMs, 0.001f)
        assertEquals((180 + 30 + 50) / 20f, r.meanFrameMs, 0.001f)
        assertEquals(20 * 1000f / 260f, r.fps, 0.01f)
    }

    @Test fun windowRollsOver() {
        val s = FrameStats(window = 4)
        var t = 0L
        s.add(t)
        repeat(4) { t += 40 * ms; s.add(t) }
        repeat(4) { t += 10 * ms; s.add(t) }
        assertEquals(10f, s.snapshot().maxFrameMs, 0.001f)
        assertEquals(100f, s.snapshot().fps, 0.01f)
    }

    @Test fun ignoresStaleTimestampsAndRestartsAfterAGap() {
        val s = FrameStats(maxGapMs = 500)
        s.add(0); s.add(10 * ms); s.add(10 * ms); s.add(5 * ms)
        assertEquals(1, s.snapshot().frames)
        s.add(2_000 * ms)
        assertEquals(0, s.snapshot().frames)
        s.add(2_020 * ms)
        assertEquals(20f, s.snapshot().meanFrameMs, 0.001f)
    }

    @Test fun emptyAndReset() {
        val s = FrameStats()
        assertEquals(FrameTimes(), s.snapshot())
        s.add(0); s.add(16 * ms); s.reset()
        assertEquals(0, s.snapshot().frames)
    }
}
