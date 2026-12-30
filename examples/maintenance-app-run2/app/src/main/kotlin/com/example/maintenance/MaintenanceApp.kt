// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.solvers.manipulation.SystemRayInput
import java.util.concurrent.atomic.AtomicReference
import com.datamesh.xr.toolkit.voice.CommandMatcher
import com.datamesh.xr.toolkit.voice.SpeechState
import com.datamesh.xr.toolkit.voice.SystemSpeechEngine
import com.datamesh.xr.toolkit.voice.VoiceCommands
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.plus

/** The hand menu's real scale: a card's metres per dp at 1 m, times the suggested hand-menu scale. */
const val MenuMetresPerDp: Float = ArPlacement.MmPerDpAt1m / 1000f * HandMenuEngine.HandMenuScale

/**
 * The app: a maintenance procedure for the bench vice, driven by [appCommands] from the dock, from the palm-up hand
 * menu ([HandMenuEngine] on the hands from [rememberAppHands]) and by voice ([VoiceCommands] on the platform
 * recognizer), drawn by [MainScreen]. On Android XR ([device] has a session) the 3D model of the vice is shown within
 * reach, where the hands can grab, move and two-hand scale it ([ViceManipulation]), and the hand menu is drawn at the
 * palm ([WorldHandMenu]). The debug build's simulated hands get markers at their fingertips ([FingertipMarkers]).
 */
@Composable
fun MaintenanceApp(device: XrDevice? = null) {
    val context = LocalContext.current
    val procedure = remember { MaintenanceProcedure(benchViceSteps(context.resources)) }
    val commands = appCommands(procedure)
    val latest by rememberUpdatedState(commands)
    val session = device?.session
    val deviceHands = device?.hands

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
    // The vice: grabbed, moved and scaled by the same hand frames.
    val vice = remember { ViceManipulation() }
    val deviceHead = remember { AtomicReference<Pose3?>(null) }
    val appHands = rememberAppHands(
        menu = { menu },
        buttonCount = commands.size,
        deviceHands = deviceHands,
        simHead = { device?.viewEye() },
        vice = { vice.box },
    )
    val hands = appHands.source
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
                vice.update(frame)
                if (hands === deviceHands) frame.head?.let(deviceHead::set)
            }
        } finally {
            hands.stop()
        }
    }
    // tutorial:k1-engine end

    // Real hands grab the vice with the system's cursor (one pointer); simulated hands with the toolkit's ray.
    val systemRay = remember { SystemRayInput() }
    val modelStatus = AssemblyModel(
        session = session,
        description = stringResource(R.string.model_description),
        vice = vice,
        // On a headset the device's head; on the emulator (whose head is not where its camera is) and with
        // simulated hands, an eye estimated from the main panel, which is in view.
        eye = { if (appHands.simulated) device?.viewEye() else deviceHead.get() },
        fallbackEye = { device?.viewEye() },
        systemRay = if (appHands.simulated || deviceHands == null) null else systemRay,
    )
    // On Android XR the hand menu is drawn at the palm, in the world; without a session, beside the card.
    val menuAtPalm = session != null
    val marked = voice.mark(commands)
    if (session != null) {
        WorldHandMenu(session, menu, marked)
        if (appHands.simulated) FingertipMarkers(session, hands)
    }

    // With the device's hands, the main panel is sized to the card (once), so no empty panel shows around it.
    var contentPx by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(session, contentPx, appHands.simulated) {
        if (session != null && !appHands.simulated && contentPx.width > 0) {
            awaitFullSpace(session)
            sizeMainPanelToContent(session, contentPx.width, contentPx.height)
        }
    }

    // tutorial:k2-screen begin
    StarterTheme {
        MainScreen(
            commands = marked,
            menu = if (menuAtPalm) HandMenuEngine.HandMenuState() else menu,
            procedure = procedure,
            modelStatus = modelStatus,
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
            modifier = Modifier.onSizeChanged { contentPx = it },
        )
    }
    // tutorial:k2-screen end
}
