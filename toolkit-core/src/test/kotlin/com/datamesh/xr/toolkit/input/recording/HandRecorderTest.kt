// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input.recording

import com.datamesh.xr.toolkit.input.HandAvailability
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.input.HandsFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandRecorderTest {
    @Test fun addRebasesTimeAndSkipsEmptyAndStaleFrames() {
        val r = HandRecorder()
        r.begin()
        assertTrue(r.add(HandsFrame.EMPTY))
        assertTrue(r.add(Frames.frame(1_000)))
        assertTrue(r.add(Frames.frame(1_000, 1f))) // same time: skipped
        assertTrue(r.add(Frames.frame(990, 1f))) // back in time: skipped
        assertTrue(r.add(Frames.frame(1_033, 2f)))
        val rec = r.stop()
        assertEquals(listOf(0L, 33L), rec.frames.map { it.timeMs })
        assertEquals(Frames.frame(33, 2f), rec.frames[1])
        assertFalse(r.isRecording)
        assertFalse(r.add(Frames.frame(2_000)))
    }

    @Test fun stopsOnItsOwnAtTheMaximumDuration() {
        val r = HandRecorder(maxDurationMs = 100)
        r.begin()
        for (t in 0L..200L step 50) r.add(Frames.frame(500 + t))
        assertFalse(r.isRecording)
        assertEquals(listOf(0L, 50L, 100L), r.stop().frames.map { it.timeMs })
    }

    @Test fun addDoesNothingBeforeBegin() {
        val r = HandRecorder()
        assertFalse(r.add(Frames.frame(1)))
        assertEquals(0, r.stop().frames.size)
    }

    @Test fun beginDropsTheLastRecording() {
        val r = HandRecorder()
        r.begin(); r.add(Frames.frame(10)); r.stop()
        r.begin(); r.add(Frames.frame(70)); r.add(Frames.frame(80))
        assertEquals(listOf(0L, 10L), r.stop().frames.map { it.timeMs })
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun startCollectsFromASource() = runTest(UnconfinedTestDispatcher()) {
        val source = object : HandSource {
            val flow = MutableStateFlow(HandsFrame.EMPTY)
            override val frames: StateFlow<HandsFrame> = flow
            override val availability: StateFlow<HandAvailability> = MutableStateFlow(HandAvailability.RUNNING)
            override fun start(scope: CoroutineScope) {}
            override fun stop() {}
        }
        val r = HandRecorder()
        r.start(source, backgroundScope)
        source.flow.value = Frames.frame(200)
        source.flow.value = Frames.frame(233, 1f)
        val rec = r.stop()
        source.flow.value = Frames.frame(266, 2f)
        assertEquals(listOf(0L, 33L), rec.frames.map { it.timeMs })
        assertEquals(2, r.frameCount)
    }
}
