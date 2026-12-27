// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.benchmark

import androidx.benchmark.junit4.BenchmarkRule
import androidx.benchmark.junit4.measureRepeated
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.input.FarPointer
import com.datamesh.xr.toolkit.input.FarTarget
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.PalmUpRecognizer
import com.datamesh.xr.toolkit.input.PinchRecognizer
import com.datamesh.xr.toolkit.input.PokeButton
import com.datamesh.xr.toolkit.input.PokeStateMachine
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.input.recording.HandRecording
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.ArPlacement
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Time and allocations per frame of the pure hot paths on ART, replaying the conformance recordings: one measured
 * iteration is one frame, cycling through the recording. On an emulator only the relative numbers mean anything.
 */
@RunWith(AndroidJUnit4::class)
class HotPathBenchmark {
    @get:Rule val benchmark = BenchmarkRule()

    private fun frames(name: String): Array<HandsFrame> {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        return HandRecording.parse(assets.open("$name.jsonl").bufferedReader().readText()).frames.toTypedArray()
    }

    private val panel = Pose3(Vec3(0.1f, 1.2f, -0.45f), Quat(0f, 0.173648f, 0f, 0.984808f))
    private val buttons = listOf(
        PokeButton(RectM(-0.075f, -0.02f, -0.035f, 0.02f)), PokeButton(RectM(-0.02f, -0.02f, 0.02f, 0.02f)),
        PokeButton(RectM(0.035f, -0.02f, 0.075f, 0.02f)),
    )
    private var sink: Any? = null
    private var flag = false

    @Test fun pinchRecognizer() {
        val f = frames("pinch-basic"); val r = PinchRecognizer(); var i = 0
        benchmark.measureRepeated { flag = r.update(f[i].right); i = (i + 1) % f.size }
    }

    @Test fun palmUpRecognizer() {
        val f = frames("palm-up"); val r = PalmUpRecognizer(); var i = 0
        benchmark.measureRepeated { sink = r.update(f[i]); i = (i + 1) % f.size }
    }

    @Test fun pokeStateMachine() {
        val f = frames("poke-button")
        val tips = Array(f.size) { k -> f[k].right?.takeIf { it.tracked }?.get(HandJoint.INDEX_TIP)?.position?.let { panel.inverseTransformPoint(it) } }
        val p = PokeStateMachine(); var i = 0; var t = 0L
        // The clock keeps running across passes, so the debounce sees time move forward.
        benchmark.measureRepeated { sink = p.update(tips[i], buttons, t); t += 33; i = (i + 1) % f.size }
    }

    @Test fun farPointer() {
        val f = frames("far-pointer")
        val far = Pose3(Vec3(0.1958f, 1.2614f, -1.5291f), Quat(-0.013774f, -0.028688f, -0.000395f, 0.999493f))
        val targets = listOf(FarTarget(far, buttons))
        val p = FarPointer(); var i = 0; var t = 0L
        benchmark.measureRepeated { sink = p.update(f[i].right, f[i].head, targets, t); t += 33; i = (i + 1) % f.size }
    }

    @Test fun handMenuEngine() {
        val f = frames("hand-menu-poke")
        val e = HandMenuEngine(); val enabled = { _: Int -> true }; var i = 0
        val metresPerDp = ArPlacement.MmPerDpAt1m / 1000f * HandMenuEngine.HandMenuScale
        benchmark.measureRepeated { sink = e.update(f[i], 8, enabled, metresPerDp); i = (i + 1) % f.size }
    }
}
