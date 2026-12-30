// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.input.recording.HandRecorder
import com.datamesh.xr.toolkit.input.recording.HandRecording
import com.datamesh.xr.toolkit.input.recording.RecordedHandSource
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Record once, replay forever: the adb commands of [SimCommandTest] are recorded from the simulated hands into the
 * toolkit's text format (`build/recordings/palm-up-next.jsonl`), read back, and replayed through a fresh
 * [HandMenuEngine] by a [RecordedHandSource] on a virtual clock. The replay clicks the same button.
 */
class ReplayTest {
    // tutorial:k4-record begin
    @Test fun aRecordedPokeReplaysToTheSameClick() {
        val sim = SimHands(buttonCount = 3)
        val recorder = HandRecorder().apply { begin() }
        fun record(ms: Long) = repeat((ms / 33).toInt()) { sim.step(33); recorder.add(sim.hands.frames.value) }
        sim.command("palm_up:left"); record(1_000)
        sim.command("pointer:right"); record(500)
        sim.command("poke_button:right:1"); record(1_500)
        assertEquals(listOf(1), sim.clicks)

        val file = File("build/recordings/palm-up-next.jsonl").apply { parentFile?.mkdirs() }
        file.writeText(recorder.stop().toText())
        assertEquals(listOf(1), replay(HandRecording.parse(file.readText())))
    }
    // tutorial:k4-record end

    // tutorial:k4-replay begin
    /** Plays [recording] once through a new engine, 16 ms per frame; returns the clicked button indexes. */
    private fun replay(recording: HandRecording): List<Int> {
        var now = 0L
        val source = RecordedHandSource(recording, clock = { now })
        val engine = HandMenuEngine()
        val clicks = mutableListOf<Int>()
        while (!source.finished) {
            source.tick()
            engine.update(source.frames.value, 3, { true }, MenuMetresPerDp).clicked?.let { clicks += it }
            now += 16
        }
        return clicks
    }
    // tutorial:k4-replay end
}
