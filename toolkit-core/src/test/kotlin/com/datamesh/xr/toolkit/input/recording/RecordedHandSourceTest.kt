// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input.recording

import com.datamesh.xr.toolkit.input.HandAvailability
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordedHandSourceTest {
    private val rec = HandRecording(listOf(Frames.frame(0), Frames.frame(30, 1f), Frames.frame(60, 2f)))
    private var now = 5_000L

    @Test fun replaysOnTheClockWithRebasedTime() {
        val src = RecordedHandSource(rec, clock = { now })
        src.tick()
        assertEquals(rec.frames[0].copy(timeMs = 5_000), src.frames.value)
        now += 29; src.tick()
        assertEquals(rec.frames[0].left, src.frames.value.left)
        assertEquals(5_029L, src.frames.value.timeMs)
        now += 1; src.tick()
        assertEquals(rec.frames[1].copy(timeMs = 5_030), src.frames.value)
        assertFalse(src.finished)
        now += 1_000; src.tick()
        assertEquals(rec.frames[2].left, src.frames.value.left)
        assertTrue(src.finished)
    }

    @Test fun loopsAndHonoursSpeed() {
        val src = RecordedHandSource(rec, clock = { now }, loop = true, speed = 2f)
        src.tick()
        now += 15; src.tick() // 30 ms into the recording
        assertEquals(rec.frames[1].left, src.frames.value.left)
        now += 30; src.tick() // 90 ms: one loop period, back to the start
        assertEquals(0L, src.positionMs % rec.loopPeriodMs)
        assertEquals(rec.frames[0].left, src.frames.value.left)
        assertFalse(src.finished)
    }

    @Test fun sameClockReadingsGiveTheSameFrames() {
        fun run(): List<Any> {
            var t = 0L
            val src = RecordedHandSource(rec, clock = { t }, loop = true)
            return (0 until 20).map { t = it * 17L; src.tick(); src.frames.value }
        }
        assertEquals(run(), run())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun startTicksAndStopHalts() = runTest(StandardTestDispatcher()) {
        val src = RecordedHandSource(rec, clock = { testScheduler.currentTime }, tickMs = 10)
        src.start(backgroundScope)
        assertEquals(HandAvailability.RUNNING, src.availability.value)
        advanceTimeBy(35); runCurrent()
        assertEquals(rec.frames[1].left, src.frames.value.left)
        assertEquals(30L, src.frames.value.timeMs)
        src.stop()
        assertEquals(HandAvailability.OFF, src.availability.value)
        advanceTimeBy(100); runCurrent()
        assertEquals(30L, src.frames.value.timeMs)
        // Starting again plays from the beginning.
        src.start(backgroundScope)
        assertEquals(rec.frames[0].left, src.frames.value.left)
        src.stop()
    }
}
