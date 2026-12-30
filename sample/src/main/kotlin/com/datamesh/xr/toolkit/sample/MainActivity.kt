// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.os.Bundle
import android.content.Intent
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.ui.XrListItem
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
 * (`simulated` or `device`) overrides the default mode. In Device mode the `uiView` extra (one of the pump views, for
 * example `pump-overview`) also shows that view with toolkit-render, each card at its slot's pose ([GeneratedUiPanels]).
 *
 * Device mode is the default on an Android XR device (one with the spatial API and a session); it asks for the
 * hand-tracking, head-tracking and scene-understanding permissions only when it is entered, and falls back to
 * Simulated when hand tracking is denied or unavailable. Everywhere else the sample is Simulated only.
 */
class MainActivity : ComponentActivity() {
    private lateinit var device: DeviceXr
    private var mode by mutableStateOf(SampleMode.SIMULATED)

    /** The selected tab, an index into [SampleTabs]. */
    private var tab by mutableIntStateOf(0)

    /** Whether the diagnostics readout is drawn over every tab (the Diagnostics switch). */
    private var diagnostics by mutableStateOf(false)

    /** Why the sample left Device mode on its own (a string resource), if it did. */
    private var fellBack by mutableStateOf<Int?>(null)

    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (mode == SampleMode.DEVICE) device.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = (savedInstanceState?.getInt(KEY_TAB) ?: intent.getIntExtra("tab", 0)).coerceIn(SampleTabs.indices)
        SampleFlags.manipJitterMm = intent.getFloatExtra("manipJitterMm", 0f)
        SampleFlags.manipSmooth = intent.getBooleanExtra("manipSmooth", false)
        SampleFlags.manipFarDriftM = intent.getFloatExtra("manipFarDriftM", 0f)
        SampleFlags.manipFarGraceMs = if (intent.hasExtra("manipFarGraceMs")) intent.getLongExtra("manipFarGraceMs", 200L) else null
        uiView(intent)
        device = DeviceXr(this)
        val asked = intent.getStringExtra("mode")
        device.create { session -> if (session != null && asked != "simulated") enterDevice() }
        setContent {
            // On a headset everything on the main panel is drawn larger (text and targets alike): see xrContentScale.
            val base = LocalDensity.current
            val scale = if (device.xrCapable) xrContentScale(LocalConfiguration.current.screenWidthDp) else 1f
            CompositionLocalProvider(LocalDensity provides Density(base.density * scale, base.fontScale)) {
                MaterialTheme(colorScheme = AdditiveColors.scheme) {
                    Surface(Modifier.fillMaxSize(), color = Color.Black) {
                        LaunchedEffect(device.hands, mode) {
                            if (mode == SampleMode.DEVICE && (device.hands == HandAvailability.NO_PERMISSION || device.hands == HandAvailability.UNSUPPORTED)) {
                                fellBack = device.status(SystemClock.uptimeMillis())
                                enterSimulated()
                            }
                        }
                        SampleShell(tab, { tab = it }, Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding(),
                            modeBar = { ModeBar() }) { t, m ->
                            val deviceContent = t.device
                            if (mode == SampleMode.DEVICE && deviceContent != null && device.session != null) deviceContent(m, device)
                            else t.content(m)
                        }
                        val view = uiView
                        if (mode == SampleMode.DEVICE && view != null) GeneratedUiPanels(device, view, uiEyeEstimate)
                        if (diagnostics) Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                            SampleDiagnosticsOverlay(Modifier.align(Alignment.TopEnd).padding(8.dp))
                        }
                    }
                }
            }
        }
    }

    /** `am start` with a `tab` extra while the sample runs switches the tab in place (singleTop), panels and all. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra("tab")) tab = intent.getIntExtra("tab", tab).coerceIn(SampleTabs.indices)
        if (intent.hasExtra("uiView")) uiView(intent)
    }

    /** The pump view to show with toolkit-render ([GeneratedUiPanels]), from the `uiView` extra; null for none. */
    private var uiView by mutableStateOf<String?>(null)

    /** Whether [GeneratedUiPanels] places from an eye estimated in front of the main panel (the emulator only). */
    private var uiEyeEstimate by mutableStateOf(false)

    private fun uiView(intent: Intent) {
        uiView = intent.getStringExtra("uiView")?.takeIf { it in PumpViews }
        uiEyeEstimate = intent.getBooleanExtra("uiEyeEstimate", false)
    }

    /** The Simulated / Device switch and the one-line status, wrapping onto a second line when the window is narrow. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun ModeBar() {
        // Refreshed with every hand frame in Device mode, so "no hands seen" follows the hands.
        val frame = device.frame
        val now = SystemClock.uptimeMillis()
        val status = when {
            mode == SampleMode.DEVICE -> stringResource(device.status(now)) +
                (if (frame.head == null) " " + stringResource(R.string.device_head_missing, device.head.name.lowercase()) else "") +
                (device.detected?.takeIf { diagnostics }?.let { " " + stringResource(R.string.device_profile, it.summary()) } ?: "")
            fellBack != null -> stringResource(R.string.mode_fell_back, stringResource(fellBack!!))
            device.session == null -> stringResource(R.string.mode_simulated_only)
            else -> stringResource(R.string.mode_simulated_chosen)
        }
        FlowRow(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = mode == SampleMode.SIMULATED, onClick = { enterSimulated() },
                label = { Text(stringResource(R.string.mode_simulated)) })
            FilterChip(selected = mode == SampleMode.DEVICE, enabled = device.session != null, onClick = { fellBack = null; enterDevice() },
                label = { Text(stringResource(R.string.mode_device)) })
            FilterChip(selected = diagnostics, onClick = { diagnostics = !diagnostics },
                label = { Text(stringResource(R.string.diag_switch)) })
            Text(status, style = XrType.Meta, color = AdditiveColors.scheme.onSurface)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_TAB, tab)
    }

    override fun onResume() {
        super.onResume()
        if (mode == SampleMode.DEVICE) device.resume()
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

    private companion object {
        const val KEY_TAB = "tab"
    }
}

/** How wide, in dp, the sample lays out its main panel on a headset: about a small landscape tablet's width. */
internal const val XrLayoutWidthDp = 1100f

/**
 * How much larger the main panel draws everything on a headset than on a phone: text, icons and targets alike, so that
 * a main panel [widthDp] wide is laid out [XrLayoutWidthDp] wide (between 1 and 2 times). In Device mode the main panel
 * is about 1445 dp wide on an XREAL Aura ([DeviceXr.MainPanelWidthM]), so 1.3 times: 17 sp body text reads at about
 * 22 sp and a 48 dp target is about 63 dp, about 0.8 and 2.2 degrees at the panel's distance.
 */
internal fun xrContentScale(widthDp: Int): Float = (widthDp / XrLayoutWidthDp).coerceIn(1f, 2f)

/** From this width (and wider than tall) the tabs move from a row on top to a rail on the left. */
internal val RailMinWidth = 600.dp

/**
 * The least height a tab is laid out at: shorter windows scroll the tab instead of squashing or clipping it. The demos
 * are designed (and their screenshot tests drawn) about 900 dp tall.
 */
internal val TabMinHeight = 900.dp

/**
 * The sample's frame, responsive to the window: on a wide window (a headset's landscape panel, a tablet, a phone on its
 * side) the tabs are a scrolling rail on the left and the mode bar sits over the content; on a narrow one (a phone held
 * upright) the mode bar and a scrolling tab row sit on top. Either way the tab's content scrolls vertically when the
 * window is shorter than [TabMinHeight], so nothing is clipped.
 */
@Composable
internal fun SampleShell(
    tab: Int,
    onTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
    modeBar: @Composable () -> Unit = {},
    content: @Composable (SampleTab, Modifier) -> Unit,
) {
    val selected = tab.coerceIn(SampleTabs.indices)
    BoxWithConstraints(modifier) {
        if (maxWidth >= RailMinWidth && maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize()) {
                TabRail(selected, onTab, Modifier.width(RailWidth).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    modeBar()
                    TabContent(SampleTabs[selected], content)
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                modeBar()
                ScrollableTabRow(selectedTabIndex = selected, edgePadding = 0.dp) {
                    SampleTabs.forEachIndexed { i, t ->
                        Tab(selected = selected == i, onClick = { onTab(i) }, text = { Text(stringResource(t.label)) })
                    }
                }
                TabContent(SampleTabs[selected], content)
            }
        }
    }
}

private val RailWidth = 220.dp

/** The tabs as a vertical list that scrolls: every tab reachable, none cut off, each row a 56 dp target. */
@Composable
private fun TabRail(selected: Int, onTab: (Int) -> Unit, modifier: Modifier) {
    XrThemeProvider(XrThemes.Additive) {
        Column(modifier.background(AdditiveColors.scheme.surfaceContainer).verticalScroll(rememberScrollState()).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SampleTabs.forEachIndexed { i, t ->
                XrListItem(stringResource(t.label), onClick = { onTab(i) }, selected = selected == i)
            }
        }
    }
}

/** A tab's content at the window's height, or at [TabMinHeight] and scrolling when the window is shorter. */
@Composable
private fun ColumnScope.TabContent(tab: SampleTab, content: @Composable (SampleTab, Modifier) -> Unit) {
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val height = if (maxHeight < TabMinHeight) TabMinHeight else maxHeight
        // A new scroll position per tab: each starts at its top.
        key(tab) {
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                content(tab, Modifier.fillMaxWidth().height(height))
            }
        }
    }
}

/**
 * Launch options for recording comparisons (adb `am start` extras), read once when the activity is created:
 * `manipJitterMm` adds simulated tracking jitter to the Manipulation tab's hands, `manipSmooth` turns on its
 * manipulator's smoothing, `manipFarDriftM` plays the far-grab drift check instead of the usual script
 * ([ManipulationScene.farDriftM]) and `manipFarGraceMs` sets its manipulator's `farGrabGraceMs`. All off by default, so
 * the screenshots are unchanged.
 */
internal object SampleFlags {
    var manipJitterMm = 0f
    var manipSmooth = false
    var manipFarDriftM = 0f
    var manipFarGraceMs: Long? = null
}
