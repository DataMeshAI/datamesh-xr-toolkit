// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.input.HandAvailability
import com.datamesh.xr.toolkit.theme.AdditiveColors
import com.datamesh.xr.toolkit.theme.XrType

/**
 * One screen of the sample: a tab [label] and its [content]. [device], when set, replaces [content] in Device mode: the
 * same toolkit logic on the device's hands, head pose, planes and anchors.
 */
internal class SampleTab(
    @StringRes val label: Int,
    val device: (@Composable (Modifier, DeviceXr) -> Unit)? = null,
    val content: @Composable (Modifier) -> Unit,
)

/** The sample's screens, one line each, in tab order. */
internal val SampleTabs: List<SampleTab> = listOf(
    SampleTab(R.string.tab_gallery) { ComponentGallery(it) },
    SampleTab(R.string.tab_hand_menu, device = { m, d -> DeviceHandMenu(d, m) }) { HandMenuDemo(it) },
    SampleTab(R.string.tab_voice) { VoiceDemo(it) },
    SampleTab(R.string.tab_controls) { ControlsDemo(it) },
    SampleTab(R.string.tab_placement, device = { m, d -> DevicePlacement(d, m) }) { PlacementDemo(it) },
    SampleTab(R.string.tab_far_pinch, device = { m, d -> DeviceFarPinch(d, m) }) { FarPinchDemo(it, systemPanel = true) },
    SampleTab(R.string.tab_themes) { ThemesDemo(it) },
    SampleTab(R.string.tab_manipulation, device = { m, d -> DeviceManipulation(d, m) }) { ManipulationDemo(it, constraintToggles = true) },
    SampleTab(R.string.tab_replay) { ReplayDemo(it) },
    SampleTab(R.string.tab_solvers, device = { m, d -> DeviceSolvers(d, m) }) { SolversDemo(it, chainToggle = true) },
    SampleTab(R.string.tab_own_controls) { OwnControlsDemo(it) },
    SampleTab(R.string.tab_lists) { ListsDemo(it) },
    SampleTab(R.string.tab_feedback) { FeedbackDemo(it) },
    SampleTab(R.string.tab_stick) { StickDemo(it) },
    SampleTab(R.string.tab_focus_list) { FocusListDemo(it) },
    SampleTab(R.string.tab_modality) { ModalityDemo(it) },
)

/**
 * The sample: one tab per screen in [SampleTabs], and a Simulated / Device switch for the hand pages. Start it on a
 * given screen with the `tab` extra (its index), for example
 * `adb shell am start -S -n com.datamesh.xr.toolkit.sample/.MainActivity --ei tab 4` when recording. The `mode` extra
 * (`simulated` or `device`) overrides the default mode.
 *
 * Device mode is the default on an Android XR device (one with the spatial API and a session); it asks for the
 * hand-tracking, head-tracking and scene-understanding permissions only when it is entered, and falls back to
 * Simulated when hand tracking is denied or unavailable. Everywhere else the sample is Simulated only.
 */
class MainActivity : ComponentActivity() {
    private lateinit var device: DeviceXr
    private var mode by mutableStateOf(SampleMode.SIMULATED)

    /** Whether the diagnostics readout is drawn over every tab (the Diagnostics switch). */
    private var diagnostics by mutableStateOf(false)

    /** Why the sample left Device mode on its own (a string resource), if it did. */
    private var fellBack by mutableStateOf<Int?>(null)

    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (mode == SampleMode.DEVICE) device.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        device = DeviceXr(this)
        val asked = intent.getStringExtra("mode")
        device.create { session -> if (session != null && asked != "simulated") enterDevice() }
        setContent {
            MaterialTheme(colorScheme = AdditiveColors.scheme) {
                Surface(Modifier.fillMaxSize(), color = Color.Black) {
                    var tab by rememberSaveable { mutableIntStateOf(intent.getIntExtra("tab", 0).coerceIn(SampleTabs.indices)) }
                    LaunchedEffect(device.hands, mode) {
                        if (mode == SampleMode.DEVICE && (device.hands == HandAvailability.NO_PERMISSION || device.hands == HandAvailability.UNSUPPORTED)) {
                            fellBack = device.status(SystemClock.uptimeMillis())
                            enterSimulated()
                        }
                    }
                    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
                        ModeBar()
                        ScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp) {
                            SampleTabs.forEachIndexed { i, t ->
                                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(t.label)) })
                            }
                        }
                        Box(Modifier.fillMaxSize()) {
                            val t = SampleTabs[tab.coerceIn(SampleTabs.indices)]
                            val deviceContent = t.device
                            if (mode == SampleMode.DEVICE && deviceContent != null && device.session != null) deviceContent(Modifier.fillMaxSize(), device)
                            else t.content(Modifier.fillMaxSize())
                            if (diagnostics) SampleDiagnosticsOverlay(Modifier.align(Alignment.TopEnd).padding(8.dp))
                        }
                    }
                }
            }
        }
    }

    /** The Simulated / Device switch and the one-line status. */
    @Composable
    private fun ModeBar() {
        // Refreshed with every hand frame in Device mode, so "no hands seen" follows the hands.
        val frame = device.frame
        val now = SystemClock.uptimeMillis()
        val status = when {
            mode == SampleMode.DEVICE -> stringResource(device.status(now)) +
                (if (frame.head == null) " " + stringResource(R.string.device_head_missing, device.head.name.lowercase()) else "")
            fellBack != null -> stringResource(R.string.mode_fell_back, stringResource(fellBack!!))
            device.session == null -> stringResource(R.string.mode_simulated_only)
            else -> stringResource(R.string.mode_simulated_chosen)
        }
        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = mode == SampleMode.SIMULATED, onClick = { enterSimulated() },
                label = { Text(stringResource(R.string.mode_simulated)) })
            FilterChip(selected = mode == SampleMode.DEVICE, enabled = device.session != null, onClick = { fellBack = null; enterDevice() },
                label = { Text(stringResource(R.string.mode_device)) })
            FilterChip(selected = diagnostics, onClick = { diagnostics = !diagnostics },
                label = { Text(stringResource(R.string.diag_switch)) })
            Text(status, style = XrType.Meta, color = AdditiveColors.scheme.onSurface)
        }
    }

    private fun enterDevice() {
        if (device.session == null) return
        mode = SampleMode.DEVICE
        val missing = DeviceXr.PERMISSIONS.filterNot { DeviceXr.granted(this, it) }
        if (missing.isEmpty()) device.start() else askPermissions.launch(missing.toTypedArray())
    }

    private fun enterSimulated() {
        mode = SampleMode.SIMULATED
        device.stop()
    }
}
