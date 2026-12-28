// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.input.DwellResult
import com.datamesh.xr.toolkit.input.FarTarget
import com.datamesh.xr.toolkit.input.HeadGazeDwell
import com.datamesh.xr.toolkit.input.PokeButton
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.solvers.CardPlacement
import com.datamesh.xr.toolkit.solvers.ConstantViewSize
import com.datamesh.xr.toolkit.solvers.DirectionalIndicator
import com.datamesh.xr.toolkit.solvers.IndicatorState
import com.datamesh.xr.toolkit.solvers.MagnetismOrientation
import com.datamesh.xr.toolkit.solvers.RenderedPanel
import com.datamesh.xr.toolkit.solvers.SurfaceMagnetism
import com.datamesh.xr.toolkit.solvers.SurfaceMagnetismConfig
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.PressableButton
import com.datamesh.xr.toolkit.ui.XrDirectionalArrow
import com.datamesh.xr.toolkit.ui.XrDwellRing
import com.datamesh.xr.toolkit.ui.xrGlass
import kotlin.math.tan

/** The label: its authored size is right at 1 m. */
private const val LabelWidthDp = 200f
private const val LabelHeightDp = 80f
private const val LabelMetresPerDp = ArPlacement.MmPerDpAt1m / 1000f

/**
 * Where the solvers page puts the model: where the gaze snapped ([SurfaceMagnetism]), standing on a floor or a table
 * ([modelOnSurface]), or [ModelFloatM] ahead of the head when no plane is hit. While [update] is told to stay (Hold is
 * on, or the gaze is on the main panel) it keeps its pose, so the model neither follows the gaze nor the head.
 */
internal class SolverModel {
    /** The model's pose, or null before the first snap. */
    var pose: Pose3? = null
        private set

    /** The pose for this frame: [snapped] (with [hit] and its [normal]) unless [stay]. */
    fun update(stay: Boolean, snapped: Pose3?, hit: Boolean, normal: Vec3?, head: Pose3): Pose3? {
        if (stay || snapped == null) return pose
        return (if (hit) modelOnSurface(snapped, normal) else ahead(head, ModelFloatM, upM = -0.1f)).also { pose = it }
    }
}

/** How far ahead the model floats when the gaze meets no plane, metres: in front of the main panel. */
private const val ModelFloatM = 0.8f

/** Space between the model's top and its label, metres. */
private const val LabelGapM = 0.03f

/**
 * The model's pose for a [SurfaceMagnetism] pose [at] on a surface with [normal] (null: floating): its base on a floor
 * or a table; pushed out by half its depth from a wall, so it does not sink into it.
 */
internal fun modelOnSurface(at: Pose3, normal: Vec3?): Pose3 {
    val wall = normal != null && normal.y < FloorNormalY
    return if (wall) at.compose(Pose3(Vec3(0f, 0f, SampleModel.Bounds.halfExtents.z))) else at
}

/** A surface whose normal's vertical part is at least this counts as a floor or table top (as the readout's 0.8). */
private const val FloorNormalY = 0.8f

/** The arrow's own small panel, 1 m ahead of the eye at the view edge. */
private const val ArrowDp = 72f
private const val ArrowDistanceM = 1f

/** The dwell panel: three 72 dp buttons 96 dp apart, 1.2 m away, right of the main panel. */
private const val DwellDistanceM = 1.2f
private const val DwellWidthDp = 320f
private const val DwellHeightDp = 120f
private const val DwellButtonDp = 72f
private const val DwellPitchDp = 96f
private val DwellMetresPerDp = ArPlacement.mmPerDp(DwellDistanceM) / 1000f

/** The dwell panel's size, metres. */
internal val DwellSize: Pair<Float, Float> get() = DwellWidthDp * DwellMetresPerDp to DwellHeightDp * DwellMetresPerDp

/** The dwell panel's buttons in its local frame. */
private val DwellButtons = (-1..1).map { i ->
    val c = i * DwellPitchDp * DwellMetresPerDp; val h = DwellButtonDp / 2 * DwellMetresPerDp
    PokeButton(RectM(c - h, -h, c + h, h))
}

/**
 * Solvers on the device's head pose and planes: the 3D model ([SampleModel]) snaps onto the surface the gaze meets
 * ([SurfaceMagnetism] on the device's anchors; floating 0.8 m ahead, in front of the main panel, when no plane is hit),
 * standing on a floor or a
 * table, and its label floats above it at the same apparent size near or far ([ConstantViewSize]). Hold it, look away,
 * and an arrow at the edge of view points back to it ([DirectionalIndicator]). Three buttons beside the main panel
 * select by head-gaze dwell ([HeadGazeDwell], [XrDwellRing]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DeviceSolvers(device: DeviceXr, modifier: Modifier = Modifier) {
    val anchors = device.anchors ?: return
    val res = LocalContext.current.resources
    val magnet = remember(anchors) {
        SurfaceMagnetism(anchors, SurfaceMagnetismConfig(orientation = MagnetismOrientation.AUTO, missDistanceM = 1.5f))
    }
    val size = remember { ConstantViewSize() }
    val indicator = remember { DirectionalIndicator() }
    var held by remember { mutableStateOf(false) }
    val holding by rememberUpdatedState(held)
    var label by remember { mutableStateOf<Pose3?>(null) }
    var scale by remember { mutableStateOf(1f) }
    var modelPose by remember { mutableStateOf<Pose3?>(null) }
    val follower = remember { SolverModel() }
    var arrow by remember { mutableStateOf<IndicatorState?>(null) }
    var arrowPose by remember { mutableStateOf<Pose3?>(null) }
    var lines by remember { mutableStateOf(emptyList<String>()) }
    val dwell = remember { HeadGazeDwell() }
    var dwellPose by remember { mutableStateOf<Pose3?>(null) }
    var placedBeside by remember { mutableStateOf<RenderedPanel?>(null) }
    var dwellResult by remember { mutableStateOf(DwellResult(emptyList())) }
    var selected by remember { mutableStateOf<String?>(null) }
    val commands = sampleCommands(onRun = { selected = it }).take(DwellButtons.size)
    val latest by rememberUpdatedState(commands)

    LaunchedEffect(device, magnet) {
        snapshotFlow { device.frame }.collect { f ->
            val head = f.head ?: return@collect
            // The dwell buttons start right of the main panel (Recentre puts them back), ahead of the eye only without one.
            val main = device.mainPanel()
            if (main != null && main.movedFrom(placedBeside)) { placedBeside = main; dwellPose = null }
            val panel = dwellPose ?: (main?.let {
                SidePanels.pose(it, Side.RIGHT, DwellSize.first, DwellSize.second)
            } ?: ahead(head, DwellDistanceM, rightM = 0.45f)).also { dwellPose = it }
            dwellResult = dwell.update(head, listOf(FarTarget(panel, DwellButtons)), f.timeMs)
            dwellResult.clicked?.let { (_, b) -> latest.getOrNull(b)?.onClick?.invoke() }
            // The label waits while the gaze is on the main panel, so it never lands in front of what is being read.
            val gaze = Ray3.of(head.position, head.forward)
            val onPanel = device.rayOnSystemPanel(gaze, emptyList())
            if (!holding && !onPanel) label = magnet.update(gaze, f.timeMs)
            val at = label ?: run {
                // No label yet: the gaze has stayed on the main panel since the page opened.
                lines = listOf(res.getString(R.string.solvers_device_waiting), res.getString(R.string.ro_planes, device.planes.name.lowercase()),
                    res.getString(R.string.solvers_device_dwell, dwellResult.progress * 100f, selected ?: res.getString(R.string.ro_none)))
                return@collect
            }
            // The model stands where the gaze snapped (on a wall, pushed out by half its depth); the label above it.
            // With no plane hit, nearer than the label's 1.5 m: at that distance it would be inside the main panel.
            val model = follower.update(holding || onPanel, at, magnet.surface != null, magnet.surface?.normal, head) ?: at
            modelPose = model
            val labelAt = model.transformPoint(Vec3(0f, 2 * SampleModel.Bounds.halfExtents.y + LabelGapM, 0f))
            scale = size.update(head.position, labelAt, f.timeMs)
            val s = indicator.update(head, model.transformPoint(SampleModel.Bounds.centre))
            arrow = s
            arrowPose = if (!s.outOfView) null else {
                val c = indicator.config
                val x = s.x * ArrowDistanceM * tan(CardPlacement.rad(c.halfFovHorizontalDeg))
                val y = s.y * ArrowDistanceM * tan(CardPlacement.rad(c.halfFovVerticalDeg))
                Pose3(head.transformPoint(Vec3(x, y, -ArrowDistanceM)), head.rotation)
            }
            val surface = magnet.surface?.let { res.getString(R.string.solvers_device_surface,
                res.getString(if (it.normal.y > 0.8f) R.string.ro_floor else R.string.ro_wall), it.distance) }
                ?: res.getString(R.string.solvers_device_no_surface)
            lines = listOf(
                res.getString(if (holding) R.string.solvers_device_held_line else R.string.solvers_device_following_line),
                res.getString(R.string.solvers_device_label, model.position.distanceTo(head.position), scale),
                res.getString(R.string.ro_surface, surface),
                res.getString(R.string.ro_planes, device.planes.name.lowercase()),
                res.getString(R.string.solvers_device_arrow, s.offset.yaw, s.offset.pitch,
                    res.getString(if (s.outOfView) R.string.solvers_out_of_view else R.string.solvers_in_view)),
                res.getString(R.string.solvers_device_dwell, dwellResult.progress * 100f, selected ?: res.getString(R.string.ro_none)),
            )
        }
    }

    SideColumn(device, listOf(DwellSize))
    val colors = XrThemes.Additive.colors
    Column(modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.solvers_device_intro), style = XrType.Body, color = colors.text)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { dwellPose = null }) { Text(stringResource(R.string.device_recentre)) }
            OutlinedButton(onClick = { held = !held }) {
                Text(stringResource(if (held) R.string.solvers_device_release else R.string.solvers_device_hold))
            }
        }
        Text(stringResource(R.string.device_readout), style = XrType.Meta, color = colors.meta)
        lines.forEach { Text(it, style = XrType.Body, color = colors.textHi) }
    }
    WorldModel(device, device.model, "solver-model", visible = modelPose != null) { e, _ -> modelPose?.let { e.setPose(it.toRuntime()) } }
    // The label's anchor point is its bottom centre, just above the model.
    val standing = modelPose?.compose(Pose3(Vec3(0f, 2 * SampleModel.Bounds.halfExtents.y + LabelGapM + LabelHeightDp * scale * LabelMetresPerDp / 2, 0f)))
    WorldPanel(device, standing, LabelWidthDp * scale, LabelHeightDp * scale, LabelMetresPerDp, "solver-label", toolkitInput = true) {
        XrThemeProvider(XrThemes.Mrtk3Style) {
            val theme = LocalXrTheme.current
            Box(Modifier.fillMaxSize().xrGlass(theme.colors.panel, RoundedCornerShape(16.dp), theme.colors), contentAlignment = Alignment.Center) {
                Text(stringResource(if (held) R.string.solvers_device_held else R.string.solvers_device_snapping),
                    style = XrType.Body, color = theme.colors.textHi, modifier = Modifier.padding(12.dp))
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).size(10.dp).background(theme.colors.accent, CircleShape))
            }
        }
    }
    val a = arrow
    WorldPanel(device, arrowPose, ArrowDp, ArrowDp, LabelMetresPerDp, "solver-arrow", toolkitInput = true) {
        XrThemeProvider(XrThemes.Mrtk3Style) {
            // The panel itself sits at the edge; the arrow is drawn at its centre, turned toward the label.
            if (a != null) XrDirectionalArrow(a.copy(x = 0f, y = 0f), Modifier.fillMaxSize(), size = 56.dp, fadeMs = 0)
        }
    }
    // The dwell buttons are toolkit targets: the gaze selects them, the system's pointer is ignored on them.
    val d = dwellResult
    WorldPanel(device, dwellPose, DwellWidthDp, DwellHeightDp, DwellMetresPerDp, "solver-dwell", toolkitInput = true) {
        XrThemeProvider(XrThemes.Mrtk3Style) {
            val theme = LocalXrTheme.current
            Box(Modifier.fillMaxSize().xrGlass(theme.colors.panel, RoundedCornerShape(16.dp), theme.colors)) {
                commands.forEachIndexed { i, c ->
                    Box(Modifier.align(Alignment.Center).offset(x = ((i - 1) * DwellPitchDp).dp), contentAlignment = Alignment.Center) {
                        PressableButton(c.copy(onClick = {}), d.targets.firstOrNull()?.visuals?.getOrNull(i) ?: PressVisual.IDLE, size = DwellButtonDp.dp)
                        if (d.dwelling?.second == i) XrDwellRing(d.progress, size = (DwellButtonDp + 16f).dp)
                    }
                }
            }
        }
    }
}
