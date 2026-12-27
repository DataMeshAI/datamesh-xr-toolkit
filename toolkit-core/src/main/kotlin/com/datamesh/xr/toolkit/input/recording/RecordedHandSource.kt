// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input.recording

import com.datamesh.xr.toolkit.input.HandAvailability
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.input.HandsFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Plays a [HandRecording] back as a [HandSource], so anything that reads hands (recognizers, the hand menu, poke)
 * runs on recorded input. Playback follows [clock]: [start] marks the beginning, and every emitted frame is the
 * recording's frame at the elapsed time ([HandRecording.frameAt]) with its [HandsFrame.timeMs] replaced by the clock's
 * time, so time-based recognizers see a steady clock. The same clock readings always give the same frames.
 *
 * While started, a frame is emitted every [tickMs]. Tests can skip coroutines: call [tick] after moving a virtual
 * clock, or walk [HandRecording.frames] directly.
 *
 * @param recording what to play.
 * @param clock milliseconds, monotonic (pass `SystemClock::uptimeMillis` in an app; tests pass virtual time).
 * @param loop start over after the end ([HandRecording.loopPeriodMs]); otherwise the last frame is held.
 * @param speed playback speed, 1 for real time (must be above 0).
 * @param tickMs how often a frame is emitted while started.
 */
public class RecordedHandSource(
    private val recording: HandRecording,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val loop: Boolean = false,
    private val speed: Float = 1f,
    private val tickMs: Long = 16L,
) : HandSource {
    init {
        require(speed > 0f && speed.isFinite()) { "speed must be above 0" }
        require(tickMs > 0) { "tickMs must be above 0" }
    }

    private val lock = Any()
    private val _frames = MutableStateFlow(HandsFrame.EMPTY)
    private val _availability = MutableStateFlow(HandAvailability.OFF)
    private var startMs: Long? = null
    private var ticker: Job? = null

    override val frames: StateFlow<HandsFrame> = _frames.asStateFlow()
    override val availability: StateFlow<HandAvailability> = _availability.asStateFlow()

    /** Playback time in the recording, milliseconds since its first frame (0 before playback starts). */
    public val positionMs: Long get() = synchronized(lock) { positionLocked(clock()) }

    /** Whether playback without [loop] has passed the recording's last frame. Always false with [loop]. */
    public val finished: Boolean get() = synchronized(lock) {
        !loop && startMs != null && positionLocked(clock()) >= recording.durationMs
    }

    /** Starts playback from the beginning and emits a frame every [tickMs] in [scope]. */
    override fun start(scope: CoroutineScope) {
        synchronized(lock) {
            ticker?.cancel()
            startMs = clock()
            _availability.value = HandAvailability.RUNNING
            emitLocked()
            ticker = scope.launch {
                while (isActive) {
                    delay(tickMs)
                    synchronized(lock) { emitLocked() }
                }
            }
        }
    }

    override fun stop() {
        synchronized(lock) { ticker?.cancel(); ticker = null; _availability.value = HandAvailability.OFF }
    }

    /** Emits the frame for the clock's current time. Begins playback (without a ticker) if it has not begun. */
    public fun tick(): Unit = synchronized(lock) {
        if (startMs == null) startMs = clock()
        emitLocked()
    }

    private fun positionLocked(now: Long): Long = startMs?.let { ((now - it) * speed.toDouble()).toLong() } ?: 0L

    private fun emitLocked() {
        val now = clock()
        _frames.value = recording.frameAt(positionLocked(now), loop).copy(timeMs = now)
    }
}
