// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input.recording

import com.datamesh.xr.toolkit.input.HandsFrame
import java.io.Reader

/**
 * Recorded hand input: a list of [HandsFrame]s in time order, stored as text (see [toText] and docs/recording.md).
 * Record one with [HandRecorder], play it with [RecordedHandSource], or walk [frames] directly in a unit test:
 *
 * ```
 * val recording = HandRecording.parse(file.readText())
 * for (frame in recording.frames) engine.update(frame, ...)
 * ```
 *
 * Text written by [toText] keeps positions to 0.1 mm and quaternion components to 4 decimals, so a frame read back
 * equals the original only to that precision; writing it again gives the same text.
 *
 * @property frames the frames, [HandsFrame.timeMs] never decreasing. A recording made by [HandRecorder] starts at 0.
 */
public data class HandRecording(val frames: List<HandsFrame>) {
    init {
        for (k in 1 until frames.size) {
            require(frames[k].timeMs >= frames[k - 1].timeMs) { "frame $k goes back in time" }
        }
    }

    /** The time from the first frame to the last, milliseconds (0 for fewer than two frames). */
    public val durationMs: Long get() = if (frames.size < 2) 0L else frames.last().timeMs - frames.first().timeMs

    /**
     * The length of one loop when played on repeat, milliseconds: [durationMs] plus the last frame interval, so the
     * last frame is shown for as long as the one before it rather than for no time at all.
     */
    public val loopPeriodMs: Long get() =
        if (frames.size < 2) 0L else durationMs + (frames.last().timeMs - frames[frames.size - 2].timeMs).coerceAtLeast(1L)

    /**
     * The frame shown [elapsedMs] after the first one: the last frame recorded at or before that time (no
     * interpolation, so replays are exact). Before the start it is the first frame, after the end the last one, or
     * with [loop] the time wraps around by [loopPeriodMs]. An empty recording gives [HandsFrame.EMPTY].
     * The frame keeps its recorded [HandsFrame.timeMs]; a player usually replaces it with its own clock's time.
     */
    public fun frameAt(elapsedMs: Long, loop: Boolean = false): HandsFrame {
        if (frames.isEmpty()) return HandsFrame.EMPTY
        val period = loopPeriodMs
        val t = if (loop && period > 0) Math.floorMod(elapsedMs, period) else elapsedMs
        val target = frames.first().timeMs + t
        // The last index with timeMs <= target.
        var lo = 0
        var hi = frames.size - 1
        if (frames[0].timeMs > target) return frames[0]
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (frames[mid].timeMs <= target) lo = mid else hi = mid - 1
        }
        return frames[lo]
    }

    /** This recording as text: a header line, then one JSON line per frame (see docs/recording.md). */
    public fun toText(): String = buildString { write(this) }

    /** Writes [toText]'s text to [out], line by line. */
    public fun write(out: Appendable) {
        out.append(HandRecordingFormat.header()).append('\n')
        for (f in frames) out.append(HandRecordingFormat.frameLine(f)).append('\n')
    }

    /** The text format and parsing. */
    public companion object {
        /** The format version [toText] writes and the highest one [parse] reads. */
        public const val FORMAT_VERSION: Int = 1

        /** The format name in the header line. */
        public const val FORMAT_NAME: String = "datamesh-xr-hands"

        /**
         * The recording in [text]. Blank lines are skipped and unknown keys ignored. Throws
         * [IllegalArgumentException], naming the line, when the header is missing or newer than [FORMAT_VERSION], or a
         * frame does not parse.
         */
        public fun parse(text: String): HandRecording = parseLines(text.lineSequence())

        /** Reads a recording from [reader] (see [parse]); does not close it. */
        public fun read(reader: Reader): HandRecording = parseLines(reader.buffered().lineSequence())

        private fun parseLines(lines: Sequence<String>): HandRecording {
            val frames = ArrayList<HandsFrame>()
            var header = false
            for ((index, raw) in lines.withIndex()) {
                val line = raw.trim()
                if (line.isEmpty()) continue
                try {
                    if (!header) { HandRecordingFormat.checkHeader(line); header = true }
                    else frames.add(HandRecordingFormat.parseFrame(line))
                } catch (e: IllegalArgumentException) {
                    throw IllegalArgumentException("line ${index + 1}: ${e.message}", e)
                }
            }
            require(header) { "not a hand recording: no header line" }
            return HandRecording(frames)
        }
    }
}
