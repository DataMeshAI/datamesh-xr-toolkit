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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.core.content.ContextCompat
import com.datamesh.xr.toolkit.entity.FixedPoseLocator
import com.datamesh.xr.toolkit.render.MutableXrUiData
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
 * - The cards are drawn in the main panel, which is sized to them once (no empty main panel); the pumps stand in a
 *   row in front of the wearer, placed once from the head pose in Full Space, and the entities the view anchors to
 *   are outlined ([PumpScene]).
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
) {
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
    var view by remember { mutableStateOf(PumpViews.Overview) }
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
    PumpScene(session, hands, data, locator, highlights, eyeFromPanel)

    // The main panel is sized to the card once, in Full Space, so no empty panel shows around it.
    var contentPx by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(session, contentPx) {
        if (session != null && contentPx.width > 0) {
            awaitFullSpace(session)
            sizeMainPanelToContent(session, contentPx.width, contentPx.height)
        }
    }

    PumpTheme {
        PumpScreen(
            host = host,
            device = device?.detected?.summary() ?: "not Android XR",
            message = message,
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
