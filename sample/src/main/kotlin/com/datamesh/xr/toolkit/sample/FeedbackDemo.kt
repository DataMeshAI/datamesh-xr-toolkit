// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.input.PanelMapping
import com.datamesh.xr.toolkit.input.PokeResult
import com.datamesh.xr.toolkit.input.PokeStateMachine
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.interaction.Interactor
import com.datamesh.xr.toolkit.interaction.InteractorKind
import com.datamesh.xr.toolkit.interaction.toInteractionStates
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.RectDp
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.SimHandOverlay
import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import com.datamesh.xr.toolkit.sim.projectToPanel
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.PressableButton
import com.datamesh.xr.toolkit.ui.audio.InteractionSoundEffect
import com.datamesh.xr.toolkit.ui.audio.rememberXrSoundPlayer
import com.datamesh.xr.toolkit.ui.coach.HandCoachConfig
import com.datamesh.xr.toolkit.ui.coach.HandCoachGesture
import com.datamesh.xr.toolkit.ui.coach.HandCoachPolicy
import com.datamesh.xr.toolkit.ui.coach.XrHandCoach
import com.datamesh.xr.toolkit.ui.feedback.XrHeardChip
import com.datamesh.xr.toolkit.ui.feedback.XrSayIt
import com.datamesh.xr.toolkit.ui.xrGlass
import com.datamesh.xr.toolkit.voice.SpeechAlternative
import com.datamesh.xr.toolkit.voice.SpeechEngine
import com.datamesh.xr.toolkit.voice.SpeechError
import com.datamesh.xr.toolkit.voice.SpeechResult
import com.datamesh.xr.toolkit.voice.SpeechState
import com.datamesh.xr.toolkit.voice.VoiceCommands
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/** A panel of three buttons within reach, 45 cm ahead of the default head, facing the user. */
internal object FeedbackPanel {
    const val DistanceM = 0.45f
    const val MetresPerDp = ArPlacement.MmPerDpAt1m / 1000f * DistanceM
    const val Pad = 12f
    const val Button = 96f
    const val Gap = 16f
    const val Count = 3
    const val WidthDp = 2 * Pad + Count * Button + (Count - 1) * Gap
    const val HeightDp = 2 * Pad + Button
    val pose = Pose3(HeadPose.DEFAULT.position + Vec3(0f, -0.12f, -DistanceM))
    val rects: List<RectDp> = List(Count) { i -> val l = Pad + i * (Button + Gap); RectDp(l, Pad, l + Button, Pad + Button) }
    private val mapping = PanelMapping(WidthDp, HeightDp, MetresPerDp)
    fun buttons(enabled: (Int) -> Boolean) = mapping.buttons(rects, enabled)

    /** Button [i]'s centre on the panel's face (ActivitySpace). */
    fun centre(i: Int): Vec3 = pose.transformPoint(mapping.toLocal(rects[i].centerX, rects[i].centerY))
    val normal = Vec3(0f, 0f, 1f)
}

/** The script's voice: no recognizer, the demo hands phrases to [VoiceCommands.handle] itself. */
private object ScriptedSpeech : SpeechEngine {
    override val state: StateFlow<SpeechState> = MutableStateFlow(SpeechState.IDLE)
    override val error: SpeechError? = null
    override val results: Flow<SpeechResult> = emptyFlow()
    override fun start() {}
    override fun stop() {}
    override fun close() {}
}

/** One step of the auto-play script, at [atMs] into the loop (the simulator's clock). */
private class FeedbackStep(val atMs: Long, val action: (FeedbackScript) -> Unit)

/** What the script drives: the simulated hand and the voice glue. */
private class FeedbackScript(val source: SimulatedHandSource, val say: () -> Unit)

/** The label of the command the script speaks (the sample's "Back"). */
private const val SpokenIndex = 7

private val FeedbackSteps: List<FeedbackStep> = listOf(
    FeedbackStep(0) { it.source.hideAll() },
    FeedbackStep(3_000) { it.source.pokeTo(HandSide.RIGHT, FeedbackPanel.centre(0) + FeedbackPanel.normal * 0.03f, 600) },
    FeedbackStep(4_200) { it.source.press(HandSide.RIGHT, FeedbackPanel.centre(0), FeedbackPanel.normal) },
    FeedbackStep(5_400) { it.source.pokeTo(HandSide.RIGHT, FeedbackPanel.centre(1) + FeedbackPanel.normal * 0.03f, 500) },
    FeedbackStep(6_600) { it.source.pokeTo(HandSide.RIGHT, FeedbackPanel.centre(2) + FeedbackPanel.normal * 0.03f, 500) },
    FeedbackStep(7_800) { it.say() },
    FeedbackStep(9_400) { it.source.hideAll() },
)
private const val FeedbackLoopMs = 14_000L

/**
 * Feedback for new users, played by a simulated right hand over a near panel:
 *  - [XrHandCoach] shows on first use (a [HandCoachPolicy] decides), until the first press; later it comes back after a
 *    few seconds with no hand and no interaction (shortened here so the loop shows it).
 *  - [XrSayIt] shows "Say ..." above the button the fingertip hovers (its [InteractionState] is hovered by POKE),
 *    naming its voice command.
 *  - [XrHeardChip] confirms a spoken command: the script hands a phrase to [VoiceCommands], which runs it and marks it
 *    heard.
 *  - [InteractionSoundEffect] plays the synthesised hover, press and release sounds of each button's state.
 *
 * @param autoPlay start with the auto-play loop running.
 */
@Composable
fun FeedbackDemo(modifier: Modifier = Modifier, autoPlay: Boolean = true) {
    var ran by remember { mutableStateOf<String?>(null) }
    val voice = remember { VoiceCommands(ScriptedSpeech) }
    val heard by voice.heard.collectAsState()
    val all = sampleCommands(heard = heard, onRun = { ran = it })
    val panelCommands = all.take(FeedbackPanel.Count)
    val latestAll by rememberUpdatedState(all)
    val latestPanel by rememberUpdatedState(panelCommands)
    val source = remember { SimulatedHandSource(headPose = { HeadPose.DEFAULT }, clock = SystemClock::uptimeMillis) }
    val poke = remember { PokeStateMachine() }
    val policy = remember { HandCoachPolicy(HandCoachConfig(firstUseDelayMs = 500, idleMs = 2_500), startMs = SystemClock.uptimeMillis()) }
    var playing by remember { mutableStateOf(autoPlay) }
    var frame by remember { mutableStateOf(HandsFrame.EMPTY) }
    var result by remember { mutableStateOf(PokeResult(emptyList())) }
    var coach by remember { mutableStateOf(false) }

    LaunchedEffect(source) {
        startSimHands(source)
        val script = FeedbackScript(source) {
            val spoken = latestAll[SpokenIndex]
            if (voice.handle(SpeechResult(listOf(SpeechAlternative(spoken.label)), isFinal = true), latestAll) != null) {
                policy.onInteraction(SystemClock.uptimeMillis())
            }
        }
        var startMs: Long? = null
        var next = 0
        // Clears the heard mark after its time; the script hands phrases to voice.handle.
        launch { voice.run(commands = { latestAll }) }
        source.frames.collect { f ->
            frame = f
            if (playing) {
                val t0 = startMs ?: f.timeMs.also { startMs = it }
                val t = (f.timeMs - t0) % FeedbackLoopMs
                if (next >= FeedbackSteps.size && t < FeedbackSteps.last().atMs) next = 0
                while (next < FeedbackSteps.size && FeedbackSteps[next].atMs <= t) { FeedbackSteps[next].action(script); next++ }
            } else startMs = null
            val p = latestPanel
            val tip = f.right?.takeIf { it.tracked }?.get(HandJoint.INDEX_TIP)?.position
            val r = poke.update(tip?.let { FeedbackPanel.pose.inverseTransformPoint(it) }, FeedbackPanel.buttons { p[it].enabled }, f.timeMs)
            result = r
            r.clicked?.let { i -> p.getOrNull(i)?.onClick?.invoke(); policy.onInteraction(f.timeMs) }
            coach = policy.update(f.timeMs, handTracked = f.right?.tracked == true || f.left?.tracked == true)
        }
    }
    DisposableEffect(source) { onDispose { source.stop() } }

    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.feedback_intro), style = XrType.Meta, color = XrThemes.Additive.colors.meta)
        OutlinedButton(onClick = { playing = !playing }) {
            Text(stringResource(if (playing) R.string.feedback_auto_stop else R.string.feedback_auto_start))
        }
        Text(ran?.let { stringResource(R.string.feedback_ran, it) } ?: stringResource(R.string.feedback_none),
            style = XrType.Body, color = XrThemes.Additive.colors.textHi)
        FeedbackViewport(frame, result, panelCommands, heard, coach, { policy.dismiss(SystemClock.uptimeMillis()); coach = false },
            Modifier.fillMaxWidth().weight(1f))
    }
}

@Composable
private fun FeedbackViewport(
    frame: HandsFrame,
    poke: PokeResult,
    commands: List<XrCommand>,
    heard: String?,
    coach: Boolean,
    onDismissCoach: () -> Unit,
    modifier: Modifier,
) {
    val sayFormat = stringResource(R.string.feedback_say)
    val heardFormat = stringResource(R.string.feedback_heard)
    // The poke result as interaction states: the right index fingertip hovers and presses.
    val states = poke.toInteractionStates(Interactor(InteractorKind.POKE, HandSide.RIGHT))
    val player = rememberXrSoundPlayer()
    commands.indices.forEach { i -> InteractionSoundEffect(states.getOrElse(i) { InteractionState.IDLE }, player) }
    BoxWithConstraints(modifier.background(Color.Black)) {
        XrThemeProvider(XrThemes.Mrtk3Style) {
            val theme = LocalXrTheme.current
            Box(Modifier.align(Alignment.Center).size(FeedbackPanel.WidthDp.dp, FeedbackPanel.HeightDp.dp)
                .xrGlass(theme.colors.panel, theme.shapes.panel, theme.colors)) {
                FeedbackPanel.rects.forEachIndexed { i, r ->
                    val c = commands.getOrNull(i) ?: return@forEachIndexed
                    val state = states.getOrElse(i) { InteractionState.IDLE }
                    XrSayIt(sayFormat.format(c.label), state, Modifier.offset(r.left.dp, r.top.dp)) {
                        PressableButton(c, state.toPressVisual(), size = r.width.dp)
                    }
                }
            }
        }
        // The hand, projected flat onto the panel's plane, drawn over a box centred like the panel.
        val joints = frame.right?.takeIf { it.tracked }?.joints?.let { projectToPanel(it, FeedbackPanel.pose, FeedbackPanel.MetresPerDp) }
        Box(Modifier.align(Alignment.Center).requiredSize(maxWidth, maxHeight)) {
            SimHandOverlay(joints.orEmpty(), stringResource(R.string.feedback_caption))
        }
        XrHeardChip(heard?.let { heardFormat.format(it) }, Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
        XrHandCoach(
            stringResource(R.string.feedback_coach), Modifier.align(Alignment.TopCenter).padding(top = 8.dp), visible = coach,
            gestures = listOf(HandCoachGesture.POKE, HandCoachGesture.PINCH), handSize = 120.dp,
            dismissLabel = stringResource(R.string.feedback_coach_dismiss), onDismiss = onDismissCoach,
        )
    }
}
