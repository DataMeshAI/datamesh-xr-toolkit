// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sim

import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.recording.HandRecording
import java.nio.file.Files
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SimRecordingCommandTest {
    @Test fun parsesTheGrammar() {
        assertEquals(SimRecordingCommand.RecordStart("Take1.jsonl"), SimRecordingCommand.parse(" RECORD_START:Take1.jsonl "))
        assertEquals(SimRecordingCommand.RecordStart("a/b-c_d.txt", 5_000), SimRecordingCommand.parse("record_start:a/b-c_d.txt:5000"))
        assertEquals(SimRecordingCommand.RecordStop, SimRecordingCommand.parse("record_stop"))
        assertEquals(SimRecordingCommand.Replay("Take1.jsonl"), SimRecordingCommand.parse("replay:Take1.jsonl"))
        assertEquals(SimRecordingCommand.Replay("t.jsonl", loop = true), SimRecordingCommand.parse("replay:t.jsonl:LOOP"))
        assertEquals(SimRecordingCommand.ReplayStop, SimRecordingCommand.parse("replay_stop"))
    }

    @Test fun rejectsBadInput() {
        for (bad in listOf("", "record_start", "record_start:", "record_start:../x", "record_start:/abs", "record_start:a/./b",
            "record_start:x:0", "record_start:x:-5", "record_start:x:abc", "record_stop:x", "replay:x:twice", "replay:a b",
            "palm_up:left")) {
            assertNull(bad, SimRecordingCommand.parse(bad))
        }
        // Hand commands stay SimCommand's.
        assertNull(SimCommand.parse("record_stop"))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SimRecordingsTest {
    private var now = 1_000L
    private val source = SimulatedHandSource(config = SimHandConfig(animationMs = 0), clock = { now })

    @Test fun recordsToAFileAndReplaysIt() = runTest(UnconfinedTestDispatcher()) {
        val dir = Files.createTempDirectory("recordings").toFile()
        val rec = SimRecordings(source, dir, backgroundScope)
        assertTrue(rec.run(SimRecordingCommand.RecordStart("takes/one.jsonl")))
        assertEquals("takes/one.jsonl", rec.recordingFile)
        source.palmUp(HandSide.LEFT)
        now += 33; source.pointer(HandSide.RIGHT)
        now += 33; source.hide(HandSide.LEFT)
        assertTrue(rec.run(SimRecordingCommand.RecordStop))
        assertNull(rec.recordingFile)
        assertFalse(rec.run(SimRecordingCommand.RecordStop))

        val saved = HandRecording.parse(dir.resolve("takes/one.jsonl").readText())
        assertEquals(listOf(0L, 33L, 66L), saved.frames.map { it.timeMs })
        assertTrue(saved.frames[0].left!!.tracked)
        assertFalse(saved.frames[2].left!!.tracked)

        source.hideAll()
        now += 1_000
        assertTrue(rec.run(SimRecordingCommand.Replay("takes/one.jsonl")))
        assertTrue(source.playing)
        assertTrue(source.frames.value.left!!.tracked)
        assertFalse(source.frames.value.right!!.tracked)
        assertEquals(now, source.frames.value.timeMs)
        now += 40; source.tick()
        assertTrue(source.frames.value.right!!.tracked)
        now += 100; source.tick()
        // Past the end without loop: the posed (hidden) hands are back.
        assertFalse(source.playing)
        assertFalse(source.frames.value.left!!.tracked)

        assertFalse(rec.run(SimRecordingCommand.Replay("missing.jsonl")))
    }

    @Test fun loopingPlaybackEndsOnAHandControlOrReplayStop() = runTest(UnconfinedTestDispatcher()) {
        val rec = HandRecording(listOf(
            source.also { it.palmUp(HandSide.LEFT) }.frames.value.copy(timeMs = 0),
            source.also { it.hideAll() }.frames.value.copy(timeMs = 50),
        ))
        source.play(rec, loop = true)
        now += 10_000; source.tick()
        assertTrue(source.playing)
        source.pointer(HandSide.RIGHT)
        assertFalse(source.playing)
        assertTrue(source.frames.value.right!!.tracked)
        assertTrue(source.frames.value.right!![HandJoint.INDEX_TIP] != null)

        source.play(rec, loop = true)
        assertTrue(source.playing)
        assertTrue(SimRecordings(source, Files.createTempDirectory("r").toFile(), backgroundScope).run(SimRecordingCommand.ReplayStop))
        assertFalse(source.playing)
    }
}
