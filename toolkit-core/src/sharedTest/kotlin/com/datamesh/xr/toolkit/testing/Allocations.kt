// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.testing

import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.recording.HandRecording
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale

/*
 * Allocation budgets for per-frame code (docs/performance.md). Test code only, never published: the Gradle build adds
 * this directory to the unit tests of toolkit-core, toolkit-solvers, toolkit-commands, toolkit-ui, toolkit-render and
 * toolkit-kit-game, and runs their
 * test JVMs with -XX:-DoEscapeAnalysis. HotSpot's escape analysis removes short-lived objects that ART still allocates,
 * so without the flag the numbers would be too low.
 */

/** Bytes allocated per frame in the median measured pass, and time spent per frame averaged over all of them. */
internal data class Measurement(val bytesPerFrame: Double, val nsPerFrame: Double) {
    override fun toString(): String = String.format(Locale.ROOT, "%.1f B/frame, %.0f ns/frame", bytesPerFrame, nsPerFrame)
}

/**
 * Counts the bytes the current thread allocates while it runs per-frame code over a recording.
 *
 * ```kotlin
 * val frames = Recordings.frames("pinch-basic")
 * val m = Allocations.perFrame(frames, { PinchRecognizer() }) { r, f -> r.update(f.right) }
 * Allocations.assertAtMost("PinchRecognizer.update", m, 0.0)
 * ```
 *
 * The step returns nothing, so its result is not boxed by the harness. To keep a result alive, write it to a field or
 * a captured `var` (a Boolean or Float captured `var` stores unboxed).
 */
internal object Allocations {
    private val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean

    /** Whether this JVM runs without escape analysis (the build passes -XX:-DoEscapeAnalysis to unit tests). */
    val escapeAnalysisOff: Boolean by lazy {
        "-XX:-DoEscapeAnalysis" in ManagementFactory.getRuntimeMXBean().inputArguments
    }

    /**
     * Runs [step] over [frames] (in order, one fresh subject from [subject] per pass, made outside the measured window)
     * for at least [warmupFrames] frames, then measures at least [measuredFrames] more. A frame is anything the step
     * needs: a [HandsFrame], or inputs prepared from one before the measurement (so their cost is not counted).
     *
     * The bytes are those of the median pass, divided by the frames in a pass. Every pass replays the same frames with
     * a fresh subject, so the code under test allocates the same bytes in each. A one-off in the measured window lands
     * in one pass, or a few, and is left out: for example the classes the test thread loads when the JIT installs or
     * drops compiled code (tens of KB, at a time that depends on the machine's load), which the code does not allocate
     * per frame.
     */
    fun <S, T> perFrame(
        frames: List<T>,
        subject: () -> S,
        warmupFrames: Int = 20_000,
        measuredFrames: Int = 20_000,
        step: (S, T) -> Unit,
    ): Measurement {
        check(escapeAnalysisOff) { "run with -XX:-DoEscapeAnalysis (the Gradle unit-test tasks do): escape analysis hides allocations" }
        require(frames.isNotEmpty()) { "no frames" }
        val array = ArrayList(frames)
        val passes = { n: Int -> (n + array.size - 1) / array.size }
        repeat(passes(warmupFrames)) { pass(array, subject(), step) }
        var nanos = 0L
        val measured = passes(measuredFrames)
        val bytes = LongArray(measured)
        for (k in 0 until measured) {
            val s = subject()
            val b0 = threads.currentThreadAllocatedBytes
            val t0 = System.nanoTime()
            pass(array, s, step)
            nanos += System.nanoTime() - t0
            bytes[k] = threads.currentThreadAllocatedBytes - b0
        }
        bytes.sort()
        val median = (bytes[(measured - 1) / 2] + bytes[measured / 2]) / 2.0
        return Measurement(median / array.size, nanos / (measured.toDouble() * array.size))
    }

    /** [perFrame] for code that needs no subject per pass (a pure function). */
    fun <T> perFrame(frames: List<T>, step: (T) -> Unit): Measurement = perFrame(frames, { Unit }) { _, f -> step(f) }

    private fun <S, T> pass(frames: ArrayList<T>, s: S, step: (S, T) -> Unit) {
        for (i in 0 until frames.size) step(s, frames[i])
    }

    /**
     * Below this average, bytes are allocated once per subject (a lazy initialisation, a cached result) and spread over
     * the frames of a pass, not per-frame objects: the smallest object is 16 bytes. A budget of 0 tolerates them.
     */
    const val ONE_OFF_BYTES_PER_FRAME: Double = 1.0

    /**
     * Fails when [m] allocates more than [maxBytesPerFrame] per frame (plus [ONE_OFF_BYTES_PER_FRAME]). Prints the
     * measurement either way, so the test report shows the numbers behind docs/performance.md.
     */
    fun assertAtMost(path: String, m: Measurement, maxBytesPerFrame: Double) {
        require(maxBytesPerFrame >= 0.0) { "a budget is not negative" }
        println("ALLOC $path: $m (budget $maxBytesPerFrame B/frame)")
        if (m.bytesPerFrame > maxBytesPerFrame + ONE_OFF_BYTES_PER_FRAME) {
            throw AssertionError("$path allocates ${"%.1f".format(Locale.ROOT, m.bytesPerFrame)} B/frame, budget $maxBytesPerFrame (see docs/performance.md)")
        }
    }

    /** Prints [m] for a path without a budget (hand sources: their API returns new frames), for the baseline table. */
    fun record(path: String, m: Measurement) {
        println("ALLOC $path: $m (no budget)")
    }
}

/** The recordings in `conformance/` (and the sample's bundled ones), as frames: the workload of the budget tests. */
internal object Recordings {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").isFile && File(it, "conformance").isDirectory }
    }

    /** The frames of `conformance/<name>.jsonl`. */
    fun frames(name: String): List<HandsFrame> = HandRecording.parse(File(root, "conformance/$name.jsonl").readText()).frames

    /** The frames of the sample's bundled `recordings/<name>.jsonl`. */
    fun sample(name: String): List<HandsFrame> =
        HandRecording.parse(File(root, "sample/src/main/assets/recordings/$name.jsonl").readText()).frames
}
