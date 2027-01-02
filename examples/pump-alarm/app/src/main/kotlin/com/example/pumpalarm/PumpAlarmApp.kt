// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import com.datamesh.xr.toolkit.entity.FixedPoseLocator
import com.datamesh.xr.toolkit.interaction.InputArbiter
import com.datamesh.xr.toolkit.kit.industrial.IndustrialKit
import com.datamesh.xr.toolkit.kit.industrial.IndustrialScene
import com.datamesh.xr.toolkit.kit.industrial.MutableIndustrialTrendData
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.render.MutableXrUiData
import com.datamesh.xr.toolkit.render.XrUiHeadDrift
import com.datamesh.xr.toolkit.render.XrUiHost
import com.datamesh.xr.toolkit.render.rememberXrUiDriftingHead
import com.datamesh.xr.toolkit.render.XrUiSpatialPanels
import com.datamesh.xr.toolkit.render.XrUiViewTransition
import com.datamesh.xr.toolkit.render.XrUiVoiceConfirm
import com.datamesh.xr.toolkit.render.rememberXrUiHost
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.LimitsResult
import com.datamesh.xr.toolkit.spec.RuleProfile
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiHighlight
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import com.datamesh.xr.toolkit.voice.CommandMatcher
import com.datamesh.xr.toolkit.voice.ReadBackGate
import com.datamesh.xr.toolkit.voice.SpeechState
import com.datamesh.xr.toolkit.voice.SystemSpeechEngine
import com.datamesh.xr.toolkit.voice.SystemTextToSpeech
import com.datamesh.xr.toolkit.voice.VoiceCommands
import androidx.xr.scenecore.scene
import kotlinx.coroutines.Dispatchers
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus

/**
 * The app: three synthetic pumps, pump B in alarm, and five views ([PumpViews]), UI descriptions shown by the
 * toolkit's renderer once the pre-display check has passed them for the industrial-glasses rule profile and the
 * detected device. The industrial kit draws the views' kit nodes: the trend, the cutaway of pump B with the sensor
 * highlighted on it, the spoken note and the reading confirmed digit by digit.
 *
 * - Data: [FakeDataSource], sampled every second into the renderer's data and the kit's trend data.
 * - Actions: [PumpActions]; a button or its voice phrase runs them, and [PumpAudit] logs each. Submit is held to
 *   confirm and refuses an empty record; a record submitted clears the fields.
 * - The pumps stand in a row in front of the wearer, placed once from the head pose in Full Space, and the entities
 *   the view anchors to are outlined ([PumpScene]). Each card then goes in a panel of its own at its slot's pose
 *   ([XrUiSpatialPanels]), the row below the line of sight to pump B; the main panel keeps a status strip, sized to
 *   it once (no empty main panel). Off Android XR the cards are drawn in the main panel.
 *
 * [device] is null off Android XR (a phone, a test): the app is then the cards alone. [clock] and [updateMs] (null:
 * sample once) are for tests.
 */
@Composable
fun PumpAlarmApp(
    device: PumpDevice? = null,
    eyeFromPanel: Boolean = false,
    clock: () -> Long = SystemClock::uptimeMillis,
    updateMs: Long? = FakeDataSource.UpdateMs,
    startView: String = PumpViews.Overview,
) {
    // The theme for the display: every panel of the app takes it, the cards' panels too.
    PumpTheme(PumpThemes.forDevice(device?.detected?.profile ?: BuiltInDeviceProfiles.XrealAura)) {
        PumpAlarmContent(device, eyeFromPanel, clock, updateMs, startView)
    }
}

@Composable
private fun PumpAlarmContent(device: PumpDevice?, eyeFromPanel: Boolean, clock: () -> Long, updateMs: Long?, startView: String) {
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }

    // Data: synthetic, a pure function of the time; the trend's points go to the industrial kit.
    val source = remember { FakeDataSource(clock()) }
    val trends = remember { MutableIndustrialTrendData() }
    val data = remember { MutableXrUiData().also { source.update(it, clock(), trends) } }
    LaunchedEffect(source, updateMs) {
        if (updateMs == null) return@LaunchedEffect
        while (true) {
            source.update(data, clock(), trends)
            delay(updateMs)
        }
    }

    // Actions: the app decides what each does, and which need a confirmation (only Submit).
    val audit = remember { PumpAudit() }
    var view by remember { mutableStateOf(startView) }
    val shown = remember { arrayOfNulls<XrUiHost>(1) }   // the host, for the submit action (made before it)
    val actions = remember {
        PumpActions.registry(
            onInvoke = { call -> audit.record(call, clock(), PumpActions.outcome(call.actionId, call.fields)) },
            navigate = { next -> message = null; view = next },
            submit = { fields ->
                message = PumpActions.submitMessage(fields)
                // Submitted: the fields are cleared and the overview comes back, so the next record starts empty and
                // nothing on screen still looks like an unsent reading.
                if (PumpActions.submittable(fields)) {
                    shown[0]?.clearFields()
                    view = PumpViews.Overview
                }
            },
        )
    }

    // The industrial kit: the trend's points, pump B's cutaway model and the read-backs spoken.
    val tts = remember { SystemTextToSpeech(context) }
    DisposableEffect(tts) { onDispose { tts.close() } }
    val cutaways = remember { PumpCutaways() }
    val kits = remember { listOf(IndustrialKit(trends = trends, cutaways = cutaways, voice = tts)) }

    // Limits: the industrial-glasses rule profile against the detected device profile (the Aura's off Android XR, so
    // the flat card is checked as it would be on the glasses). A debug build can switch to the immersive-VR rule
    // profile with adb (device check D9; DebugHooks): new limits make a new host, which shows the view again.
    val profile = device?.detected?.profile ?: BuiltInDeviceProfiles.XrealAura
    var rule by remember { mutableStateOf(RuleProfiles.IndustrialGlasses) }
    val limits = remember(profile, rule) {
        when (val r = LayoutLimits.of(rule, profile)) {
            is LimitsResult.Ok -> r.limits
            is LimitsResult.Incompatible -> null.also { Log.w(PumpDevice.LogTag, "no generated views on ${profile.id}: ${r.reasons}") }
        }
    }
    // The pumps' poses go into a locator once they are placed; the view's anchors say which pump to outline. The
    // check's worker reads the same locator, and the eye the cards are placed from, for the rough cover check.
    val locator = remember { FixedPoseLocator() }
    val sceneHead = remember { AtomicReference<Pose3?>(null) }
    // The eye the pumps were placed from, once, for the whole session (PumpScene).
    var eye by remember { mutableStateOf<Pose3?>(null) }
    val host = if (limits != null) {
        val check = remember {
            PumpViews.check(scene = { PumpViews.scene(sceneHead.get(), locator) }, onReport = { r ->
                for (w in PumpViews.warnings(r)) Log.w(PumpDevice.LogTag, "pre-display warning (a rough check) $w")
            })
        }
        rememberXrUiHost(limits, actions, data, check = check, onRejected = { r ->
            Log.w(PumpDevice.LogTag, "view refused: $r")
            message = "The view was refused by the pre-display check"
        }, kits = kits)
    } else {
        rememberXrUiHost(actions, data, check = { _, _ -> listOf(refusedEverywhere) }, kits = kits)
    }
    shown[0] = host
    // Submit is held to confirm. Hands-free, it is confirmed in two steps instead: its label arms it, then "Confirm"
    // said on its own runs it (docs/render.md, "Confirming without a pointer").
    remember(host) {
        XrUiVoiceConfirm(listOf("Confirm"), prompt = { "Say \"Confirm\" to $it" }).also { host.voiceConfirm = it }
    }
    // Switching views: the transition waits while a hand holds a control in the app's arbiter, releases the old
    // view's claims and fades the new view in (docs/render.md, "Switching views"). The cards here are pressed with
    // the system's pointer, which claims nothing in the arbiter, so for it the swap is at once; a press that began
    // on the old view still never reaches the new one. Set before the first submit.
    val arbiter = remember { InputArbiter() }
    remember(host) { XrUiViewTransition(arbiter = arbiter).also { host.transition = it } }
    // The current view: the overview first, then whichever view an action asks for. Submitted again once the pumps are
    // placed, so the pre-display check's cover check runs with the scene (the first check, at launch, has none).
    val sceneKnown = eye != null
    LaunchedEffect(host, view, sceneKnown) { host.submit(PumpViews.load(context.assets, view)) }

    // Device check D5: "Swap view in 2 s (test)" swaps to another view two seconds after it is pressed, so the
    // wearer can be pinching on a button when the new view comes. The timer is the app's, not the view's: it runs
    // on across the swap, and pressing again starts it over.
    val scope = rememberCoroutineScope()
    var swap by remember { mutableStateOf<Job?>(null) }
    val onSwapLater: () -> Unit = {
        swap?.cancel()
        message = "Swapping the view in 2 s"
        swap = scope.launch {
            delay(SwapDelayMs)
            message = null
            view = PumpViews.swapTarget(view)
        }
    }

    // Debug builds: the same swap, and the rule profile, driven with adb (DebugHooks; nothing in a release build).
    DebugHooks(onSwapLater = onSwapLater, onRuleProfile = { id ->
        ruleProfileFor(id, rule)?.let { next ->
            rule = next
            message = "Rule profile: ${next.id}"
            Log.i(PumpDevice.LogTag, "rule profile ${next.id}")
        }
    })

    // Voice: the buttons' labels are their voice phrases ("Details", "Sensor location", ...). Speech that names no
    // command goes to the host: a held button's confirmation, or a field of the kit being dictated.
    val system = remember { SystemSpeechEngine(context) }
    // Debug builds: speech typed in with adb, for the emulator. Whatever the microphone hears while a read-back is
    // spoken is dropped (ReadBackGate): it is the app's own voice.
    val speech = remember(system) { ReadBackGate(system, tts.speaking) }.let { rememberDebugSpeech(it) }
    // Glasses: a command is also named by its leading words ("fill", "fill in records" for "Fill in record") when they
    // name only one command of the view (CommandMatcher.forGlasses); a held or confirmed action keeps its confirmation.
    // Keywords (PumpVoice.Keywords): a word the recogniser hears reliably names its command when it mishears the rest
    // ("billion record" on an XREAL Aura for "fill in record"), if no other command of the view has it.
    val voice = remember(speech) { VoiceCommands(speech, CommandMatcher.forGlasses().apply { keywordsByLabel(PumpVoice.Keywords) }) }
    DisposableEffect(system) { onDispose { system.close() } }
    LaunchedEffect(voice, host) {
        voice.run(commands = { host.voiceCommands }, onUnmatched = { r ->
            // Speech that names no command goes to the host (a held button's confirmation, a field being dictated).
            // Otherwise: what the recogniser heard, to logcat (every alternative) and, briefly, to the status strip.
            if (!host.onUnmatchedSpeech(r.text)) {
                Log.i(PumpDevice.LogTag, "voice: no command matches ${r.alternatives.joinToString(" | ") { "\"${it.text}\"" }} " +
                    "(commands: ${host.voiceCommands.joinToString { it.label }})")
                message = "Didn't catch that: \"${r.text}\""
            }
        })
    }
    val speechState by speech.state.collectAsState()
    val heard by voice.heard.collectAsState()
    host.heard = heard
    // Voice by push to talk (PumpTalk): the recogniser listens only while "Hold to talk" is held, never between.
    val talk = rememberPumpTalk(speech, tts.speaking)
    val talking by talk.talk.status.collectAsState()

    // The device's hands give the head pose the pumps are placed from.
    val hands = device?.hands
    // Four fingers forward, palm up, is "Hold to talk" too, hands-free (PumpTalkGesture).
    PumpTalkGesture(hands, talk.talk, talk.hasMicrophone)
    LaunchedEffect(hands) {
        hands ?: return@LaunchedEffect
        hands.start(this + Dispatchers.Main)
        try { kotlinx.coroutines.awaitCancellation() } finally { hands.stop() }
    }
    val session = device?.session
    // An anchor the kit highlights (the cutaway's focus: the sensor) is drawn by the kit only: one overlay per part.
    val highlights = appHighlights(host.doc, host.sceneContent)
    PumpScene(session, hands, data, locator, highlights, eyeFromPanel, cutaways,
        minTextArcmin = limits?.minTextArcmin ?: PumpLayout.DefaultMinTextArcmin, onEye = { eye = it })
    // The kit's 3D content: pump B's cutaway in place of the whole pump, and the sensor's highlight on it.
    IndustrialScene(host, cutaways, session, eye?.position, entityPose = { a -> locator.fix(a.entityId).takeIf { it.found } })

    // Device check D6: an arrow at the edge of view toward pump B while it is out of view, head-locked.
    if (session != null) PumpArrowPanel(session, hands, locator, limits)

    // In Full Space, once the eye is known: each card in a panel of its own at its slot's pose, the row centred on the
    // line of sight to the anchored entity (pump B), and the main panel keeps only the status strip, under the cards.
    // The panels draw with the current host, so a new host (after a rule profile switch) needs nothing more.
    //
    // The pumps stand for equipment fixed in the world and never move. The cards are placed from the same eye at first;
    // when the wearer has changed posture (sat down, stood up, stepped aside: XrUiHeadDrift; turning the head does not
    // count) they are placed again from the live eye, about the same pumps, fading in through the view transition,
    // never during a press, a hold or a swap.
    // Not on the emulator: its eye is estimated from the main panel, not the head the frames report.
    val cardsHead = rememberXrUiDriftingHead(
        host, eye, if (eyeFromPanel) null else hands,
        busy = { swap?.isActive == true },
        onReplace = { from, to ->
            Log.i(PumpDevice.LogTag, "cards placed again from the live eye: the wearer moved ${"%.2f".format(XrUiHeadDrift.moveM(from, to))} m " +
                "(eye ${to.position}, was ${from.position})")
        },
    )
    SideEffect { sceneHead.set(cardsHead) }
    val placement = if (session != null && cardsHead != null) {
        XrUiSpatialPanels(host, session, cardsHead, entityPose = { anchor -> locator.fix(anchor.entityId).takeIf { it.found } })
    } else null
    // Loud, while the app runs: a card over a pump as seen from where the wearer's eye is now (PumpCoverWatch).
    if (placement != null && !eyeFromPanel) PumpCoverWatch(placement, hands, locator, eye)

    // Until the cards have panels of their own the main panel shows them, sized once (no empty main panel). Then it is
    // hidden (docs/android-xr-gotchas.md, "Don't leave an empty main panel"): the app is closed from the system's UI,
    // and the status strip is a small panel of its own beside the cards, at their distance.
    var contentPx by remember { mutableStateOf(IntSize.Zero) }
    val cardsInPanels = placement != null
    LaunchedEffect(session, contentPx, cardsInPanels, eye) {
        val s = session ?: return@LaunchedEffect
        // Not before the pumps are placed: the emulator's eye is read from the main panel as the system put it.
        if (contentPx.width <= 0 || eye == null) return@LaunchedEffect
        awaitFullSpace(s)
        if (cardsInPanels) {
            runCatching { s.scene.mainPanelEntity.setEnabled(false) }.onFailure { Log.w(PumpDevice.LogTag, "main panel not hidden", it) }
        } else {
            sizeMainPanelToContent(s, contentPx.width, contentPx.height)
        }
    }
    val deviceLine = device?.detected?.summary() ?: "not Android XR"
    val voiceAvailable = speechState != SpeechState.UNAVAILABLE
    if (session != null) {
        StatusStripPanel(session, placement) { StatusStrip(deviceLine, message, talking, voiceAvailable, talk.button, onSwapLater) }
    }

    run {
        PumpScreen(
            host = host,
            device = deviceLine,
            message = message,
            talking = talking,
            voiceAvailable = voiceAvailable,
            talk = talk.button,
            onSwapLater = onSwapLater,
            modifier = Modifier.onSizeChanged { contentPx = it },
        )
    }
}
/** How long "Swap view in 2 s (test)" waits. */
const val SwapDelayMs = 2_000L

/**
 * The rule profile a debug hook asks for: [id] (`IndustrialGlasses` or `ImmersiveVR`, any case), the other of the two
 * from [current] when [id] is null, or null for an unknown ID.
 */
fun ruleProfileFor(id: String?, current: RuleProfile): RuleProfile? {
    val both = listOf(RuleProfiles.IndustrialGlasses, RuleProfiles.ImmersiveVR)
    if (id == null) return if (current.id == RuleProfiles.IndustrialGlasses.id) RuleProfiles.ImmersiveVR else RuleProfiles.IndustrialGlasses
    return both.firstOrNull { it.id.equals(id, ignoreCase = true) }
}

/** The solvers' highlight style for a description's anchor highlight. */
fun highlightStyle(h: XrUiHighlight): HighlightStyle = when (h) {
    XrUiHighlight.OUTLINE -> HighlightStyle.OUTLINE
    XrUiHighlight.GLOW -> HighlightStyle.GLOW
    else -> HighlightStyle.NONE
}

/** On a device the rule profile cannot serve, every generated view is refused (the app shows its own text instead). */
private val refusedEverywhere = com.datamesh.xr.toolkit.spec.XrUiIssue(
    com.datamesh.xr.toolkit.spec.XrUiSeverity.ERROR, "app.incompatible", "", "the device cannot show this rule profile's views", 0, 0,
)

/** The example's voice keywords. */
object PumpVoice {
    /**
     * Keywords by button label (`CommandMatcher.keywords`): whole words, each unique among its view's commands. Submit
     * has none: it needs its confirmation anyway, and a keyword would only arm it. On an XREAL Aura "fill in record" was
     * heard as "billion record", "feeling record", "Philly in record" and the like.
     */
    val Keywords: Map<String, List<String>> = mapOf(
        "Fill in record" to listOf("record"),
        "Sensor location" to listOf("sensor", "location"),
        "Add note" to listOf("note"),
        "Save note" to listOf("save"),
    )
}
