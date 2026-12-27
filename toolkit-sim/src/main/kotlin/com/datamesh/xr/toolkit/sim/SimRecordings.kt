// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sim

import com.datamesh.xr.toolkit.input.recording.HandRecorder
import com.datamesh.xr.toolkit.input.recording.HandRecording
import java.io.File
import kotlinx.coroutines.CoroutineScope

/**
 * Runs [SimRecordingCommand]s on a [SimulatedHandSource]: records its frames with a [HandRecorder] and writes them as
 * text under [dir] (for example `File(context.filesDir, "recordings")`), and plays files from there back with
 * [SimulatedHandSource.play]. Files are small and written on the calling thread. Not thread-safe: call it from one
 * thread (for example the main thread, from your broadcast receiver).
 *
 * @param source the simulated hands to record and to play through.
 * @param dir the recordings directory; created when the first file is written.
 * @param scope where the recorder collects frames (for example the screen's composition scope).
 */
public class SimRecordings(
    private val source: SimulatedHandSource,
    private val dir: File,
    private val scope: CoroutineScope,
) {
    private var recorder: HandRecorder? = null
    private var file: String? = null

    /** The file being recorded, or null when not recording. */
    public val recordingFile: String? get() = file

    /** The [File] for a recording path (see [SimRecordingCommand.isValidFile]). */
    public fun fileFor(path: String): File {
        require(SimRecordingCommand.isValidFile(path)) { "not a valid recording path: $path" }
        return File(dir, path)
    }

    /**
     * Runs [command]. Returns false when it could not: [SimRecordingCommand.RecordStop] while not recording, or
     * [SimRecordingCommand.Replay] of a file that does not exist or does not parse. A new
     * [SimRecordingCommand.RecordStart] while recording drops the recording in progress.
     */
    public fun run(command: SimRecordingCommand): Boolean = when (command) {
        is SimRecordingCommand.RecordStart -> {
            recorder?.stop()
            recorder = HandRecorder(command.maxDurationMs).also { it.start(source, scope) }
            file = command.file
            true
        }
        SimRecordingCommand.RecordStop -> {
            val r = recorder
            val name = file
            recorder = null; file = null
            if (r == null || name == null) false
            else {
                val out = fileFor(name)
                out.parentFile?.mkdirs()
                out.bufferedWriter().use { r.stop().write(it) }
                true
            }
        }
        is SimRecordingCommand.Replay -> {
            val f = fileFor(command.file)
            val rec = if (f.isFile) runCatching { f.bufferedReader().use { HandRecording.read(it) } }.getOrNull() else null
            if (rec == null) false else { source.play(rec, loop = command.loop); true }
        }
        SimRecordingCommand.ReplayStop -> { source.stopPlayback(); true }
    }
}
