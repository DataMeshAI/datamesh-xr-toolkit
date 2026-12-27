// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.xrstarter

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.voice.CommandMatcher
import com.datamesh.xr.toolkit.voice.SpeechState
import com.datamesh.xr.toolkit.voice.SystemSpeechEngine
import com.datamesh.xr.toolkit.voice.VoiceCommands
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.plus

/** The hand menu's real scale: a card's metres per dp at 1 m, times the suggested hand-menu scale. */
const val MenuMetresPerDp: Float = ArPlacement.MmPerDpAt1m / 1000f * HandMenuEngine.HandMenuScale

/**
 * The app: [appCommands] run from the dock, from the hand menu ([HandMenuEngine] on the hands from [rememberAppHands])
 * and by voice ([VoiceCommands] on the platform recognizer), drawn by [MainScreen].
 */
@Composable
fun StarterApp() {
    val context = LocalContext.current
    val ranFormat = stringResource(R.string.status_ran)
    var status by remember { mutableStateOf<String?>(null) }
    val commands = appCommands(onRun = { status = ranFormat.format(it) })
    val latest by rememberUpdatedState(commands)

    // tutorial:k2-voice begin
    // Voice: a final result that names a command runs it and marks it heard for a moment.
    val speech = remember { SystemSpeechEngine(context) }
    val voice = remember { VoiceCommands(speech, CommandMatcher()) }
    DisposableEffect(speech) { onDispose { speech.close() } }
    LaunchedEffect(voice) { voice.run(commands = { latest }) }
    val speechState by speech.state.collectAsState()
    voice.heard.collectAsState() // recompose when the heard highlight changes
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) speech.start()
    }
    // tutorial:k2-voice end

    // tutorial:k1-engine begin
    // Hand menu: the engine recognizes a raised palm, places the menu beside it and runs the poke.
    val engine = remember { HandMenuEngine() }
    var menu by remember { mutableStateOf(HandMenuEngine.HandMenuState()) }
    val hands = rememberAppHands(menu = { menu }, buttonCount = commands.size)
    LaunchedEffect(hands) {
        // The sources tick on the main thread's handler: real time on a device, the looper's virtual time in
        // Robolectric tests (which keeps them deterministic).
        hands.start(this + Dispatchers.Main)
        try {
            hands.frames.collect { frame ->
                val cmds = latest
                val state = engine.update(frame, cmds.size, { cmds[it].enabled }, MenuMetresPerDp)
                menu = state
                state.clicked?.let { cmds.getOrNull(it)?.onClick?.invoke() }
            }
        } finally {
            hands.stop()
        }
    }
    // tutorial:k1-engine end

    // tutorial:k2-screen begin
    StarterTheme {
        MainScreen(
            commands = voice.mark(commands),
            menu = menu,
            status = status,
            listening = speechState == SpeechState.LISTENING,
            voiceAvailable = speechState != SpeechState.UNAVAILABLE,
            onListen = { on ->
                when {
                    !on -> speech.stop()
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED -> speech.start()
                    else -> microphone.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
        )
    }
    // tutorial:k2-screen end
}
