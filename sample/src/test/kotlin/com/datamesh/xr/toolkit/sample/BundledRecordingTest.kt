// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.input.recording.HandRecorder
import com.datamesh.xr.toolkit.input.recording.HandRecording
import com.datamesh.xr.toolkit.input.recording.RecordedHandSource
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import com.datamesh.xr.toolkit.solvers.PanelFrame
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bundled recording `src/main/assets/recordings/hand-menu-poke.jsonl` (the Replay tab plays it): how it is made,
 * and proof that replaying it clicks the hand menu.
 *
 * To regenerate it after changing the simulator or the steps below, run this test and copy
 * `build/recordings/hand-menu-poke.jsonl` over the asset.
 */
class BundledRecordingTest {
    private val asset = File("src/main/assets/recordings/hand-menu-poke.jsonl")

    /** Steps every [StepMs] on a virtual clock: palm up and point, then press button [PressedButton], then hold. */
    private fun generate(): HandRecording {
        var now = 0L
        val source = SimulatedHandSource(headPose = { HeadPose.DEFAULT }, clock = { now })
        val engine = HandMenuEngine()
        val recorder = HandRecorder().apply { begin() }
        source.palmUp(HandSide.LEFT)
        source.pointer(HandSide.RIGHT)
        var pressed = false
        while (now <= 2_000L) {
            source.tick()
            val menu = engine.update(source.frames.value, ButtonCount, { true }, ReplayMenuMetresPerDp)
            recorder.add(source.frames.value)
            val pose = menu.pose
            if (!pressed && now >= 600L && pose != null) {
                val r = HandMenuLayout.buttons(ButtonCount)[PressedButton]
                val centre = PanelFrame.toWorld(r.centerX, r.centerY, pose, menu.widthDp, menu.heightDp, ReplayMenuMetresPerDp)
                source.press(HandSide.RIGHT, centre, pose.rotation.rotate(Vec3(0f, 0f, 1f)))
                pressed = true
            }
            now += StepMs
        }
        return recorder.stop()
    }

    /** Feeds [frames] through a fresh engine; returns the clicked indexes. */
    private fun clicks(frames: Sequence<HandsFrame>): List<Int> {
        val engine = HandMenuEngine()
        return frames.mapNotNull { engine.update(it, ButtonCount, { true }, ReplayMenuMetresPerDp).clicked }.toList()
    }

    @Test fun bundledRecordingMatchesTheGenerator() {
        val generated = generate()
        val out = File("build/recordings/hand-menu-poke.jsonl")
        out.parentFile.mkdirs()
        out.writeText(generated.toText())
        assertTrue("missing ${asset.path}: copy ${out.path} there", asset.isFile)
        val bundled = HandRecording.parse(asset.readText())
        assertEquals("frame count (regenerate: copy ${out.path})", generated.frames.size, bundled.frames.size)
        // Compared with a tolerance, not as text: float maths may differ in the last bit between JVMs.
        generated.frames.zip(bundled.frames).forEach { (g, b) ->
            assertEquals(g.timeMs, b.timeMs)
            for (side in HandSide.entries) {
                val gh = g.hand(side)!!; val bh = b.hand(side)!!
                assertEquals(gh.tracked, bh.tracked)
                for ((j, p) in gh.joints) {
                    val d = p.position.distanceTo(bh[j]!!.position)
                    assertTrue("t=${g.timeMs} $side $j off by $d m (regenerate: copy ${out.path})", d < 0.0005f)
                    assertTrue(abs(p.rotation.w - bh[j]!!.rotation.w) < 0.001f)
                }
            }
        }
    }

    @Test fun walkingTheFramesClicksTheButtonOnce() {
        val recording = HandRecording.parse(asset.readText())
        assertEquals(listOf(PressedButton), clicks(recording.frames.asSequence()))
    }

    @Test fun recordedHandSourceOnAVirtualClockClicksTheButtonOnEveryLoop() {
        val recording = HandRecording.parse(asset.readText())
        var now = 50_000L
        val source = RecordedHandSource(recording, clock = { now }, loop = true)
        val frames = generateSequence { source.tick(); source.frames.value.also { now += 16 } }
        val loops = 3
        val steps = (recording.loopPeriodMs * loops / 16).toInt()
        assertEquals(List(loops) { PressedButton }, clicks(frames.take(steps)))
    }

    /** The Replay tab's path: the asset read as a file, replayed by a [RecordedHandSource] at 30 Hz, twice over. */
    @Test fun replayingTheFileIsDeterministic() {
        fun replay(): List<HandsFrame> {
            val recording = asset.bufferedReader().use { HandRecording.read(it) }
            var now = 1_000L
            val source = RecordedHandSource(recording, clock = { now }, loop = true, tickMs = StepMs)
            return List((recording.loopPeriodMs * 2 / StepMs).toInt()) { source.tick(); source.frames.value.also { now += StepMs } }
        }
        val first = replay()
        assertEquals(first, replay())
        assertEquals(List(2) { PressedButton }, clicks(first.asSequence()))
    }

    private companion object {
        const val StepMs = 33L
        const val ButtonCount = 8
        const val PressedButton = 1
    }
}
