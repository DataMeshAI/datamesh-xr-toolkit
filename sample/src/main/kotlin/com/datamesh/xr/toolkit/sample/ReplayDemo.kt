// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.input.recording.HandRecording
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.SimCommand
import com.datamesh.xr.toolkit.sim.SimRecordingCommand
import com.datamesh.xr.toolkit.sim.SimRecordings
import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.solvers.PanelFrame
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.HandMenu
import java.io.File

/** The hand menu's real scale on the Replay tab (the same as the Hand menu tab's). */
internal const val ReplayMenuMetresPerDp = ArPlacement.MmPerDpAt1m / 1000f * HandMenuEngine.HandMenuScale

/** The bundled recording in the sample's assets: a palm up, then a poke on the second hand-menu button. */
internal const val BundledRecording = "recordings/hand-menu-poke.jsonl"

/** The broadcast action the Replay tab listens to while shown, with the command in the `cmd` string extra. */
internal const val SimHandAction = "com.datamesh.xr.toolkit.sample.SIM_HAND"

/**
 * Recorded hands driving the hand menu: the bundled text recording ([BundledRecording]) plays on loop through a
 * [SimulatedHandSource] ([SimulatedHandSource.play]) into [HandMenuEngine], which shows the menu and clicks a button
 * on every loop. While this tab is shown it takes adb commands ([SimHandAction]): the hand commands of [SimCommand] and
 * the recording commands of [SimRecordingCommand], with files under `files/recordings` (see docs/recording.md).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReplayDemo(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var clicked by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf(false) }
    var lastCommand by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val commands = sampleCommands(onRun = { clicked = it })
    val latestCommands by rememberUpdatedState(commands)
    val source = remember { SimulatedHandSource(headPose = { HeadPose.DEFAULT }, clock = SystemClock::uptimeMillis) }
    val bundled = remember { context.assets.open(BundledRecording).bufferedReader().use { HandRecording.read(it) } }
    val engine = remember { HandMenuEngine() }
    var frame by remember { mutableStateOf(HandsFrame.EMPTY) }
    var menu by remember { mutableStateOf(HandMenuEngine.HandMenuState()) }
    val latestMenu by rememberUpdatedState(menu)
    val scope = rememberCoroutineScope()
    val recordings = remember { SimRecordings(source, File(context.filesDir, "recordings"), scope) }

    LaunchedEffect(source) {
        startSimHands(source)
        source.play(bundled, loop = true)
        source.frames.collect { f ->
            frame = f
            playing = source.playing
            val cmds = latestCommands
            val state = engine.update(f, cmds.size, { cmds[it].enabled }, ReplayMenuMetresPerDp)
            menu = state
            state.clicked?.let { cmds.getOrNull(it)?.onClick?.invoke() }
        }
    }
    DisposableEffect(source) { onDispose { source.stop() } }
    DisposableEffect(recordings) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val text = intent.getStringExtra("cmd") ?: return
                val ok = runCommand(text, source, recordings, latestMenu, latestCommands.size)
                Log.i("XrToolkitReplay", "$text: ${if (ok) "done" else "failed"}")
                lastCommand = text to ok
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(SimHandAction), ContextCompat.RECEIVER_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }

    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.replay_intro), style = XrType.Meta, color = XrThemes.Additive.colors.meta)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { source.play(bundled, loop = true) }) { Text(stringResource(R.string.replay_play)) }
            OutlinedButton(enabled = playing, onClick = { source.stopPlayback() }) { Text(stringResource(R.string.replay_stop)) }
        }
        val state = when {
            recordings.recordingFile != null -> stringResource(R.string.replay_recording, recordings.recordingFile!!)
            playing -> stringResource(R.string.replay_playing)
            else -> stringResource(R.string.replay_live)
        }
        Text(state, style = XrType.Meta, color = XrThemes.Additive.colors.textHi)
        lastCommand?.let { (text, ok) ->
            Text(stringResource(if (ok) R.string.replay_command_done else R.string.replay_command_failed, text),
                style = XrType.Meta, color = XrThemes.Additive.colors.meta)
        }
        Text(clicked?.let { stringResource(R.string.hand_clicked, it) } ?: stringResource(R.string.hand_none),
            style = XrType.Body, color = XrThemes.Additive.colors.textHi)
        Viewport(frame, menu, commands.size, Modifier.fillMaxWidth().weight(1f), R.string.replay_caption) {
            XrThemeProvider(XrThemes.Mrtk3Style) { HandMenu(commands, menu.visuals) }
        }
    }
}

/** Runs one adb command on the Replay tab; false when it does not parse or could not run. */
private fun runCommand(
    text: String,
    source: SimulatedHandSource,
    recordings: SimRecordings,
    menu: HandMenuEngine.HandMenuState,
    count: Int,
): Boolean {
    SimRecordingCommand.parse(text)?.let { return recordings.run(it) }
    return when (val c = SimCommand.parse(text)) {
        null -> false
        is SimCommand.PokeButton -> {
            val pose = menu.pose ?: return false
            val r = HandMenuLayout.buttons(count).getOrNull(c.index) ?: return false
            val centre = PanelFrame.toWorld(r.centerX, r.centerY, pose, menu.widthDp, menu.heightDp, ReplayMenuMetresPerDp)
            val normal = pose.rotation.rotate(Vec3(0f, 0f, 1f))
            if (c.durationMs != null) source.press(c.side, centre, normal, durationMs = c.durationMs!!) else source.press(c.side, centre, normal)
            true
        }
        else -> c.apply(source)
    }
}
