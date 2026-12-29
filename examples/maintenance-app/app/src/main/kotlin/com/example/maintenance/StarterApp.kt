// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringArrayResource
import androidx.core.content.ContextCompat
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.HandAvailability
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.ui.HandMenu
import com.datamesh.xr.toolkit.voice.CommandMatcher
import com.datamesh.xr.toolkit.voice.SpeechState
import com.datamesh.xr.toolkit.voice.SystemSpeechEngine
import com.datamesh.xr.toolkit.voice.VoiceCommands
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.plus

/** The hand menu's real scale: a card's metres per dp at 1 m, times the suggested hand-menu scale. */
const val MenuMetresPerDp: Float = ArPlacement.MmPerDpAt1m / 1000f * HandMenuEngine.HandMenuScale

/**
 * The app: a maintenance [Procedure] for the bench vice ([rememberAssemblyModel]), which the wearer grabs, moves and
 * scales with two hands. [appCommands] (Confirm, Next, Back) run from the dock, from the palm-up hand menu
 * ([HandMenuEngine] on the hands from [rememberAppHands], drawn in its own panel at the menu's pose) and by voice
 * ([VoiceCommands] on the platform recognizer). [MainScreen] draws the card, and the main panel is sized to it.
 *
 * [simulatedHands]: debug builds use simulated hands, driven over adb, instead of the device's (release builds
 * ignore it). Their fingertips are marked, since no one can see them.
 */
@Composable
fun StarterApp(simulatedHands: Boolean = false) {
    val context = LocalContext.current
    val xr = rememberAppXr()
    val stepCount = stringArrayResource(R.array.procedure_steps).size
    var procedure by remember { mutableStateOf(Procedure(stepCount)) }
    val commands = appCommands(procedure, update = { change -> procedure = change(procedure) })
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
    val appHands = rememberAppHands(xr, simulatedHands, menu = { menu }, buttonCount = commands.size)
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
            }
        } finally {
            hands.stop()
        }
    }
    // tutorial:k1-engine end
    val availability by hands.availability.collectAsState()
    val model = rememberAssemblyModel(xr, hands, withinReach = !appHands.simulated)
    val density = LocalDensity.current.density
    val shown = voice.mark(commands)

    // The main panel, sized to the card once the session, Full Space and the panel as first drawn are all there
    // (the card is measured long before: the session comes later).
    var content by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    LaunchedEffect(xr.session, xr.fullSpace, xr.home, content) {
        val (w, h) = content ?: return@LaunchedEffect
        arrangeMainPanelOnce(xr, w, h, density)
    }

    // tutorial:k2-screen begin
    StarterTheme {
        MainScreen(
            commands = shown,
            menu = menu,
            procedure = procedure,
            model = model,
            hands = handsStatus(appHands.simulated, xr, availability),
            menuInline = xr.session == null,
            onContentSize = { w, h -> content = w to h },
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

    // On a headset, the hand menu is a panel of its own at the pose the engine gives it, beside the raised palm.
    val buttons = commands.size.coerceAtMost(HandMenuLayout.MaxButtons)
    LaunchedEffect(xr.session, menu.shown) {
        if (xr.session != null && menu.shown) Log.i(XrLogTag, "hand menu shown at ${menu.pose?.position}, ${menu.side} palm")
    }
    WorldPanel(xr, menu.pose?.takeIf { menu.shown }, HandMenuLayout.width(buttons), HandMenuLayout.height(buttons),
        MenuMetresPerDp, "hand-menu") {
        StarterTheme { HandMenu(inert(shown), menu.visuals) }
    }
    if (appHands.simulated) FingertipMarkers(xr, hands)
}

/**
 * [commands] that look the same but do nothing when clicked through the system: the hand menu's panel runs them on
 * the toolkit's poke ([HandMenuEngine]), so a system pinch must not run them too.
 */
private fun inert(commands: List<XrCommand>): List<XrCommand> = commands.map { it.copy(onClick = {}) }

private fun handsStatus(simulated: Boolean, xr: AppXr, availability: HandAvailability): HandsStatus = when {
    simulated -> HandsStatus.SIMULATED
    xr.session == null -> HandsStatus.NONE
    availability == HandAvailability.RUNNING -> HandsStatus.ON
    availability == HandAvailability.NO_PERMISSION -> HandsStatus.NO_PERMISSION
    availability == HandAvailability.UNSUPPORTED -> HandsStatus.NONE
    else -> HandsStatus.STARTING
}
