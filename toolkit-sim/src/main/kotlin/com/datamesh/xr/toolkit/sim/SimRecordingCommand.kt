// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sim

/**
 * A recording command as text, the companion of [SimCommand] for the same adb broadcast (try
 * `SimRecordingCommand.parse(text) ?: SimCommand.parse(text)`). Run it with [SimRecordings]. Grammar (`<file>` is a
 * path relative to your recordings directory: letters, digits, `.`, `_`, `-` and `/`, no `..`; case is kept):
 *
 *     record_start:<file>[:<max_ms>]   start recording the simulated hands
 *     record_stop                      stop and write the recording to <file>
 *     replay:<file>[:loop]             play <file> through the simulated hands, once or on repeat
 *     replay_stop                      end the playback
 *
 * It is a separate type from [SimCommand] so that `when` expressions over [SimCommand] in your code keep compiling.
 */
public sealed interface SimRecordingCommand {
    /**
     * `record_start:<file>[:<max_ms>]`: start recording into [file], for at most [maxDurationMs].
     *
     * @property file the file, relative to the recordings directory.
     * @property maxDurationMs the longest recording, milliseconds, or null for no limit.
     */
    public data class RecordStart(val file: String, val maxDurationMs: Long? = null) : SimRecordingCommand

    /** `record_stop`: stop recording and write the file named by the last [RecordStart]. */
    public data object RecordStop : SimRecordingCommand

    /**
     * `replay:<file>[:loop]`: play [file] through the simulated hands.
     *
     * @property file the file, relative to the recordings directory.
     * @property loop whether to play on repeat.
     */
    public data class Replay(val file: String, val loop: Boolean = false) : SimRecordingCommand

    /** `replay_stop`: end the playback; the posed hands come back. */
    public data object ReplayStop : SimRecordingCommand

    /** Parsing. */
    public companion object {
        private val fileName = Regex("""[A-Za-z0-9._-]+(/[A-Za-z0-9._-]+)*""")

        /** Whether [file] is an acceptable recording path (relative, no `..` or `.` parts). */
        public fun isValidFile(file: String): Boolean =
            fileName.matches(file) && file.split('/').none { it == ".." || it == "." }

        /** The command in [text], or null when it does not parse. The command name's case and surrounding spaces are ignored. */
        public fun parse(text: String): SimRecordingCommand? {
            val parts = text.trim().split(':').map { it.trim() }
            val name = parts[0].lowercase()
            fun file(): String? = parts.getOrNull(1)?.takeIf(::isValidFile)
            return when {
                name == "record_stop" && parts.size == 1 -> RecordStop
                name == "replay_stop" && parts.size == 1 -> ReplayStop
                name == "record_start" && parts.size == 2 -> file()?.let { RecordStart(it) }
                name == "record_start" && parts.size == 3 -> {
                    val ms = parts[2].toLongOrNull()?.takeIf { it > 0 } ?: return null
                    file()?.let { RecordStart(it, ms) }
                }
                name == "replay" && parts.size == 2 -> file()?.let { Replay(it) }
                name == "replay" && parts.size == 3 && parts[2].lowercase() == "loop" -> file()?.let { Replay(it, loop = true) }
                else -> null
            }
        }
    }
}
