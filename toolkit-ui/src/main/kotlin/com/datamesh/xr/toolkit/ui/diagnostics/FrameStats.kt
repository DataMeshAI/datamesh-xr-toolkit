// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.diagnostics

/**
 * Frame timing over the last frames, from [FrameStats.snapshot].
 *
 * @property fps frames per second over the window (frame intervals divided by their total time), 0 with fewer than two
 *   frames.
 * @property meanFrameMs the mean frame interval, milliseconds.
 * @property p95FrameMs the 95th-percentile frame interval (nearest rank), milliseconds: the slow frames you notice.
 * @property maxFrameMs the longest frame interval in the window, milliseconds.
 * @property frames how many frame intervals the window holds.
 */
public data class FrameTimes(
    val fps: Float = 0f,
    val meanFrameMs: Float = 0f,
    val p95FrameMs: Float = 0f,
    val maxFrameMs: Float = 0f,
    val frames: Int = 0,
)

/**
 * Rolling frame statistics from frame timestamps (for example `withFrameNanos`): call [add] once per frame, read
 * [snapshot]. Pure and allocation-free per frame, so it is unit-tested with made-up timestamps. Not thread-safe.
 *
 * @param window how many frame intervals to keep (120 is about two seconds at 60 Hz).
 * @param maxGapMs an interval longer than this (the app was paused, or the panel hidden) restarts the window instead
 *   of counting as one very slow frame.
 */
public class FrameStats(private val window: Int = 120, private val maxGapMs: Long = 1_000L) {
    init {
        require(window >= 1) { "window must be at least 1" }
        require(maxGapMs > 0) { "maxGapMs must be above 0" }
    }

    private val intervals = LongArray(window)
    private var count = 0
    private var next = 0
    private var lastNanos = Long.MIN_VALUE

    /** Records a frame at [frameTimeNanos] (monotonic). Timestamps that do not move forward are ignored. */
    public fun add(frameTimeNanos: Long) {
        val last = lastNanos
        if (last != Long.MIN_VALUE && frameTimeNanos <= last) return
        lastNanos = frameTimeNanos
        if (last == Long.MIN_VALUE) return
        val d = frameTimeNanos - last
        if (d > maxGapMs * 1_000_000L) { reset(); lastNanos = frameTimeNanos; return }
        intervals[next] = d
        next = (next + 1) % window
        if (count < window) count++
    }

    /** Forgets every frame. */
    public fun reset() { count = 0; next = 0; lastNanos = Long.MIN_VALUE }

    /** The statistics over the current window. */
    public fun snapshot(): FrameTimes {
        if (count == 0) return FrameTimes()
        val sorted = intervals.copyOf(count).also { it.sort() }
        val total = sorted.sum()
        val rank = kotlin.math.ceil(0.95 * count).toInt().coerceIn(1, count) - 1
        return FrameTimes(
            fps = (count * 1e9 / total).toFloat(),
            meanFrameMs = (total / 1e6 / count).toFloat(),
            p95FrameMs = (sorted[rank] / 1e6).toFloat(),
            maxFrameMs = (sorted[count - 1] / 1e6).toFloat(),
            frames = count,
        )
    }
}
