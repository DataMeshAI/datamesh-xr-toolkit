// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.core.content.ContextCompat
import com.datamesh.xr.toolkit.entity.FixedPoseLocator
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.render.MutableXrUiData
import com.datamesh.xr.toolkit.render.XrUiSpatialPanels
import com.datamesh.xr.toolkit.render.rememberXrUiHost
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.LimitsResult
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiHighlight
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import com.datamesh.xr.toolkit.voice.CommandMatcher
import com.datamesh.xr.toolkit.voice.SpeechState
import com.datamesh.xr.toolkit.voice.SystemSpeechEngine
import com.datamesh.xr.toolkit.voice.VoiceCommands
import androidx.xr.scenecore.scene
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.plus

/**
 * The app: three synthetic pumps, pump B in alarm, and five views ([PumpViews]), UI descriptions shown by the
 * toolkit's renderer once the pre-display check has passed them for the industrial-glasses rule profile and the
 * detected device.
 *
 * - Data: [FakeDataSource], sampled every second into the renderer's data.
 * - Actions: [PumpActions]; a button or its voice phrase runs them, and [PumpAudit] logs each.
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

    // Data: synthetic, a pure function of the time.
    val source = remember { FakeDataSource(clock()) }
    val data = remember { MutableXrUiData().also { source.update(it, clock()) } }
    LaunchedEffect(source, updateMs) {
        if (updateMs == null) return@LaunchedEffect
        while (true) {
            source.update(data, clock())
            delay(updateMs)
        }
    }

    // Actions: the app decides what each does, and which need a confirmation (only Submit).
    val audit = remember { PumpAudit() }
    var view by remember { mutableStateOf(startView) }
    val actions = remember {
        PumpActions.registry(
            onInvoke = { call -> audit.record(call, clock()) },
            navigate = { next -> message = null; view = next },
            submit = { fields -> message = PumpActions.submitMessage(fields) },
        )
    }

    // Limits: the industrial-glasses rule profile against the detected device profile (the Aura's off Android XR, so
    // the flat card is checked as it would be on the glasses).
    val profile = device?.detected?.profile ?: BuiltInDeviceProfiles.XrealAura
    val limits = remember(profile) {
        when (val r = LayoutLimits.of(RuleProfiles.IndustrialGlasses, profile)) {
            is LimitsResult.Ok -> r.limits
            is LimitsResult.Incompatible -> null.also { Log.w(PumpDevice.LogTag, "no generated views on ${profile.id}: ${r.reasons}") }
        }
    }
    val host = if (limits != null) {
        val check = remember { PumpViews.check() }
        rememberXrUiHost(limits, actions, data, check = check, onRejected = { r ->
            Log.w(PumpDevice.LogTag, "view refused: $r")
            message = "The view was refused by the pre-display check"
        })
    } else {
        rememberXrUiHost(actions, data, check = { _, _ -> listOf(refusedEverywhere) })
    }
    // The current view: the overview first, then whichever view an action asks for.
    LaunchedEffect(host, view) { host.submit(PumpViews.load(context.assets, view)) }

    // Voice: the buttons' labels are their voice phrases ("Details", "Sensor location", ...).
    val speech = remember { SystemSpeechEngine(context) }
    val voice = remember { VoiceCommands(speech, CommandMatcher()) }
    DisposableEffect(speech) { onDispose { speech.close() } }
    LaunchedEffect(voice, host) { voice.run(commands = { host.voiceCommands }) }
    val speechState by speech.state.collectAsState()
    val heard by voice.heard.collectAsState()
    host.heard = heard
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) speech.start()
    }

    // The device's hands give the head pose the pumps are placed from.
    val hands = device?.hands
    LaunchedEffect(hands) {
        hands ?: return@LaunchedEffect
        hands.start(this + Dispatchers.Main)
        try { kotlinx.coroutines.awaitCancellation() } finally { hands.stop() }
    }
    val session = device?.session
    // The pumps' poses go into a locator once they are placed; the view's anchors say which pump to outline.
    val locator = remember { FixedPoseLocator() }
    val highlights = host.doc?.anchors.orEmpty().associate { it.entityId to highlightStyle(it.highlight) }
    var eye by remember { mutableStateOf<Pose3?>(null) }
    PumpScene(session, hands, data, locator, highlights, eyeFromPanel, onEye = { eye = it })

    // In Full Space, once the eye is known: each card in a panel of its own at its slot's pose, the row centred on the
    // line of sight to the anchored entity (pump B), and the main panel keeps only the status strip, under the cards.
    val placement = if (session != null && eye != null) {
        XrUiSpatialPanels(host, session, eye, entityPose = { anchor -> locator.fix(anchor.entityId).takeIf { it.found } })
    } else null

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
    val listening = speechState == SpeechState.LISTENING
    val voiceAvailable = speechState != SpeechState.UNAVAILABLE
    val onListen: (Boolean) -> Unit = { on ->
        when {
            !on -> speech.stop()
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED -> speech.start()
            else -> microphone.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    if (session != null) {
        StatusStripPanel(session, placement) { StatusStrip(deviceLine, message, listening, voiceAvailable, onListen) }
    }

    run {
        PumpScreen(
            host = host,
            device = deviceLine,
            message = message,
            listening = listening,
            voiceAvailable = voiceAvailable,
            onListen = onListen,
            modifier = Modifier.onSizeChanged { contentPx = it },
        )
    }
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
