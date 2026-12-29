// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.solvers.RenderedPanel
import com.datamesh.xr.toolkit.solvers.manipulation.AppBarPlacement
import com.datamesh.xr.toolkit.solvers.manipulation.BoundsControl
import com.datamesh.xr.toolkit.solvers.manipulation.BoundsHandle
import com.datamesh.xr.toolkit.solvers.manipulation.BoundsHandleKind
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationConstraints
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationPhase
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationSmoothing
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationState
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationTransform
import com.datamesh.xr.toolkit.solvers.manipulation.OrientedBox
import com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulator
import com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulatorConfig
import com.datamesh.xr.toolkit.solvers.manipulation.SystemRayInput
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.XrAppBar
import com.datamesh.xr.toolkit.ui.XrAppBarLayout
import com.datamesh.xr.toolkit.ui.feedback.XrAnnouncerHost
import com.datamesh.xr.toolkit.ui.feedback.rememberXrAnnouncer
import com.datamesh.xr.toolkit.ui.xrGlass
import java.util.Locale

/**
 * The manipulated card, in dp. It starts at arm's reach beside the main panel, about 17 cm wide (some 16 degrees), big
 * enough to pinch directly or to hit with the hand ray.
 */
internal const val ObjWidthDp = 320f
internal const val ObjHeightDp = 200f
internal val ObjMetresPerDp = ArPlacement.mmPerDp(0.6f) / 1000f

/** The card's half size for the toolkit, metres: its face, and a thin depth so the handles sit on the face. */
internal val ObjHalfExtents = Vec3(ObjWidthDp / 2 * ObjMetresPerDp, ObjHeightDp / 2 * ObjMetresPerDp, 0.002f)

/**
 * How far the card scales: half to twice its size (8 to 33 cm wide at arm's reach), so it stays well inside the
 * glasses' view and its handles stay big enough to aim at.
 */
internal val ObjConstraints = ManipulationConstraints(keepUpright = true, minScale = 0.5f, maxScale = 2f)

/** A bounds handle's panel, dp at the card's scale: about 1.2 cm, the same at any card scale. */
internal const val HandleDp = 24f

/** How far the card starts from the eye: arm's reach, for a direct pinch. */
internal const val ObjDistanceM = 0.6f
internal val AppBarMpd = ArPlacement.mmPerDp(0.6f) / 1000f

/** Room under the card for the app bar when the card is placed, metres. */
internal val ObjBarRoomM = (XrAppBarLayout.heightDp + 16f) * AppBarMpd

/**
 * Object manipulation on real hands. By default a 3D model ([ModelManipulation]); a switch on the page shows a flat
 * card instead ([CardManipulation]), for content that is a panel.
 */
@Composable
internal fun DeviceManipulation(device: DeviceXr, modifier: Modifier = Modifier) {
    var model by rememberSaveable { mutableStateOf(true) }
    val switch = @Composable {
        OutlinedButton(onClick = { model = !model }) {
            Text(stringResource(if (model) R.string.device_manip_show_card else R.string.device_manip_show_model))
        }
    }
    if (model) ModelManipulation(device, modifier, switch) else CardManipulation(device, modifier, switch)
}

/**
 * Object manipulation of a panel: a card beside the main panel, grabbed with the system's pointer and a pinch (or a
 * pinch at it), moved and turned with one hand and scaled with two ([ObjectManipulator], kept upright). The card and
 * its handles feed a [SystemRayInput] (an `InteractableComponent` on each panel), so on a device the system's cursor,
 * the one the wearer sees, grabs them and the page draws no cursor of its own. The app bar under it (a panel that takes
 * the system's pointer) shows the corner and side handles of a [BoundsControl], each in its own small panel. [extra]
 * adds buttons to the page.
 */
@Composable
private fun CardManipulation(device: DeviceXr, modifier: Modifier, extra: @Composable () -> Unit) {
    val res = LocalContext.current.resources
    val systemRay = remember { SystemRayInput() }
    val manipulator = remember {
        ObjectManipulator(ManipulationTransform(), ObjHalfExtents, ObjectManipulatorConfig(constraints = ObjConstraints))
            .also {
                it.bounds = BoundsControl().also { b -> b.farRadiusDeg = HandleReachDeg }
                it.smoothing = ManipulationSmoothing(); it.rayPaddingDeg = DeviceRayPaddingDeg
                it.systemRay = systemRay
            }
    }
    var placed by remember { mutableStateOf(false) }
    // Where the card was placed from; until it is first grabbed it goes back beside the main panel when that moves.
    var placedBeside by remember { mutableStateOf<RenderedPanel?>(null) }
    var grabbed by remember { mutableStateOf(false) }
    var adjusting by remember { mutableStateOf(false) }
    var state by remember { mutableStateOf<ManipulationState?>(null) }
    var lines by remember { mutableStateOf(emptyList<String>()) }
    var hudPose by remember { mutableStateOf<Pose3?>(null) }
    val log = remember { ReadoutLog("manipulation") }
    val pinchLog = remember { PinchStartLog("manipulation") }
    // TalkBack: grab and release are announced; the card entity has a description (docs/accessibility.md).
    val announcer = rememberXrAnnouncer()

    LaunchedEffect(device) {
        snapshotFlow { device.frame }.collect { f ->
            val head = f.head
            val main = device.mainPanel()
            if (head != null && (!placed || (!grabbed && main != null && main.movedFrom(placedBeside)))) {
                placedBeside = main
                // At arm's reach beside the main panel as the wearer sees it (with room under it for the app bar); in the
                // slot when the head pose is not in front of the main panel; ahead of the eye only without a main panel.
                val w = ObjWidthDp * ObjMetresPerDp; val h = ObjHeightDp * ObjMetresPerDp
                val room = h + ObjBarRoomM
                val at = main?.let { m ->
                    SidePanels.near(m, head.position, Side.RIGHT, w, room, ObjDistanceM)?.let { p -> Pose3(p.position + Vec3(0f, (room - h) / 2, 0f), p.rotation) }
                        ?: SidePanels.pose(m, Side.RIGHT, w, h)
                } ?: ahead(head, ObjDistanceM, upM = -0.25f)
                manipulator.transform = ManipulationTransform(at)
                placed = true
            }
            manipulator.bounds?.visible = adjusting
            val s = manipulator.update(f)
            pinchLog.update(f, s, manipulator)
            state = s
            if (s.started) grabbed = true
            if (s.started) announcer.announce(res.getString(R.string.a11y_manip_grabbed))
            if (s.ended) announcer.announce(res.getString(R.string.a11y_manip_released))
            // The readout goes under the card's place in the column right of the main panel.
            hudPose = main?.let { hudPose(it, Side.RIGHT, cardSlot(it, head?.position).second + SidePanels.StackGapM) }
            val p = s.transform.pose.position
            val eye = head?.position
            lines = handLines(res, f) + res.getString(R.string.ro_manip, s.phase.name.lowercase(Locale.ROOT), s.transform.scale,
                String.format(Locale.ROOT, "(%.2f, %.2f, %.2f)", p.x, p.y, p.z)) +
                res.getString(R.string.ro_manip_aim, eye?.let { String.format(Locale.ROOT, "%.2f m", it.distanceTo(p)) } ?: "–",
                    s.hovered.joinToString { sideName(res, it) }.ifEmpty { res.getString(R.string.ro_none) },
                    s.rayHits.keys.joinToString { sideName(res, it) }.ifEmpty { res.getString(R.string.ro_none) })
            log.maybeLog(f.timeMs, lines)
        }
    }

    SideColumn(device, device.mainPanel()?.let { listOf(cardSlot(it, device.frame.head?.position), HudSize) } ?: emptyList())
    DevicePage(device, modifier, stringResource(R.string.device_manip_intro), lines, hudPose) {
        OutlinedButton(onClick = { placed = false; grabbed = false; manipulator.release() }) { Text(stringResource(R.string.device_recentre)) }
        extra()
        XrAnnouncerHost(announcer)
    }
    val s = state ?: return
    val scale = s.transform.scale
    // The card's panel keeps its size and is scaled as an entity about its centre: nothing is laid out again.
    // toolkitInput: the card's own content takes no system click; the system's pointer reaches the manipulator through
    // the card's SystemRayInput component instead.
    val card = WorldPanel(device, s.transform.pose.takeIf { placed }, ObjWidthDp, ObjHeightDp, ObjMetresPerDp, "manipulated",
        toolkitInput = true, scale = scale, components = { session -> systemRayComponents(session, systemRay, "card") }) {
        XrThemeProvider(XrThemes.Mrtk3Style) {
            val theme = LocalXrTheme.current
            val held = s.phase != ManipulationPhase.IDLE
            Box(Modifier.size(ObjWidthDp.dp, ObjHeightDp.dp)
                .xrGlass(theme.colors.panel, theme.shapes.panel, theme.colors)
                .then(if (held || s.hovered.isNotEmpty()) Modifier.border(3.dp, if (held) Color(0xFFFFC857) else theme.colors.nearGlow, theme.shapes.panel) else Modifier),
                contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.device_manip_card), style = XrType.Body, color = theme.colors.textHi)
                // A dot where the toolkit's ray meets the card. With the system's pointer attached (on a device) rayHits is
                // empty: the system draws its own cursor on the card.
                s.rayHits.values.forEach { hit ->
                    val (x, y) = cardDp(s.transform, hit)
                    val r = (if (held) 6f else 9f) / scale
                    Box(Modifier.align(Alignment.TopStart).offset((x - r).dp, (y - r).dp).size((2 * r).dp)
                        .background(Color.White.copy(alpha = if (held) 1f else 0.7f), CircleShape))
                }
            }
        }
    }
    // Adjust: each handle the wearer can grab is its own small panel at the handle's place, the same place the toolkit's
    // hit test uses, so no handle is cut off by the card's edge and each stays the same size at any card scale.
    val front = remember(s.bounds, adjusting) { if (adjusting) frontHandles(manipulator.bounds!!, s.bounds) else emptyList() }
    for (slot in 0 until FrontHandleSlots) {
        val h = front.getOrNull(slot)
        val lit = h != null && (s.handle?.index == h.index || s.hoveredHandle?.index == h.index)
        key(slot) {
            // Twice the handle's size, its margin clear: a larger target for the system's pointer, fed to the same input.
            WorldPanel(device, h?.let { handlePose(s.transform, it) }, HandleHitDp, HandleHitDp, ObjMetresPerDp, "bounds-handle-$slot", toolkitInput = true,
                components = { session -> systemRayComponents(session, systemRay, "card handle $slot") }) {
                Box(Modifier.size(HandleHitDp.dp), contentAlignment = Alignment.Center) {
                    val d = if (lit) HandleDp else HandleDp * 0.7f
                    Box(Modifier.size(d.dp).border(2.dp, Color.Black.copy(alpha = 0.6f), if (h?.kind == BoundsHandleKind.SCALE) RectangleShape else CircleShape)
                        .background(if (lit) Color(0xFFFFC857) else Color.White, if (h?.kind == BoundsHandleKind.SCALE) RectangleShape else CircleShape))
                }
            }
        }
    }
    val cardDescription = stringResource(R.string.a11y_manip_card)
    // Set once per entity and text, not every frame: SceneCore keeps an accessibility view per entity.
    LaunchedEffect(card, cardDescription) { card?.let { runCatching { it.contentDescription = cardDescription } } }
    val barPose = AppBarPlacement.pose(s.bounds, device.frame.head?.position ?: HeadPose.DEFAULT.position)
    val count = XrAppBarLayout.count(removable = false)
    WorldPanel(device, barPose.takeIf { placed }, XrAppBarLayout.widthDp(count), XrAppBarLayout.heightDp, AppBarMpd, "app-bar", toolkitInput = false) {
        XrThemeProvider(XrThemes.Mrtk3Style) {
            XrAppBar(adjusting, { adjusting = it }, stringResource(R.string.manip_adjust), stringResource(R.string.manip_done),
                adjustIcon = Icons.Filled.Edit, doneIcon = Icons.Filled.Check)
        }
    }
}

/** Front handles of a card: four corners and two sides (upright). */
private const val FrontHandleSlots = 6

/**
 * The handles of [bounds] around [box] on the card's face side (its +Z): the ones drawn. The back corners and edges of
 * the thin box sit right behind them, and a ray from the front reaches the front ones first.
 */
internal fun frontHandles(bounds: BoundsControl, box: OrientedBox): List<BoundsHandle> =
    bounds.handles(box, ObjConstraints).filter { box.pose.inverseTransformPoint(it.position).z > 0f }

/** A handle's panel: at the handle, turned like the card. */
internal fun handlePose(card: ManipulationTransform, handle: BoundsHandle): Pose3 = Pose3(handle.position, card.pose.rotation)

/** Where [point] (ActivitySpace) falls on the card at [card], in the card's dp (top-left origin, unscaled layout). */
internal fun cardDp(card: ManipulationTransform, point: Vec3): Pair<Float, Float> {
    val local = card.pose.inverseTransformPoint(point)
    val k = ObjMetresPerDp * card.scale
    return ObjWidthDp / 2 + local.x / k to ObjHeightDp / 2 - local.y / k
}

/**
 * The place the card takes at the top of the column right of [main] (width, height, metres in the slot): the card and
 * the app bar under it, at arm's reach as seen from [eye] ([SidePanels.near]), or the card itself in the slot when the
 * eye is not in front of the main panel.
 */
internal fun cardSlot(main: RenderedPanel, eye: Vec3?): Pair<Float, Float> =
    armsReachSlot(main, eye, ObjWidthDp * ObjMetresPerDp, ObjHeightDp * ObjMetresPerDp)

/**
 * The place an object [w] x [h] (metres, as seen from the front at arm's reach) and the app bar under it take at the
 * top of the column right of [main], as [cardSlot] does for the card.
 */
internal fun armsReachSlot(main: RenderedPanel, eye: Vec3?, w: Float, h: Float): Pair<Float, Float> {
    val room = h + ObjBarRoomM
    val k = eye?.let { SidePanels.nearScale(main, it, Side.RIGHT, w, room, ObjDistanceM) } ?: return w to h
    return w * k to room * k
}
