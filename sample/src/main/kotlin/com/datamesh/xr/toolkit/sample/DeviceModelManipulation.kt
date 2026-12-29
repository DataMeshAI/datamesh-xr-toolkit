// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.input.ArCoreHandSource
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.RenderedPanel
import com.datamesh.xr.toolkit.solvers.manipulation.AppBarPlacement
import com.datamesh.xr.toolkit.solvers.manipulation.BoundsControl
import com.datamesh.xr.toolkit.solvers.manipulation.BoundsHandleKind
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationConstraints
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationPhase
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationSmoothing
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationState
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationTransform
import com.datamesh.xr.toolkit.solvers.manipulation.ModelBounds
import com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulator
import com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulatorConfig
import com.datamesh.xr.toolkit.solvers.manipulation.SystemRayInput
import com.datamesh.xr.toolkit.solvers.manipulation.TransformConstraints
import com.datamesh.xr.toolkit.solvers.manipulation.applyManipulation
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.ui.XrAppBar
import com.datamesh.xr.toolkit.ui.XrAppBarLayout
import com.datamesh.xr.toolkit.ui.feedback.XrAnnouncerHost
import com.datamesh.xr.toolkit.ui.feedback.rememberXrAnnouncer
import java.util.Locale

/** The handles' far reach as an angle ([BoundsControl.farRadiusDeg]), degrees. */
internal const val HandleReachDeg = 2.5f

/** How wide a handle looks from the eye, degrees, between [HandleMinM] and [HandleMaxM]. */
internal const val HandleViewDeg = 2f
internal const val HandleMinM = 0.012f
internal const val HandleMaxM = 0.05f

/** A handle's panel, dp: twice the handle ([HandleDp]), so its clear margin is a larger target for the system's ray. */
internal const val HandleHitDp = HandleDp * 2

/**
 * The scale that draws a handle [handleM] across (unscaled) about [HandleViewDeg] wide seen from [eyeDistanceM] away,
 * within [HandleMinM] and [HandleMaxM], in steps of a tenth so it changes only now and then. 1 without a distance.
 */
internal fun handleViewScale(eyeDistanceM: Float?, handleM: Float): Float {
    if (eyeDistanceM == null || handleM <= 0f) return 1f
    val want = (eyeDistanceM * kotlin.math.tan(Math.toRadians(HandleViewDeg.toDouble())).toFloat()).coerceIn(HandleMinM, HandleMaxM)
    return kotlin.math.round(want / handleM * 10f) / 10f
}

/** How the model is turned from facing the eye: a three-quarter view, so it reads as a solid. */
internal val ModelTurn: Quat = Quat.axisAngle(Vec3.UP, -0.45f)

/** The most handles a box has: eight corners and twelve edges. */
private const val MaxHandles = 20

/**
 * How far beside the model's bounds the hand ray may pass and still hit it, degrees: about 1.5 cm at arm's reach and
 * 4 cm at 1.5 m, so the model is easy to point at without the main panel's edge getting in the way.
 */
internal const val DeviceRayPaddingDeg = 1.5f

/**
 * What the model may do. [yawOnly] turns it about the vertical only (it stays upright); [limits] keeps its scale
 * between half and twice [startScale], else between a quarter and four times (the toolkit's default range).
 */
internal fun modelConstraints(yawOnly: Boolean, limits: Boolean, startScale: Float): ManipulationConstraints =
    ManipulationConstraints(keepUpright = yawOnly, minScale = startScale * (if (limits) 0.5f else 0.25f),
        maxScale = startScale * (if (limits) 2f else 4f))

/**
 * Where the model starts, the centre of its bounds ([half] its unscaled size): at arm's reach beside [main] as the eye
 * sees it, with room under it for the app bar, turned a little ([ModelTurn]). The eye is [head] when it is in front
 * of the main panel, else where the wearer would be ([SidePanels.eye]; an emulator's head pose is fixed and not where
 * its camera is). Ahead of the head without a main panel.
 */
internal fun modelStart(main: RenderedPanel?, head: Pose3, half: Vec3): ManipulationTransform {
    val w = 2 * half.x; val h = 2 * half.y
    val room = h + ObjBarRoomM
    val p = main?.let { SidePanels.near(it, SidePanels.eye(it, head.position), Side.RIGHT, w, room, ObjDistanceM) }
        ?: return ahead(head, ObjDistanceM, upM = -0.15f).let { ManipulationTransform(Pose3(it.position, it.rotation * ModelTurn)) }
    return ManipulationTransform(Pose3(p.position + Vec3(0f, (room - h) / 2, 0f), p.rotation * ModelTurn))
}

/**
 * The place the model and its app bar take at the top of the column right of [main] (width, height, metres), seen from
 * the usual eye in front of the main panel. Not from the head: the column would change as the head moves, and the main
 * panel would be fitted again and again.
 */
internal fun modelSlot(main: RenderedPanel, half: Vec3): Pair<Float, Float> =
    armsReachSlot(main, SidePanels.eye(main, null), 2 * half.x, 2 * half.y)

/**
 * Object manipulation of a 3D model on real hands: the sample's glTF model ([SampleModel], a SceneCore
 * `GltfModelEntity`) at arm's reach beside the main panel. Pinch it (near), or point at it and pinch (far: on a device
 * with the system's own cursor, through [SystemRayInput]; else a dot marks the toolkit's ray), to move and turn it; pinch it with both hands to scale and
 * turn it. The app bar under it shows the [BoundsControl]'s handles round the model's bounds (Adjust), puts it back
 * (Reset), and hides them (Done).
 *
 * The toolkit's bounds are the model's own bounding box ([ModelBounds]); the model's origin is at its base, so it is
 * placed with `applyManipulation(transform, bounds)`, which puts the centre of the bounds at the manipulated pose. Each
 * handle and the ray marker are small panels of their own, turned to the eye, at the place the toolkit hit tests.
 * Buttons on the page switch the constraints: turn about the vertical only, scale limits, and face me.
 */
@Composable
internal fun ModelManipulation(device: DeviceXr, modifier: Modifier, extra: @Composable () -> Unit) {
    val res = LocalContext.current.resources
    // On a device the system's own pointer grabs from afar: the cursor the wearer aims with on panels (see attachSystemRay).
    val systemRay = remember { SystemRayInput() }
    val manipulator = remember {
        ObjectManipulator(ManipulationTransform(), Vec3(0.1f, 0.1f, 0.1f), ObjectManipulatorConfig()).also {
            it.systemRay = systemRay
            // Handles far away are small targets for a jittery ray: reach them within an angle too.
            it.bounds = BoundsControl().also { b -> b.farRadiusDeg = HandleReachDeg }
            // Real hand tracking jitters: smooth the held model, and give the hand ray some slack round a small target.
            it.smoothing = ManipulationSmoothing()
            it.rayPaddingDeg = DeviceRayPaddingDeg
        }
    }
    var bounds by remember { mutableStateOf<ModelBounds?>(null) }
    var yawOnly by remember { mutableStateOf(true) }
    var limits by remember { mutableStateOf(true) }
    var faceMe by remember { mutableStateOf(false) }
    var start by remember { mutableStateOf<ManipulationTransform?>(null) }
    val constraints = modelConstraints(yawOnly, limits, start?.scale ?: 1f)
    val latestConstraints by rememberUpdatedState(constraints)
    LaunchedEffect(faceMe) { manipulator.transformConstraints = if (faceMe) listOf(TransformConstraints.faceUser()) else emptyList() }
    var placedBeside by remember { mutableStateOf<RenderedPanel?>(null) }
    var grabbed by remember { mutableStateOf(false) }
    var adjusting by remember { mutableStateOf(false) }
    var state by remember { mutableStateOf<ManipulationState?>(null) }
    var lines by remember { mutableStateOf(emptyList<String>()) }
    var hudPose by remember { mutableStateOf<Pose3?>(null) }
    val log = remember { ReadoutLog("manipulation-3d") }
    val pinchLog = remember { PinchStartLog("manipulation-3d") }
    val lastDots = remember { arrayOf("") }
    val announcer = rememberXrAnnouncer()

    LaunchedEffect(device) {
        snapshotFlow { device.frame }.collect { f ->
            val head = f.head
            val main = device.mainPanel()
            val b = bounds
            manipulator.config = manipulator.config.copy(constraints = latestConstraints)
            if (b != null && head != null && (start == null || (!grabbed && main != null && main.movedFrom(placedBeside)))) {
                placedBeside = main
                manipulator.halfExtents = b.halfExtents
                val t = modelStart(main, head, b.halfExtents)
                start = t
                manipulator.transform = t
            }
            manipulator.bounds?.visible = adjusting
            val s = manipulator.update(f)
            pinchLog.update(f, s, manipulator)
            // Which dots the page draws (rayHits) and whose ray they are on, logged on each change.
            val dots = s.rayHits.keys.joinToString { it.name.lowercase() }.ifEmpty { "none" } +
                (if (systemRay.active) " (system pointer active)" else " (toolkit ray)")
            if (dots != lastDots[0]) { lastDots[0] = dots; Log.i(ArCoreHandSource.TAG, "manipulation-3d dots: $dots") }
            state = s
            if (s.started) { grabbed = true; announcer.announce(res.getString(R.string.a11y_model_grabbed)) }
            if (s.ended) announcer.announce(res.getString(R.string.a11y_model_released))
            val slot = main?.let { m -> modelSlot(m, (b ?: SampleModel.Bounds).halfExtents) }
            hudPose = main?.let { hudPose(it, Side.RIGHT, (slot?.second ?: 0f) + SidePanels.StackGapM) }
            val p = s.transform.pose.position
            val eye = head?.position
            val yaw = Math.toDegrees(2.0 * kotlin.math.atan2(s.transform.pose.rotation.y.toDouble(), s.transform.pose.rotation.w.toDouble()))
            lines = handLines(res, f) + res.getString(R.string.ro_manip, s.phase.name.lowercase(Locale.ROOT), s.transform.scale,
                String.format(Locale.ROOT, "(%.2f, %.2f, %.2f)", p.x, p.y, p.z)) +
                res.getString(R.string.ro_model_aim, eye?.let { String.format(Locale.ROOT, "%.2f m", it.distanceTo(p)) } ?: "–",
                    s.hovered.joinToString { sideName(res, it) }.ifEmpty { res.getString(R.string.ro_none) },
                    s.rayHits.keys.joinToString { sideName(res, it) }.ifEmpty { res.getString(R.string.ro_none) }) +
                res.getString(R.string.ro_model_box, s.bounds.halfExtents.x * 200f, s.bounds.halfExtents.y * 200f, s.bounds.halfExtents.z * 200f, yaw,
                    s.handle?.let { res.getString(if (it.kind == BoundsHandleKind.SCALE) R.string.ro_handle_corner else R.string.ro_handle_edge, it.index) }
                        ?: res.getString(R.string.ro_none))
            log.maybeLog(f.timeMs, lines)
        }
    }

    // Laid out from the model's known size, so the column is there from the start, as for the other pages.
    val slot = device.mainPanel()?.let { m -> modelSlot(m, (bounds ?: SampleModel.Bounds).halfExtents) }
    SideColumn(device, if (slot != null) listOf(slot, HudSize) else emptyList())
    DevicePage(device, modifier, stringResource(R.string.device_manip_model_intro), lines, hudPose) {
        OutlinedButton(onClick = { start = null; grabbed = false; manipulator.release() }) { Text(stringResource(R.string.device_recentre)) }
        OutlinedButton(onClick = { yawOnly = !yawOnly }) { Text(stringResource(if (yawOnly) R.string.device_c_yaw_on else R.string.device_c_yaw_off)) }
        OutlinedButton(onClick = { limits = !limits }) { Text(stringResource(if (limits) R.string.device_c_limits_on else R.string.device_c_limits_off)) }
        OutlinedButton(onClick = { faceMe = !faceMe }) { Text(stringResource(if (faceMe) R.string.device_c_face_on else R.string.device_c_face_off)) }
        extra()
        XrAnnouncerHost(announcer)
    }
    val s = state
    val shown = s != null && start != null
    val made = WorldModel(device, device.model, "model", visible = shown) { e, b -> s?.let { e.applyManipulation(it.transform, b) } }
    LaunchedEffect(made) {
        made?.let { (e, b) ->
            bounds = b
            runCatching { e.contentDescription = res.getString(R.string.a11y_manip_model) }
            device.session?.let { attachSystemRay(it, e, systemRay) }
        }
    }
    if (s == null || !shown) return

    val held = s.phase != ManipulationPhase.IDLE
    // Handles, markers and the bar turn to the eye: the head when it is in front of the main panel, else where the
    // wearer would be (an emulator's head pose is fixed and not where its camera is).
    val eye = device.mainPanel()?.let { SidePanels.eye(it, device.frame.head?.position) } ?: device.frame.head?.position
    // The bounds: white while adjusting or a hand is on the model, amber while it is held.
    val outline = s.transform.takeIf { adjusting || s.hovered.isNotEmpty() || held }
    BoxOutline(device, bounds?.halfExtents, outline?.takeIf { !held }, 0xFFFFFFFFL, "model-outline")
    BoxOutline(device, bounds?.halfExtents, outline?.takeIf { held }, 0xFFC857FFL, "model-outline-held")
    // Handles and markers keep the size they had at the start, wherever the model is scaled to.
    val mpd = ObjMetresPerDp * (start?.scale ?: 1f)
    val handles = remember(s.bounds, adjusting, constraints) { if (adjusting) manipulator.bounds!!.handles(s.bounds, constraints) else emptyList() }
    // Handles keep about the same size in view at any distance (HandleViewDeg, in steps so the panels are not rescaled
    // every frame), and each panel is twice the handle's size: the system's pointer hits the panel's clear margin too.
    val handleScale = handleViewScale(eye?.distanceTo(s.bounds.centre), HandleDp * mpd)
    for (i in 0 until MaxHandles) {
        val h = handles.getOrNull(i)
        val lit = h != null && (s.handle?.index == h.index || s.hoveredHandle?.index == h.index)
        key(i) {
            // The system's pointer on a handle feeds the model's SystemRayInput too, so it can drag the handle.
            WorldPanel(device, h?.let { facing(it.position, eye) }, HandleHitDp, HandleHitDp, mpd, "model-handle-$i", toolkitInput = true,
                scale = handleScale, components = { session -> systemRayComponents(session, systemRay, "handle $i") }) {
                val shape = if (h?.kind == BoundsHandleKind.SCALE) RectangleShape else CircleShape
                Box(Modifier.size(HandleHitDp.dp), contentAlignment = Alignment.Center) {
                    val d = if (lit) HandleDp else HandleDp * 0.7f
                    Box(Modifier.size(d.dp).border(2.dp, Color.Black.copy(alpha = 0.6f), shape).background(if (lit) Color(0xFFFFC857) else Color.White, shape))
                }
            }
        }
    }
    // A dot where the toolkit's ray meets the bounds. With the system's pointer attached (on a device) rayHits is empty:
    // the system draws its own cursor on the model, and a dot here would be a second one.
    for (side in HandSide.entries) {
        val hit = s.rayHits[side]
        key(side) {
            RayDot(device, hit?.let { facing(it, eye) }, (if (held) 8f else 12f) * mpd, "model-ray-${side.name.lowercase()}")
        }
    }
    val barPose = AppBarPlacement.pose(s.bounds, eye ?: HeadPose.DEFAULT.position)
    val count = XrAppBarLayout.count(removable = true)
    WorldPanel(device, barPose, XrAppBarLayout.widthDp(count), XrAppBarLayout.heightDp, AppBarMpd * (start?.scale ?: 1f), "model-app-bar", toolkitInput = false) {
        XrThemeProvider(XrThemes.Mrtk3Style) {
            XrAppBar(adjusting, { adjusting = it }, stringResource(R.string.manip_adjust), stringResource(R.string.manip_done),
                removeLabel = stringResource(R.string.manip_reset), onRemove = { start = null; grabbed = false; manipulator.release() },
                adjustIcon = Icons.Filled.Edit, doneIcon = Icons.Filled.Check, removeIcon = Icons.Filled.Refresh)
        }
    }
}
