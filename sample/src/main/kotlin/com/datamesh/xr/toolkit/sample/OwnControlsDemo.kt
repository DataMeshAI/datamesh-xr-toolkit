// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.FarPointer
import com.datamesh.xr.toolkit.input.FarTarget
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.PokeButton
import com.datamesh.xr.toolkit.input.PokeStateMachine
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.interaction.InteractionRegistry
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.interaction.Interactor
import com.datamesh.xr.toolkit.interaction.InteractorKind
import com.datamesh.xr.toolkit.interaction.toInteractionStates
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.PressableButton
import com.datamesh.xr.toolkit.ui.XrSwitch
import com.datamesh.xr.toolkit.ui.xrMinTargetSize
import com.datamesh.xr.toolkit.voice.SpeechAlternative
import com.datamesh.xr.toolkit.voice.SpeechResult
import com.datamesh.xr.toolkit.voice.SpeechState
import com.datamesh.xr.toolkit.voice.SystemSpeechEngine
import com.datamesh.xr.toolkit.voice.VoiceCommands
import com.datamesh.xr.toolkit.voice.heardContribution
import com.datamesh.xr.toolkit.voice.reportHeardTo
import kotlinx.coroutines.delay

/** The demo's controls: three lamps the app draws itself and one toolkit button. */
internal object OwnControls {
    const val Desk = "desk"
    const val Hall = "hall"
    const val Porch = "porch"
    const val AllOff = "all-off"
    const val LoopMs = 6_000L
    const val FrameMs = 20L
}

/**
 * The scripted loop over an [InteractionRegistry]: a fingertip pokes the desk lamp (a [PokeStateMachine]), the right
 * hand's ray hovers and pinches the hall lamp and then hovers the disabled porch lamp (a [FarPointer]), and a spoken
 * command selects the "All off" button. Each source reports its contributions every frame; clicks toggle the lamps
 * through the registry's declarations. Plain Kotlin, stepped by time, so a screenshot can render any moment.
 */
internal class OwnControlsScript {
    val registry = InteractionRegistry<String>().apply {
        register(OwnControls.Desk)
        register(OwnControls.Hall, toggled = true)
        register(OwnControls.Porch, disabled = true)
        register(OwnControls.AllOff)
    }
    private val poke = Interactor(InteractorKind.POKE, HandSide.RIGHT)
    private val ray = Interactor(InteractorKind.FAR_RAY, HandSide.RIGHT)
    private val voice = Interactor(InteractorKind.VOICE)
    private val pokeMachine = PokeStateMachine()
    private val pointer = FarPointer()
    private var speaking = false
    private val lampButton = listOf(PokeButton(RectM(-0.03f, -0.03f, 0.03f, 0.03f)))
    private val eye = Vec3(0f, 1.6f, 0f)
    // The hall and porch lamps as far targets 1.5 m ahead, side by side.
    private val farLamps = listOf(Pose3(Vec3(-0.1f, 1.6f, -1.5f)), Pose3(Vec3(0.1f, 1.6f, -1.5f)))
    private var lastMs = -1L

    /** Advances the loop to [tMs] (from the loop's start, any value) in frame steps. */
    fun advanceTo(tMs: Long) {
        var t = lastMs + OwnControls.FrameMs
        while (t <= tMs) { step(t); t += OwnControls.FrameMs }
    }

    private fun step(timeMs: Long) {
        lastMs = timeMs
        val t = timeMs % OwnControls.LoopMs
        // Desk: a fingertip comes in, pushes 12 mm and comes back out over 1.6 s.
        val tip = if (t < 1_600) Vec3(0f, 0f, pokeDepthAt(t / 1_600f)) else null
        val pokeResult = pokeMachine.update(tip, lampButton, timeMs)
        if (pokeResult.clicked != null) toggle(OwnControls.Desk)
        registry.report(poke, mapOf(OwnControls.Desk to pokeResult.toInteractionStates(poke)[0]))

        // Hall, then porch: the ray hovers the hall lamp, pinches at 2.6 s, releases at 3.0 s, then hovers the porch lamp.
        val aim = when (t) {
            in 1_800 until 3_600 -> 0
            in 3_600 until 4_600 -> 1
            else -> null
        }
        val r = aim?.let { Ray3.of(eye, farLamps[it].position - eye) }
        // The pointer is not told that the porch lamp is disabled: the registry's declaration drops its hover.
        val targets = farLamps.map { p -> FarTarget(p, lampButton) }
        val far = pointer.update(r, t in 2_600 until 3_000, targets, timeMs)
        if (far.clicked != null) toggle(OwnControls.Hall)
        val farStates = far.toInteractionStates(ray)
        registry.report(ray, mapOf(OwnControls.Hall to farStates[0][0], OwnControls.Porch to farStates[1][0]))

        // "All off" heard from 4.8 s; it runs when the voice selection ends at 5.4 s. heardContribution is the mapping
        // VoiceCommands.reportHeardTo applies to a real VoiceCommands.heard: the heard command's control, selected by VOICE.
        if (t in 4_800 until 5_400) { registry.report(voice, heardContribution(OwnControls.AllOff) { it }); speaking = true }
        else if (speaking) { speaking = false; registry.clear(voice); allOff() }
    }

    fun toggle(key: String) = registry.setToggled(key, !registry.state(key).toggled)

    fun allOff() = listOf(OwnControls.Desk, OwnControls.Hall).forEach { registry.setToggled(it, false) }

    /**
     * One voice command per control, labelled by [label] (the visible text): saying a lamp toggles it, "All off"
     * turns both lamps off; the disabled porch lamp's command is disabled too. [keyOf] maps a heard label back to its key.
     */
    fun voiceCommands(label: (String) -> String): List<XrCommand> = listOf(
        XrCommand(label(OwnControls.Desk), null, CommandStyle.TONAL) { toggle(OwnControls.Desk) },
        XrCommand(label(OwnControls.Hall), null, CommandStyle.TONAL) { toggle(OwnControls.Hall) },
        XrCommand(label(OwnControls.Porch), null, CommandStyle.TONAL, enabled = false) { toggle(OwnControls.Porch) },
        XrCommand(label(OwnControls.AllOff), null, CommandStyle.TONAL) { allOff() },
    )

    /** The control key whose [voiceCommands] label is [heard], or null. */
    fun keyOf(heard: String, label: (String) -> String): String? =
        listOf(OwnControls.Desk, OwnControls.Hall, OwnControls.Porch, OwnControls.AllOff).firstOrNull { label(it) == heard }
}

/**
 * App-registered controls: three lamps the app draws itself plus a toolkit [PressableButton], all fed by one
 * [InteractionRegistry]. A scripted fingertip, hand ray and spoken command take turns; the registry merges them into
 * one [InteractionState] per control, which each control draws. The porch lamp is declared disabled, so the ray over
 * it does nothing. Touch toggles the lamps too. It plays on its own in a loop.
 *
 * @param atMs render this moment of the loop and stay there (for screenshots); null plays the loop.
 */
@Composable
fun OwnControlsDemo(modifier: Modifier = Modifier, atMs: Long? = null) {
    val script = remember { OwnControlsScript().also { s -> atMs?.let(s::advanceTo) } }
    val states by script.registry.states.collectAsState()
    if (atMs == null) LaunchedEffect(script) {
        var t = 0L
        while (true) { script.advanceTo(t); delay(OwnControls.FrameMs); t += OwnControls.FrameMs }
    }
    fun state(key: String) = states[key] ?: InteractionState.IDLE

    // Voice: a spoken (or typed) control name runs its command, and reportHeardTo lights that control's heard state in
    // the registry for a moment, next to the scripted sources. No per-control plumbing: the registry merges it.
    val context = LocalContext.current
    val labels = mapOf(
        OwnControls.Desk to stringResource(R.string.own_desk), OwnControls.Hall to stringResource(R.string.own_hall),
        OwnControls.Porch to stringResource(R.string.own_porch), OwnControls.AllOff to stringResource(R.string.own_all_off),
    )
    val label = { key: String -> labels.getValue(key) }
    val engine = remember { SystemSpeechEngine(context) }
    DisposableEffect(engine) { onDispose { engine.close() } }
    val voice = remember { VoiceCommands(engine) }
    val voiceCommands = script.voiceCommands(label)
    val latestCommands by rememberUpdatedState(voiceCommands)
    val latestLabel by rememberUpdatedState(label)
    LaunchedEffect(voice) { voice.run(commands = { latestCommands }) }
    LaunchedEffect(voice) { voice.reportHeardTo(script.registry) { heard -> script.keyOf(heard, latestLabel) } }
    var typed by remember { mutableStateOf("") }
    val speech by engine.state.collectAsState()
    // The Listen switch is the user's choice; ContinuousListening starts the one-shot recognizer again after each phrase.
    val listening = rememberListening(engine)
    val listen by listening.on.collectAsState()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> listening.setOn(granted) }

    XrThemeProvider(XrThemes.Additive) {
        val colors = LocalXrTheme.current.colors
        Column(modifier.fillMaxSize().background(colors.backplate.copy(alpha = 1f)).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(stringResource(R.string.own_intro), style = XrType.Meta, color = colors.meta)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Lamp(stringResource(R.string.own_desk), state(OwnControls.Desk)) { script.toggle(OwnControls.Desk) }
                Lamp(stringResource(R.string.own_hall), state(OwnControls.Hall)) { script.toggle(OwnControls.Hall) }
                Lamp(stringResource(R.string.own_porch), state(OwnControls.Porch)) { script.toggle(OwnControls.Porch) }
            }
            PressableButton(XrCommand(stringResource(R.string.own_all_off), Icons.Rounded.Close, CommandStyle.TONAL) { script.allOff() },
                state(OwnControls.AllOff))
            // Voice input while the loop plays (not in the still moments the screenshots render).
            if (atMs == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(typed, { typed = it }, label = { Text(stringResource(R.string.own_voice_hint)) }, singleLine = true,
                    modifier = Modifier.weight(1f))
                Button(onClick = {
                    if (typed.isNotBlank()) voice.handle(SpeechResult(listOf(SpeechAlternative(typed)), isFinal = true), latestCommands)
                }) { Text(stringResource(R.string.voice_run)) }
                if (speech != SpeechState.UNAVAILABLE) XrSwitch(stringResource(R.string.voice_listen), listen, { on ->
                    // Asking for the recording permission is up to the app, not the engine.
                    when {
                        !on -> listening.setOn(false)
                        hasMicrophone(context) -> listening.setOn(true)
                        else -> permission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                })
            }
        }
    }
}

/**
 * A lamp the app draws itself from an [InteractionState]: a disc that lights (a dim accent, for additive displays)
 * when toggled, a glow ring as the interactor nears, and a face that sinks with selectedness. Below it, who hovers and
 * selects it.
 */
@Composable
private fun Lamp(label: String, state: InteractionState, onToggle: () -> Unit) {
    val colors = LocalXrTheme.current.colors
    val on = stringResource(R.string.own_on)
    val off = stringResource(R.string.own_off)
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.width(150.dp).graphicsLayer { alpha = if (state.disabled) 0.38f else 1f }) {
        Box(
            Modifier.size(120.dp).xrMinTargetSize()
                .toggleable(state.toggled, enabled = !state.disabled, role = Role.Switch) { onToggle() }
                .semantics { contentDescription = label; stateDescription = if (state.toggled) on else off }
                .border((1 + 5 * state.proximity).dp, lerp(colors.edge, colors.nearGlow, state.proximity), RoundedCornerShape(60.dp))
                .padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            val sink = 1f - 0.12f * state.selectedness
            Box(Modifier.fillMaxSize().graphicsLayer { scaleX = sink; scaleY = sink }
                .background(if (state.toggled) colors.accent.copy(alpha = 0.3f) else colors.tonalFill, RoundedCornerShape(48.dp)))
        }
        Text(label, style = XrType.Body, color = colors.textHi)
        Text(describe(state), style = XrType.Meta, color = colors.meta)
    }
}

/** A short readout of [state]: the hovering and selecting interactor kinds and the selectedness. */
private fun describe(state: InteractionState): String {
    fun kinds(s: Set<Interactor>) = s.joinToString("+") { it.kind.name.lowercase() }.ifEmpty { "-" }
    return "hover ${kinds(state.hoveredBy)}\nselect ${kinds(state.selectedBy)}\n" + "%.2f".format(java.util.Locale.ROOT, state.selectedness)
}
