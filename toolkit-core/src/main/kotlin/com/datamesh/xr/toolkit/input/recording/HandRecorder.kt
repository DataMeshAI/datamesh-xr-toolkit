// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input.recording

import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.input.HandsFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch

/**
 * Records the frames of any [HandSource] into a [HandRecording]: [start] collects the source's frames in a scope,
 * [stop] returns what was recorded. The source must be started separately (the recorder only listens).
 *
 * Times are rebased so the first recorded frame is at 0. [HandsFrame.EMPTY] (a source that has not started) and frames
 * that do not move time forward are skipped. [add] records a frame by hand, for tests or apps that already have a
 * frame loop. Thread-safe.
 *
 * @param maxDurationMs stop recording on its own once this much time is recorded, or null for no limit.
 */
public class HandRecorder(private val maxDurationMs: Long? = null) {
    private val lock = Any()
    private val frames = ArrayList<HandsFrame>()
    private var firstMs = 0L
    private var active = false
    private var job: Job? = null

    init {
        require(maxDurationMs == null || maxDurationMs >= 0) { "maxDurationMs must not be negative" }
    }

    /** Whether frames are being recorded (false after [stop] or once [maxDurationMs] is reached). */
    public val isRecording: Boolean get() = synchronized(lock) { active }

    /** The number of frames recorded so far. */
    public val frameCount: Int get() = synchronized(lock) { frames.size }

    /** Starts a new recording, dropping any frames from the last one, and collects [source]'s frames in [scope]. */
    public fun start(source: HandSource, scope: CoroutineScope) {
        begin()
        val j = scope.launch { source.frames.takeWhile { add(it) }.collect() }
        synchronized(lock) { job = j }
    }

    /** Starts a new recording without a source, dropping any frames from the last one; feed it with [add]. */
    public fun begin(): Unit = synchronized(lock) {
        job?.cancel(); job = null
        frames.clear(); active = true
    }

    /**
     * Records [frame] (see the class notes for what is skipped). Returns whether the recorder is still recording
     * afterwards: false once stopped or once [maxDurationMs] is reached.
     */
    public fun add(frame: HandsFrame): Boolean = synchronized(lock) {
        if (!active) return false
        if (frame == HandsFrame.EMPTY) return true
        if (frames.isEmpty()) firstMs = frame.timeMs
        val t = frame.timeMs - firstMs
        if (frames.isNotEmpty() && t <= frames.last().timeMs) return true
        val limit = maxDurationMs
        if (limit != null && t > limit) { active = false; return false }
        frames.add(frame.copy(timeMs = t))
        true
    }

    /** Stops recording and returns the recording (it stays available until the next [start] or [begin]). */
    public fun stop(): HandRecording = synchronized(lock) {
        active = false
        job?.cancel(); job = null
        HandRecording(frames.toList())
    }
}
