// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.content.res.Resources
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.xr.scenecore.AnchorSpace
import androidx.xr.scenecore.Space
import com.datamesh.xr.toolkit.anchors.AnchorTracking
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.ArCoreHandSource
import com.datamesh.xr.toolkit.input.FarPointer
import com.datamesh.xr.toolkit.input.FarPointerConfig
import com.datamesh.xr.toolkit.input.FarPointerResult
import com.datamesh.xr.toolkit.input.FarTarget
import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandRay
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.input.PalmUpConfig
import com.datamesh.xr.toolkit.input.PalmUpRecognizer
import com.datamesh.xr.toolkit.input.PinchConfig
import com.datamesh.xr.toolkit.input.PinchRecognizer
import com.datamesh.xr.toolkit.input.PokeConfig
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.solvers.CardPlacement
import com.datamesh.xr.toolkit.solvers.FollowConfig
import com.datamesh.xr.toolkit.solvers.FollowSolver
import com.datamesh.xr.toolkit.solvers.NearMenuPlacement
import com.datamesh.xr.toolkit.solvers.RenderedPanel
import com.datamesh.xr.toolkit.solvers.TapToPlace
import com.datamesh.xr.toolkit.solvers.TapToPlaceConfig
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationState
import com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulator
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.HandMenu
import com.datamesh.xr.toolkit.ui.NearMenu
import com.datamesh.xr.toolkit.ui.PinGrabBarDp
import com.datamesh.xr.toolkit.ui.audio.PressSoundEffect
import com.datamesh.xr.toolkit.ui.audio.XrAudioFeedback
import com.datamesh.xr.toolkit.ui.audio.XrSound
import com.datamesh.xr.toolkit.ui.audio.XrSoundPlayer
import com.datamesh.xr.toolkit.ui.feedback.XrAnnouncerHost
import com.datamesh.xr.toolkit.ui.feedback.rememberXrAnnouncer
import com.datamesh.xr.toolkit.ui.xrGlass
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/*
 * Device mode: the far-pinch, hand-menu and placement pages on real hands, head pose, planes and anchors (DeviceXr).
 * The toolkit's logic is the same as in the simulated pages; only the input and the drawing differ: content is drawn in
 * SceneCore panels at the toolkit's ActivitySpace poses (WorldPanel), and every page shows its key values on the main
 * panel and on a readout beside it, and logs them once a second under XrToolkitHands. Secondary panels start beside the
 * main panel (SidePanels), never in front of it, and go when their page goes.
 */

/** The hand menu's real scale, as in the simulated hand-menu demo. */
private const val MenuMetresPerDp = ArPlacement.MmPerDpAt1m / 1000f * HandMenuEngine.HandMenuScale

/** The near menu at arm's reach, drawn at a card's angular size for its rest distance. */
private val NearMetresPerDp = ArPlacement.mmPerDp(FollowConfig().distanceM) / 1000f

/** The near menu in its slot beside the main panel, at the readout's scale (about the main panel's distance). */
private val NearSlotMetresPerDp = ArPlacement.mmPerDp(1.1f) / 1000f

/** Room round the near menu inside its panel, dp. */
private const val NearMarginDp = 16f

/** The placed card: small, at a card's scale for 1 m. */
private const val CardWidthDp = 220f
private const val CardHeightDp = 110f
private const val CardMetresPerDp = ArPlacement.MmPerDpAt1m / 1000f

/** The readout beside the main panel, at a card's scale for about the main panel's distance. */
internal const val HudWidthDp = 560f
internal const val HudHeightDp = 340f
private val HudMetresPerDp = ArPlacement.mmPerDp(1.1f) / 1000f

/** [commands] that draw the same but do nothing when the system clicks them: the toolkit runs them on its own click. */
private fun inert(commands: List<XrCommand>): List<XrCommand> = commands.map { it.copy(onClick = {}) }

/** A pose [distanceM] ahead of [head] (heading only), [rightM] to the right and [upM] up, facing the eye. */
internal fun ahead(head: Pose3, distanceM: Float, rightM: Float = 0f, upM: Float = 0f): Pose3 {
    val f = head.forward
    val heading = atan2(-f.x, -f.z)
    val fwd = Vec3(-sin(heading), 0f, -cos(heading))
    val right = Vec3(cos(heading), 0f, -sin(heading))
    val at = head.position + fwd * distanceM + right * rightM + Vec3(0f, upM, 0f)
    return Pose3(at, Quat.lookRotation(fwd))
}

private fun v3(v: Vec3) = String.format(Locale.ROOT, "(%.2f, %.2f, %.2f)", v.x, v.y, v.z)

/**
 * Logs one line under XrToolkitHands for each pinch that starts on a manipulation page, whether or not it grabbed: the
 * phase after it, whether the hand's ray was on the object on that frame and how long before it the ray was last on it,
 * and the thumb-to-index gap. The once-a-second readout misses these frames; this shows why a far pinch did or did not
 * grab. Feed it each frame after [ObjectManipulator.update], with the frame, its state and the manipulator.
 */
internal class PinchStartLog(private val page: String, config: PinchConfig = PinchConfig()) {
    private val pinches = arrayOf(PinchRecognizer(config), PinchRecognizer(config))
    private val lastOnMs = longArrayOf(Long.MIN_VALUE, Long.MIN_VALUE)

    fun update(frame: HandsFrame, state: ManipulationState, manipulator: ObjectManipulator) {
        for (side in HandSide.entries) {
            val i = side.ordinal
            val pinch = pinches[i]
            val was = pinch.pinching
            val hand = frame.hand(side)
            val now = pinch.update(hand)
            val on = side in state.rayHits && side !in state.grabbing
            if (now && !was) {
                val rayOn = state.rays[side]?.let { manipulator.rayHit(it) } != null
                val since = if (lastOnMs[i] == Long.MIN_VALUE) "never" else "${frame.timeMs - lastOnMs[i]} ms ago"
                val gap = PinchRecognizer.distance(hand)?.let { String.format(Locale.ROOT, "%.3f m", it) } ?: "none"
                Log.i(ArCoreHandSource.TAG, "pinch start $page ${side.name.lowercase(Locale.ROOT)}: phase ${state.phase.name.lowercase(Locale.ROOT)}, " +
                    "grabbing ${side in state.grabbing}, ray on it $rayOn, last on $since, gap $gap")
            }
            if (on) lastOnMs[i] = frame.timeMs
        }
    }
}

/** Logs a page's readout under XrToolkitHands at most once a second. */
internal class ReadoutLog(private val page: String) {
    private var lastMs = 0L
    fun maybeLog(nowMs: Long, lines: List<String>) {
        if (nowMs - lastMs < 1_000) return
        lastMs = nowMs
        Log.i(ArCoreHandSource.TAG, "readout $page: ${lines.joinToString(" | ")}")
    }
}

/** The lines every page starts with: which hands are tracked, and whether there is a head pose. */
internal fun handLines(res: Resources, f: HandsFrame): List<String> {
    fun t(h: HandFrame?) = res.getString(if (h?.tracked == true) R.string.ro_tracked else R.string.ro_untracked)
    return listOf(res.getString(R.string.ro_hands, t(f.left), t(f.right),
        res.getString(if (f.head != null) R.string.ro_yes else R.string.ro_no)))
}

private fun pinchLine(res: Resources, side: HandSide, hand: HandFrame?, pinching: Boolean, config: PinchConfig = PinchConfig()): String {
    val d = PinchRecognizer.distance(hand)?.let { String.format(Locale.ROOT, "%.3f m", it) } ?: res.getString(R.string.ro_none)
    return res.getString(R.string.ro_pinch, sideName(res, side), d, config.pinchM, config.releaseM,
        if (pinching) res.getString(R.string.ro_pinching) else "")
}

internal fun sideName(res: Resources, side: HandSide) = res.getString(if (side == HandSide.LEFT) R.string.ro_left else R.string.ro_right)

/**
 * A page's frame: [intro], the [buttons], the readout [lines] on the main panel (side by side on a wide panel), and the
 * same lines on a readout panel at [hudPose] beside the main panel (so they can be read while looking at the content).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DevicePage(
    device: DeviceXr,
    modifier: Modifier,
    intro: String,
    lines: List<String>,
    hudPose: Pose3?,
    buttons: @Composable () -> Unit,
) {
    val colors = XrThemes.Additive.colors
    val controls = @Composable {
        Text(intro, style = XrType.Body, color = colors.text)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { buttons() }
    }
    val readout = @Composable {
        Text(stringResource(R.string.device_readout), style = XrType.Meta, color = colors.meta)
        lines.forEach { Text(it, style = XrType.Body, color = colors.textHi) }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        if (maxWidth >= WidePageDp) {
            Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) { controls() }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { readout() }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                controls(); readout()
            }
        }
    }
    val status = stringResource(device.status(SystemClock.uptimeMillis()))
    WorldPanel(device, hudPose, HudWidthDp, HudHeightDp, HudMetresPerDp, "readout", toolkitInput = true) { HudContent(status, lines) }
}

/** The readout panel's content: the hand status and the page's live values on glass. */
@Composable
internal fun HudContent(status: String, lines: List<String>) {
    XrThemeProvider(XrThemes.Mrtk3Style) {
        val theme = LocalXrTheme.current
        Column(Modifier.fillMaxSize().xrGlass(theme.colors.panel, theme.shapes.panel, theme.colors).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(status, style = XrType.Body, color = theme.colors.textHi)
            lines.forEach { Text(it, style = XrType.Body, color = theme.colors.text) }
        }
    }
}

/** From this width a device page puts its controls and its readout side by side. */
private val WidePageDp = 720.dp

/** The readout panel's pose: on [side] of the main panel, its top [belowTopM] under the main panel's top. */
internal fun hudPose(main: RenderedPanel?, side: Side = Side.RIGHT, belowTopM: Float = 0f): Pose3? =
    main?.let { SidePanels.pose(it, side, HudWidthDp * HudMetresPerDp, HudHeightDp * HudMetresPerDp, belowTopM) }

/** The near menu's size in its slot beside the main panel with [count] buttons, metres. */
internal fun nearSlotSize(count: Int): Pair<Float, Float> =
    (HandMenuLayout.width(count) + 2 * NearMarginDp) * NearSlotMetresPerDp to
        (HandMenuLayout.height(count) + PinGrabBarDp + 2 * NearMarginDp) * NearSlotMetresPerDp

/** The readout panel's size, metres. */
internal val HudSize: Pair<Float, Float> get() = HudWidthDp * HudMetresPerDp to HudHeightDp * HudMetresPerDp

/** Where a panel stacked under one [heightM] tall at the top of a slot starts, under the main panel's top. */
private fun under(heightM: Float): Float = heightM + SidePanels.StackGapM

/**
 * Far pinch on real hands: the buttons of [FarPanel]. By default the system's own pointer clicks them (the panel takes
 * system input), so the wearer sees one cursor, the system's. A button on the page switches to the toolkit's ray:
 * either hand's [HandRay] and pinch select them through [FarPointer], the system's input on the panel is swallowed,
 * and the page draws the toolkit's cursor.
 */
@Composable
internal fun DeviceFarPinch(device: DeviceXr, modifier: Modifier = Modifier) {
    val res = LocalContext.current.resources
    var selected by remember { mutableStateOf<String?>(null) }
    val commands = sampleCommands(onRun = { selected = it }).take(FarPanel.Count)
    val latest by rememberUpdatedState(commands)
    var panelPose by remember { mutableStateOf<Pose3?>(null) }
    var fromHead by remember { mutableStateOf(false) }
    var placedBeside by remember { mutableStateOf<RenderedPanel?>(null) }
    var result by remember { mutableStateOf(FarPointerResult(emptyList())) }
    var lines by remember { mutableStateOf(emptyList<String>()) }
    var hudPose by remember { mutableStateOf<Pose3?>(null) }
    val pointers = remember { HandSide.entries.associateWith { FarPointer(FarPointerConfig()) } }
    var toolkitRay by rememberSaveable { mutableStateOf(false) }
    val latestToolkitRay by rememberUpdatedState(toolkitRay)
    val log = remember { ReadoutLog("far") }
    val farW = FarPanel.WidthDp * FarPanel.MetresPerDp; val farH = FarPanel.HeightDp * FarPanel.MetresPerDp

    LaunchedEffect(device) {
        snapshotFlow { device.frame }.collect { f ->
            // Beside the main panel, at the target's distance from the wearer once the head pose is known.
            val main = device.mainPanel()
            if (panelPose == null || (main == null && !fromHead && f.head != null) || (main != null && main.movedFrom(placedBeside))) {
                fromHead = f.head != null
                placedBeside = main
                panelPose = main?.let { SidePanels.pose(it, Side.RIGHT, farW, farH) }
                    ?: ahead(f.head ?: HeadPose.DEFAULT, FarPanel.DistanceM, 0.25f, -0.1f)
                Log.i(ArCoreHandSource.TAG, "far target at ${panelPose?.position?.let(::v3)}, head ${f.head?.position?.let(::v3)}")
            }
            val pose = panelPose ?: return@collect
            val cmds = latest
            val target = listOf(FarPanel.target(pose) { cmds[it].enabled })
            // With the system's pointer the toolkit's pointers see no target: no hit, no click, no cursor of their own.
            val targets = if (latestToolkitRay) target else emptyList()
            val byHand = HandSide.entries.associateWith { pointers.getValue(it).update(f.hand(it), f.head, targets, f.timeMs) }
            byHand.values.firstNotNullOfOrNull { it.clicked }?.let { (_, b) -> cmds.getOrNull(b)?.onClick?.invoke() }
            // Draw the hand that hits the panel, else the one with a ray (right first).
            val r = byHand.getValue(HandSide.RIGHT); val l = byHand.getValue(HandSide.LEFT)
            result = when { r.hit != null -> r; l.hit != null -> l; r.ray != null -> r; else -> l }
            hudPose = main?.let { hudPose(it, Side.RIGHT, under(farH)) }
            lines = handLines(res, f) + HandSide.entries.flatMap { side ->
                val p = byHand.getValue(side)
                val ray = p.ray?.let { "${v3(it.origin)} → ${v3(it.direction)}" } ?: res.getString(R.string.ro_ray_none)
                listOf(res.getString(R.string.ro_ray, sideName(res, side), ray), pinchLine(res, side, f.hand(side), p.pinching))
            } + res.getString(R.string.ro_hit, result.hit?.let { h ->
                h.button?.let { res.getString(R.string.ro_hit_button, it + 1, h.distanceM) } ?: res.getString(R.string.ro_hit_panel, h.distanceM)
            } ?: res.getString(R.string.ro_hit_none)) + res.getString(R.string.ro_clicked, selected ?: res.getString(R.string.ro_none))
            log.maybeLog(f.timeMs, lines)
        }
    }

    SideColumn(device, listOf(farW to farH, HudSize))
    DevicePage(device, modifier, stringResource(R.string.device_far_intro), lines, hudPose) {
        OutlinedButton(onClick = { panelPose = null; fromHead = false }) { Text(stringResource(R.string.device_recentre)) }
        OutlinedButton(onClick = { toolkitRay = !toolkitRay }) {
            Text(stringResource(if (toolkitRay) R.string.device_far_input_toolkit else R.string.device_far_input_system))
        }
    }
    val hit = result.hit?.point
    val visuals = result.targets.firstOrNull()?.visuals.orEmpty()
    // The panel is made again when the input changes: whether it takes system input is set when it is made.
    val farEntity = key(toolkitRay) { WorldPanel(device, panelPose, FarPanel.WidthDp, FarPanel.HeightDp, FarPanel.MetresPerDp, "far-target", toolkitInput = toolkitRay) {
        XrThemeProvider(XrThemes.Mrtk3Style) {
            Box(Modifier.size(FarPanel.WidthDp.dp, FarPanel.HeightDp.dp)) {
                // The system's pointer clicks the buttons themselves; with the toolkit's ray they are drawn only.
                FarPanelContent(if (toolkitRay) inert(commands) else commands, visuals)
                // The system draws no ray for toolkit targets, so the cursor is drawn here, at the toolkit's hit point.
                val pose = panelPose
                if (hit != null && pose != null) {
                    val local = pose.inverseTransformPoint(hit)
                    val x = FarPanel.WidthDp / 2 + local.x / FarPanel.MetresPerDp
                    val y = FarPanel.HeightDp / 2 - local.y / FarPanel.MetresPerDp
                    val r = if (result.pinching) 6f else 9f
                    Box(Modifier.offset((x - r).dp, (y - r).dp).size((2 * r).dp)
                        .background(Color.White.copy(alpha = if (result.pinching) 1f else 0.6f), CircleShape))
                }
            }
        }
    } }
    // The buttons' press and release sounds come from the target panel (a SceneCore point source).
    val sound = rememberPanelSoundPlayer(device.session, farEntity, "far-target")
    visuals.forEachIndexed { i, v -> key(i) { PressSoundEffect(v, sound, XrAudioFeedback(hover = false)) } }
}

/** The hand menu on real hands: [HandMenuEngine] (palm up, hand constraint, poke) drawn in a panel at its pose. */
@Composable
internal fun DeviceHandMenu(device: DeviceXr, modifier: Modifier = Modifier) {
    val res = LocalContext.current.resources
    var clicked by remember { mutableStateOf<String?>(null) }
    val commands = sampleCommands(onRun = { clicked = it })
    val latest by rememberUpdatedState(commands)
    val n = commands.size.coerceAtMost(HandMenuLayout.MaxButtons)
    val engine = remember { HandMenuEngine() }
    var menu by remember { mutableStateOf(HandMenuEngine.HandMenuState()) }
    var lines by remember { mutableStateOf(emptyList<String>()) }
    var hudPose by remember { mutableStateOf<Pose3?>(null) }
    val log = remember { ReadoutLog("hand-menu") }
    val palmConfig = PalmUpConfig()
    val pokeConfig = PokeConfig()

    LaunchedEffect(device) {
        snapshotFlow { device.frame }.collect { f ->
            val cmds = latest
            val state = engine.update(f, cmds.size, { cmds[it].enabled }, MenuMetresPerDp)
            menu = state
            state.clicked?.let { cmds.getOrNull(it)?.onClick?.invoke() }
            hudPose = hudPose(device.mainPanel())
            val eye = f.head?.position
            val palms = HandSide.entries.map { side ->
                val hand = f.hand(side)?.takeIf { it.tracked }
                val palm = hand?.get(HandJoint.PALM)
                val angle = if (palm != null && eye != null) String.format(Locale.ROOT, "%.0f°", PalmUpRecognizer.palmFacingAngleDeg(palm, eye)) else res.getString(R.string.ro_none)
                val open = palm?.let { p ->
                    val tips = listOf(HandJoint.INDEX_TIP, HandJoint.MIDDLE_TIP, HandJoint.RING_TIP).mapNotNull { hand[it]?.position }
                    if (tips.isEmpty()) null else String.format(Locale.ROOT, "%.3f m", tips.map { it.distanceTo(p.position) }.average())
                } ?: res.getString(R.string.ro_none)
                res.getString(R.string.ro_palm, sideName(res, side), angle, palmConfig.facingAngleDeg, palmConfig.hideAngleDeg, open, palmConfig.openDistanceM)
            }
            val menuSide = state.side
            val menuLine = res.getString(R.string.ro_menu, if (state.shown && menuSide != null)
                res.getString(R.string.ro_menu_up, sideName(res, menuSide)) else res.getString(R.string.ro_menu_hidden))
            val poker = when (menuSide) { HandSide.LEFT -> f.right; HandSide.RIGHT -> f.left; null -> null }?.takeIf { it.tracked }
            val tip = poker?.get(HandJoint.INDEX_TIP)?.position
            val pose = state.pose
            val pokeLine = if (state.shown && pose != null && tip != null) {
                val local = pose.inverseTransformPoint(tip)
                val active = state.visuals.withIndex().maxByOrNull { (_, v) -> v.phase.ordinal * 2 + v.proximity }
                val what = active?.takeIf { it.value.phase != PressPhase.IDLE }?.let { (i, v) ->
                    String.format(Locale.ROOT, "%s %s %.2f", cmds.getOrNull(i)?.label ?: "#${i + 1}", v.phase.name.lowercase(), if (v.phase == PressPhase.PRESSED) v.depth else v.proximity)
                } ?: res.getString(R.string.ro_none)
                res.getString(R.string.ro_poke, String.format(Locale.ROOT, "%.0f mm", local.z * 1000f), pokeConfig.nearDistanceM * 1000f, pokeConfig.pressTravelM * 1000f, what)
            } else null
            lines = handLines(res, f) + palms + menuLine + listOfNotNull(pokeLine) +
                res.getString(R.string.ro_clicked, clicked ?: res.getString(R.string.ro_none))
            log.maybeLog(f.timeMs, lines)
        }
    }

    SideColumn(device, listOf(HudSize))
    DevicePage(device, modifier, stringResource(R.string.device_hand_intro), lines, hudPose) {}
    WorldPanel(device, menu.pose?.takeIf { menu.shown }, HandMenuLayout.width(n), HandMenuLayout.height(n), MenuMetresPerDp,
        "hand-menu", toolkitInput = true) {
        XrThemeProvider(XrThemes.Mrtk3Style) { HandMenu(inert(commands), menu.visuals) }
    }
}

/** What the placement page draws, refreshed every frame. */
private data class PlacementView(
    val menuPose: Pose3? = null,
    val cardPose: Pose3? = null,
    val phase: TapToPlace.Phase = TapToPlace.Phase.IDLE,
    val tracking: AnchorTracking? = null,
)

/**
 * The near menu ([NearMenuPlacement]) on the real head pose, and tap to place ([TapToPlace]) on [DeviceXr.anchors]:
 * ARCore hit tests against real planes and a real anchor, held by its world lock.
 */
@Composable
internal fun DevicePlacement(device: DeviceXr, modifier: Modifier = Modifier) {
    val anchors = device.anchors ?: return
    val res = LocalContext.current.resources
    var selected by remember { mutableStateOf<String?>(null) }
    val commands = sampleCommands(onRun = { selected = it }).take(6)
    val near = remember { NearMenuPlacement() }
    // The near menu starts pinned beside the main panel; Recentre puts it back there.
    var pinned by remember { mutableStateOf(true) }
    var nearPlaced by remember { mutableStateOf(false) }
    // Drawn at the slot's scale while it is in the slot; once unpinned it follows at arm's reach, at a near scale.
    var inSlot by remember { mutableStateOf(true) }
    var placedBeside by remember { mutableStateOf<RenderedPanel?>(null) }
    val nearMpd = if (inSlot) NearSlotMetresPerDp else NearMetresPerDp
    val tap = remember(anchors) { TapToPlace(anchors) }
    val ray = remember { HandRay() }
    val pinch = remember { PinchRecognizer() }
    var view by remember { mutableStateOf(PlacementView()) }
    var anchorFailed by remember { mutableStateOf(false) }
    var surfacePanel by remember { mutableStateOf(false) }
    // What tap to place places: the 3D model (the default) or a flat card.
    var placeModel by rememberSaveable { mutableStateOf(true) }
    // Whether the content was placed on a wall (else a floor or table top, or in the air).
    var onWall by remember { mutableStateOf(false) }
    // Once placed, the card is a child of the anchor's SceneCore AnchorSpace: Jetpack XR keeps it on the anchor.
    var space by remember { mutableStateOf<AnchorSpace?>(null) }
    var lines by remember { mutableStateOf(emptyList<String>()) }
    var hudPose by remember { mutableStateOf<Pose3?>(null) }
    val log = remember { ReadoutLog("placement") }
    val tapConfig = TapToPlaceConfig()
    // The latest frame time, for the buttons' confirm.
    var nowMs by remember { mutableStateOf(0L) }
    // The confirm sound's player (set below, once the card panel exists): it plays from the card, where the content lands.
    val sound = remember { arrayOfNulls<XrSoundPlayer>(1) }

    // TalkBack: placing is announced; the card entity has a description (docs/accessibility.md).
    val announcer = rememberXrAnnouncer()
    val placedText = stringResource(R.string.a11y_placed)

    fun confirm(t: Long) {
        onWall = tap.surface?.let { (it.normal dot Vec3.UP) < cos(CardPlacement.rad(TapToPlaceConfig().floorMaxTiltDeg)) } ?: false
        anchorFailed = !tap.confirm(t)
        if (!anchorFailed) sound[0]?.let { XrAudioFeedback().play(it, XrSound.PRESS) }
        if (!anchorFailed) announcer.announce(placedText)
    }

    // A margin round the menu keeps the pin switch's whole touch target inside the panel (docs/placement.md).
    val nearW = HandMenuLayout.width(commands.size) + 2 * NearMarginDp
    val nearH = HandMenuLayout.height(commands.size) + PinGrabBarDp + 2 * NearMarginDp

    LaunchedEffect(device, tap) {
        snapshotFlow { device.frame }.collect { f ->
            nowMs = f.timeMs
            val head = f.head
            val main = device.mainPanel()
            val slotW = nearW * NearSlotMetresPerDp; val slotH = nearH * NearSlotMetresPerDp
            if (main != null && (!nearPlaced || (inSlot && pinned && main.movedFrom(placedBeside)))) {
                placedBeside = main
                near.moveTo(SidePanels.pose(main, Side.RIGHT, slotW, slotH), f.timeMs)
                near.setPinned(pinned)
                nearPlaced = true
            }
            val menuPose = head?.let { near.update(it, f.timeMs) } ?: near.pose
            val handRay = ray.update(f.right, head, f.timeMs)
            val aim = handRay ?: head?.let { Ray3.of(it.position, it.forward) }
            val wasPinching = pinch.pinching
            val pinching = pinch.update(f.right)
            if (tap.phase == TapToPlace.Phase.PLACING) {
                aim?.let { tap.aim(it) }
                // A pinch aimed at the main panel or the near menu is the system's click (Cancel, Confirm, Pin), not a confirm.
                val nearTarget = menuPose?.let { p ->
                    val mpd = if (inSlot) NearSlotMetresPerDp else NearMetresPerDp
                    val hw = nearW * mpd / 2; val hh = nearH * mpd / 2
                    FarTarget(p, emptyList(), RectM(-hw, -hh, hw, hh))
                }
                if (pinching && !wasPinching && handRay != null && !device.rayOnSystemPanel(handRay, listOfNotNull(nearTarget))) confirm(f.timeMs)
            }
            tap.update(f.timeMs)
            // tutorial:k3-anchor-space begin
            space = if (tap.phase == TapToPlace.Phase.PLACED) tap.anchor?.let(anchors::anchorSpace) else null
            // tutorial:k3-anchor-space end
            view = PlacementView(menuPose, tap.pose, tap.phase, tap.tracking)
            hudPose = main?.let { hudPose(it, Side.RIGHT, under(slotH)) }

            val nearLine = menuPose?.let { p ->
                val d = head?.position?.distanceTo(p.position) ?: 0f
                res.getString(R.string.ro_near, res.getString(if (near.pinned) R.string.placement_pinned else R.string.placement_following), d,
                    if (near.follow.catchingUp) res.getString(R.string.ro_catching_up) else "")
            }
            val phase = res.getString(when (tap.phase) {
                TapToPlace.Phase.IDLE -> R.string.placement_idle
                TapToPlace.Phase.PLACING -> R.string.placement_placing
                TapToPlace.Phase.PLACED -> R.string.placement_anchored
            })
            val surface = tap.surface?.let { s ->
                val floor = (s.normal dot Vec3.UP) >= cos(CardPlacement.rad(tapConfig.floorMaxTiltDeg))
                res.getString(R.string.ro_surface_hit, res.getString(if (floor) R.string.ro_floor else R.string.ro_wall), s.distance, v3(s.normal))
            } ?: res.getString(R.string.ro_surface_none, tapConfig.defaultDistanceM)
            val anchor = when (val t = tap.tracking) {
                null -> phase
                AnchorTracking.TRACKING -> res.getString(R.string.ro_anchor_tracking, t.name.lowercase(), tap.pose?.position?.let(::v3) ?: "")
                else -> res.getString(R.string.ro_anchor_lost, t.name.lowercase(), ((f.timeMs - (tap.lock.lostSinceMs ?: f.timeMs)) / 1000f))
            }
            lines = handLines(res, f) + listOfNotNull(nearLine) +
                res.getString(R.string.ro_aim, res.getString(if (handRay != null) R.string.ro_aim_hand else R.string.ro_aim_gaze)) +
                pinchLine(res, HandSide.RIGHT, f.right, pinching) +
                res.getString(R.string.ro_planes, device.planes.name.lowercase()) +
                listOfNotNull(if (tap.phase == TapToPlace.Phase.PLACING) res.getString(R.string.ro_surface, surface) else null) +
                res.getString(R.string.ro_anchor, anchor) +
                listOfNotNull(space?.let { sp ->
                    val at = runCatching { sp.getPose(Space.ACTIVITY).translation.let { Vec3(it.x, it.y, it.z) } }.getOrNull()
                    res.getString(R.string.ro_anchor_space, sp.state.toString().lowercase(), at?.let(::v3) ?: "?")
                }) +
                listOfNotNull(if (anchorFailed) res.getString(R.string.device_anchor_failed) else null) +
                res.getString(R.string.ro_clicked, selected ?: res.getString(R.string.ro_none))
            log.maybeLog(f.timeMs, lines)
        }
    }

    val slot = nearSlotSize(commands.size)
    SideColumn(device, listOfNotNull(slot, HudSize, if (surfacePanel) SurfacePanelSize else null))
    DevicePage(device, modifier, stringResource(R.string.device_placement_intro), lines, hudPose) {
        OutlinedButton(onClick = { pinned = !pinned; near.setPinned(pinned); if (!pinned) inSlot = false }) {
            Text(stringResource(if (pinned) R.string.device_unpin else R.string.device_pin))
        }
        OutlinedButton(onClick = { pinned = true; inSlot = true; nearPlaced = false }) { Text(stringResource(R.string.device_recentre)) }
        OutlinedButton(onClick = { anchorFailed = false; tap.start() }) { Text(stringResource(R.string.device_place)) }
        XrAnnouncerHost(announcer)
        OutlinedButton(enabled = view.phase == TapToPlace.Phase.PLACING, onClick = { confirm(nowMs) }) { Text(stringResource(R.string.device_confirm)) }
        OutlinedButton(enabled = view.phase == TapToPlace.Phase.PLACING, onClick = { tap.cancel() }) { Text(stringResource(R.string.device_cancel)) }
        OutlinedButton(enabled = view.phase == TapToPlace.Phase.PLACED, onClick = { tap.clear() }) { Text(stringResource(R.string.device_clear)) }
        OutlinedButton(onClick = { placeModel = !placeModel }) {
            Text(stringResource(if (placeModel) R.string.device_place_model else R.string.device_place_card))
        }
        OutlinedButton(onClick = { surfacePanel = !surfacePanel }) {
            Text(stringResource(if (surfacePanel) R.string.device_surface_panel_hide else R.string.device_surface_panel))
        }
    }
    if (surfacePanel) SurfacePanel(device, device.frame.head, belowTopM = under(nearH * NearSlotMetresPerDp) + under(HudSize.second))

    // The near menu uses the system's input (its buttons and pin switch are clicked by the system's pinch).
    WorldPanel(device, view.menuPose, nearW, nearH, nearMpd, "near-menu", toolkitInput = false) {
        XrThemeProvider(XrThemes.Mrtk3Style) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            NearMenu(commands, emptyList(), pinned = pinned, onPinnedChange = { pinned = it; near.setPinned(it); if (!it) inSlot = false },
                pinLabel = stringResource(R.string.placement_pin_label), pinnedState = stringResource(R.string.placement_pinned),
                followingState = stringResource(R.string.placement_following))
        } }
    }
    // The card's anchor point is its bottom centre, so on a floor or a table it stands on the surface.
    // Placed: relative to the AnchorSpace (which sits at the anchor). Placing: an ActivitySpace pose, set every frame.
    val lift = Pose3(Vec3(0f, CardHeightDp * CardMetresPerDp / 2, 0f))
    val onAnchor = space
    val card = if (onAnchor != null) lift else view.cardPose?.compose(lift)
    // The model's origin is the middle of its base: on a floor or a table it stands there as it is; on a wall it is
    // pushed out by half its depth so it does not sink into the wall.
    val wall = if (view.phase == TapToPlace.Phase.PLACING) tap.surface?.let { (it.normal dot Vec3.UP) < cos(CardPlacement.rad(tapConfig.floorMaxTiltDeg)) } ?: false else onWall
    // On a floor or a table, turned a little from facing the wearer for a three-quarter view (as on the manipulation
    // page); on a wall, square to it.
    val out = if (wall) Pose3(Vec3(0f, 0f, SampleModel.Bounds.halfExtents.z)) else Pose3(Vec3.ZERO, ModelTurn)
    val modelPose = if (onAnchor != null) out else view.cardPose?.compose(out)
    val model = WorldModel(device, device.model, "placed-model", visible = placeModel && modelPose != null, parent = onAnchor) { e, _ ->
        modelPose?.let { e.setPose(it.toRuntime()) }
    }
    val modelDescription = stringResource(if (view.phase == TapToPlace.Phase.PLACED) R.string.a11y_place_model else R.string.a11y_place_preview)
    LaunchedEffect(model, modelDescription) { model?.let { runCatching { it.first.contentDescription = modelDescription } } }
    val cardEntity = WorldPanel(device, card?.takeIf { !placeModel }, CardWidthDp, CardHeightDp, CardMetresPerDp, "placed-card", toolkitInput = true, parent = onAnchor) {
        XrThemeProvider(XrThemes.Mrtk3Style) {
            val theme = LocalXrTheme.current
            val placed = view.phase == TapToPlace.Phase.PLACED
            Box(Modifier.fillMaxSize().xrGlass(theme.colors.panel, RoundedCornerShape(16.dp), theme.colors), contentAlignment = Alignment.Center) {
                val text = when {
                    !placed -> stringResource(R.string.device_preview)
                    view.tracking == AnchorTracking.TRACKING -> stringResource(R.string.device_anchored)
                    else -> stringResource(R.string.placement_lost)
                }
                Text(text, style = XrType.Body, color = theme.colors.textHi, modifier = Modifier.padding(12.dp))
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).size(10.dp)
                    .background(if (placed) theme.colors.accent else theme.colors.meta, CircleShape))
            }
        }
    }
    val cardDescription = stringResource(if (view.phase == TapToPlace.Phase.PLACED) R.string.a11y_place_card else R.string.a11y_place_preview)
    LaunchedEffect(cardEntity, cardDescription) { cardEntity?.let { runCatching { it.contentDescription = cardDescription } } }
    val cardSound = rememberPanelSoundPlayer(device.session, cardEntity, "placed-card")
    SideEffect { sound[0] = cardSound }
}
