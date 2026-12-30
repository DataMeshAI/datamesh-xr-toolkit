// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.anchors.InMemoryWorldAnchors
import com.datamesh.xr.toolkit.anchors.SimPlane
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.DwellConfig
import com.datamesh.xr.toolkit.input.DwellResult
import com.datamesh.xr.toolkit.input.FarTarget
import com.datamesh.xr.toolkit.input.HeadGazeDwell
import com.datamesh.xr.toolkit.input.PokeButton
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.interaction.toInteractionStates
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.CardPlacement
import com.datamesh.xr.toolkit.solvers.ConstantViewSize
import com.datamesh.xr.toolkit.solvers.ConstantViewSizeConfig
import com.datamesh.xr.toolkit.solvers.DirectionalIndicator
import com.datamesh.xr.toolkit.solvers.FollowConfig
import com.datamesh.xr.toolkit.solvers.FollowSolver
import com.datamesh.xr.toolkit.solvers.IndicatorState
import com.datamesh.xr.toolkit.solvers.MagnetismOrientation
import com.datamesh.xr.toolkit.solvers.PoseSteps
import com.datamesh.xr.toolkit.solvers.SolverChain
import com.datamesh.xr.toolkit.solvers.SolverFrame
import com.datamesh.xr.toolkit.solvers.SurfaceMagnetism
import com.datamesh.xr.toolkit.solvers.SurfaceMagnetismConfig
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.PressableButton
import com.datamesh.xr.toolkit.ui.XrDirectionalArrow
import com.datamesh.xr.toolkit.ui.XrDwellRing
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The simulation's step, milliseconds of scene time per tick. */
private const val SolverStepMs = 16L

/** One pass of the auto-play script, milliseconds. */
internal const val SolversLoopMs = 12_000L

/** The eye of every simulated head on this screen. */
private val SolverEye = Vec3(0f, 1.6f, 0f)

/** A label 0.2 m wide; its authored size is right at 1 m. */
private const val LabelWidthM = 0.2f

/** The dwell panel's three buttons: 72 dp faces 96 dp apart, drawn at 800 dp per metre, 1 m ahead of the eye. */
private const val DwellDpPerM = 800f
private const val DwellPitchM = 0.12f
private const val DwellButtonDp = 72f
private val DwellPanel = FarTarget(Pose3(Vec3(0f, 1.6f, -1f), Quat.IDENTITY), (-1..1).map { i ->
    val c = i * DwellPitchM; val h = DwellButtonDp / DwellDpPerM / 2
    PokeButton(RectM(c - h, -h, c + h, h))
})

/** The dwell gaze's path over the loop: (time ms, x on the panel in metres). Look, select, glance, select, look away. */
private val DwellKeys = listOf(0L to -0.3f, 600L to -0.12f, 2_400L to -0.12f, 2_700L to 0f, 3_200L to 0f, 3_500L to 0.12f,
    5_400L to 0.12f, 5_900L to 0.3f, 7_000L to 0.3f, 7_600L to 0f, 9_400L to 0f, 9_900L to -0.3f, 12_000L to -0.3f)

/** The chain example's follow: 1.2 m ahead at eye height. */
private val ChainFollow = FollowConfig(distanceM = 1.2f, belowGazeDeg = 0f)

/**
 * The Solvers screen's scene, plain state stepped on scene time: a label moving away (constant view size), a head
 * turning away from a target (directional indicator), and a gaze ray sweeping over a floor, a table and a wall
 * (surface magnetism on [InMemoryWorldAnchors]).
 */
internal class SolversScene {
    val table = SimPlane(Vec3(0f, 0.75f, -1.6f), Vec3.UP, halfExtentM = 0.4f)
    val wallZ = -3.5f
    val anchors = InMemoryWorldAnchors(listOf(SimPlane(Vec3.ZERO, Vec3.UP), table, SimPlane(Vec3(0f, 0f, wallZ), Vec3(0f, 0f, 1f))))
    val size = ConstantViewSize(ConstantViewSizeConfig(referenceDistanceM = 1f, minScale = 0.5f, maxScale = 5f))
    val indicator = DirectionalIndicator()
    val magnet = SurfaceMagnetism(anchors, SurfaceMagnetismConfig(surfaceOffsetM = 0.02f, orientation = MagnetismOrientation.ALIGN_TO_SURFACE, halfLifeMs = 80f))
    val dwell = HeadGazeDwell(DwellConfig())

    /** The chain example's room, seen from above: a wall ahead and a wall to the right; nothing behind or to the left. */
    val chainWallZ = -1.6f
    val chainWallX = 1.0f
    val chainAnchors = InMemoryWorldAnchors(listOf(SimPlane(Vec3(0f, 0f, chainWallZ), Vec3(0f, 0f, 1f)), SimPlane(Vec3(chainWallX, 0f, 0f), Vec3(-1f, 0f, 0f))))

    /** Follow the head, snap onto the wall in that direction, face the user; smoothed once at the end. */
    val chain = SolverChain(listOf(
        PoseSteps.followTarget(ChainFollow),
        PoseSteps.surface(chainAnchors, SurfaceMagnetismConfig(surfaceOffsetM = 0.02f, orientation = MagnetismOrientation.ALIGN_TO_SURFACE)),
        PoseSteps.faceUser(),
    ), halfLifeMs = 120f)

    /** The chain's smoothed pose after the last step. */
    var chainPose: Pose3 = Pose3(SolverEye)
        private set

    /** Where the follow step alone would put the content (before snapping and smoothing). */
    fun chainFollowSpot(): Vec3 = FollowSolver(ChainFollow).target(head()).position

    /** Where the dwell gaze meets the panel, metres right of its centre. */
    var gazeX = -0.3f

    var dwellResult = DwellResult(emptyList())
        private set

    /** The last button dwell selected, or null. */
    var selected: Int? = null
        private set

    /** The target the indicator points at: 2 m straight ahead of the starting head. */
    val target = Vec3(0f, 1.6f, -2f)

    /** The moving label's distance from the eye, metres. */
    var labelDistanceM = 1f

    /** The indicator head's turn, degrees (left positive). */
    var headYawDeg = 0f

    /** The gaze ray's pitch, degrees (up positive). */
    var gazePitchDeg = -60f

    var timeMs = 0L
        private set

    var arrow: IndicatorState = indicator.update(head(), target)
        private set

    fun head(): Pose3 = Pose3(SolverEye, Quat.axisAngle(Vec3.UP, CardPlacement.rad(headYawDeg)))

    fun gaze(): Ray3 {
        val p = CardPlacement.rad(gazePitchDeg)
        return Ray3.of(SolverEye, Vec3(0f, sin(p), -cos(p)))
    }

    fun labelPosition(): Vec3 = Vec3(0f, 1.6f, -labelDistanceM)

    fun step() {
        timeMs += SolverStepMs
        size.update(SolverEye, labelPosition(), timeMs)
        arrow = indicator.update(head(), target)
        magnet.update(gaze(), timeMs)
        dwellResult = dwell.update(dwellRay(), listOf(DwellPanel), timeMs)
        dwellResult.clicked?.let { selected = it.second }
        chainPose = chain.update(SolverFrame(head(), timeMs))
    }

    fun dwellRay(): Ray3 = Ray3.of(SolverEye, Vec3(gazeX, 0f, -1f))

    /** Places everything for loop time [t] (ms). */
    fun script(t: Long) {
        val phase = (t % SolversLoopMs).toFloat() / SolversLoopMs
        val wave = (1f - cos(2f * PI.toFloat() * phase)) / 2f // 0 -> 1 -> 0 over the loop
        labelDistanceM = 1f + 3f * wave
        // Turn right past the edge, back, then all the way round behind and back.
        headYawDeg = when {
            phase < 0.25f -> -80f * (phase / 0.25f)
            phase < 0.45f -> -80f + 80f * ((phase - 0.25f) / 0.2f)
            phase < 0.75f -> 175f * ((phase - 0.45f) / 0.3f)
            else -> 175f * (1f - (phase - 0.75f) / 0.25f)
        }
        gazePitchDeg = -60f + 70f * wave
        val lt = t % SolversLoopMs
        val i = DwellKeys.indexOfLast { it.first <= lt }.coerceAtLeast(0)
        val a = DwellKeys[i]; val b = DwellKeys.getOrElse(i + 1) { a }
        gazeX = if (b.first > a.first) a.second + (b.second - a.second) * (lt - a.first) / (b.first - a.first) else a.second
    }

    fun reset() {
        timeMs = 0L
        size.reset(); indicator.reset(); magnet.reset(); dwell.reset(); chain.reset(); selected = null
        script(0)
        step()
    }
}

/** Runs the script from its start to [toMs], stepping the scene as the demo does. */
internal fun SolversScene.runScript(toMs: Long) {
    var t = 0L
    while (t < toMs) { t += SolverStepMs; script(t); step() }
}

/**
 * Solvers without a headset, four simulated views: a label moving from 1 m to 4 m away beside one that
 * keeps its size ([ConstantViewSize]); a head turning away from a target with the edge arrow
 * ([DirectionalIndicator], [XrDirectionalArrow]); and a gaze ray sweeping down to up over a floor, a table and a wall
 * with content snapping onto them ([SurfaceMagnetism]); and a head-gaze dwell ring filling on real buttons until they
 * select ([HeadGazeDwell], [XrDwellRing]). It plays by itself for hands-free recording.
 *
 * With [chainToggle], a button switches to a fifth view: a [SolverChain] that follows the turning head, snaps onto
 * the wall in that direction and faces the user.
 *
 * @param startAtMs run the script this far before the first frame (used for screenshots).
 * @param autoPlay whether to play.
 * @param chainToggle whether to offer the chain view.
 * @param showChain whether to start on the chain view.
 */
@Composable
fun SolversDemo(modifier: Modifier = Modifier, startAtMs: Long = 0L, autoPlay: Boolean = true, chainToggle: Boolean = false, showChain: Boolean = false) {
    var chainView by remember { mutableStateOf(showChain && chainToggle) }
    val scene = remember { SolversScene().also { it.reset(); it.runScript(startAtMs) } }
    var auto by remember { mutableStateOf(autoPlay) }
    var loopT by remember { mutableStateOf(startAtMs) }
    var frame by remember { mutableIntStateOf(0) }

    // Stepped on the frame clock, as StickDemo is: real time on a device, the virtual time the screenshot tests advance
    // (with the choreographer paused) under Robolectric, so a shot shows the same moment on every run.
    LaunchedEffect(scene, auto) {
        if (!auto) return@LaunchedEffect
        var last = -1L
        while (true) {
            withFrameMillis { ms ->
                // After a gap (the app in the background), carry on from now rather than catch up step by step.
                if (last < 0) last = ms else if (ms - last > 250) last = ms - SolverStepMs
                while (ms - last >= SolverStepMs) {
                    last += SolverStepMs
                    loopT = (loopT + SolverStepMs) % SolversLoopMs
                    scene.script(loopT)
                    scene.step()
                    frame++
                }
            }
        }
    }

    val colors = XrThemes.Additive.colors
    // Reading the frame counter recomposes the panes every tick; the scene itself is plain state.
    val tick = frame
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.solvers_intro), style = XrType.Meta, color = colors.meta)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { auto = !auto }) {
                Text(stringResource(if (auto) R.string.placement_stop else R.string.placement_auto))
            }
            if (chainToggle) {
                OutlinedButton(onClick = { chainView = !chainView }) {
                    Text(stringResource(if (chainView) R.string.solvers_chain_back else R.string.solvers_chain_show))
                }
            }
        }
        if (chainView) {
            val yaw = if (scene.headYawDeg >= 0f) stringResource(R.string.solvers_turn_left, scene.headYawDeg)
            else stringResource(R.string.solvers_turn_right, -scene.headYawDeg)
            val onWall = scene.chainAnchors.hitTest(Ray3.of(SolverEye, scene.chainFollowSpot() - SolverEye)) != null
            Pane(stringResource(R.string.solvers_chain_title), stringResource(R.string.solvers_chain_status, yaw,
                stringResource(if (onWall) R.string.solvers_chain_on_wall else R.string.solvers_chain_ahead))) {
                Canvas(Modifier.fillMaxSize()) { drawChain(scene, tick, colors.textHi, colors.accent) }
            }
            return@Column
        }
        Pane(stringResource(R.string.solvers_size_title),
            stringResource(R.string.solvers_size_status, scene.labelDistanceM, scene.size.scale)) {
            Canvas(Modifier.fillMaxSize()) { drawSizes(scene, tick, colors.textHi, colors.accent) }
            Text(stringResource(R.string.solvers_size_fixed), style = XrType.Meta, color = colors.meta,
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
            Text(stringResource(R.string.solvers_size_constant), style = XrType.Meta, color = colors.meta,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp))
        }
        val arrow = scene.arrow
        Pane(stringResource(R.string.solvers_arrow_title),
            stringResource(R.string.solvers_arrow_status,
                if (scene.headYawDeg >= 0f) stringResource(R.string.solvers_turn_left, scene.headYawDeg)
                else stringResource(R.string.solvers_turn_right, -scene.headYawDeg),
                stringResource(if (arrow.outOfView) R.string.solvers_out_of_view else R.string.solvers_in_view))) {
            Canvas(Modifier.fillMaxSize()) { drawView(arrow, tick, colors.accent) }
            XrThemeProvider(XrThemes.Mrtk3Style) { XrDirectionalArrow(arrow, Modifier.fillMaxSize(), fadeMs = 0) }
        }
        val surface = scene.magnet.surface
        val on = when {
            surface == null -> stringResource(R.string.solvers_surface_none)
            surface.normal.z > 0.5f -> stringResource(R.string.ro_wall)
            surface.point.y > 0.5f -> stringResource(R.string.solvers_table)
            else -> stringResource(R.string.solvers_floor)
        }
        Pane(stringResource(R.string.solvers_magnet_title), stringResource(R.string.solvers_magnet_status, on)) {
            Canvas(Modifier.fillMaxSize()) { drawSide(scene, tick, colors.textHi, colors.accent) }
        }
        val commands = sampleCommands().take(3)
        val dwell = scene.dwellResult
        Pane(stringResource(R.string.solvers_dwell_title), stringResource(R.string.solvers_dwell_status,
            dwell.dwelling?.let { commands[it.second].label } ?: stringResource(R.string.solvers_surface_none),
            scene.selected?.let { commands[it].label } ?: stringResource(R.string.ro_none))) {
            DwellPanelView(commands, dwell, scene.gazeX)
        }
    }
}

/** The dwell panel: three real buttons drawn from the dwell result, a ring on the one looked at, and the gaze dot. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.DwellPanelView(commands: List<XrCommand>, dwell: DwellResult, gazeX: Float) {
    // Through the shared interaction state (the GAZE_DWELL source) and back to what the buttons draw.
    val visuals = dwell.toInteractionStates().firstOrNull().orEmpty().map { it.toPressVisual() }
    XrThemeProvider(XrThemes.Mrtk3Style) {
        Box(Modifier.align(Alignment.Center)) {
            commands.forEachIndexed { i, c ->
                val x = ((i - 1) * DwellPitchM * DwellDpPerM).dp
                Box(Modifier.align(Alignment.Center).offset(x = x), contentAlignment = Alignment.Center) {
                    PressableButton(c, visuals.getOrElse(i) { PressVisual.IDLE }, size = DwellButtonDp.dp)
                    if (dwell.dwelling?.second == i) XrDwellRing(dwell.progress, size = (DwellButtonDp + 16f).dp)
                }
            }
            Box(Modifier.align(Alignment.Center).offset(x = (gazeX * DwellDpPerM).dp).size(10.dp).background(Color.White, CircleShape))
        }
    }
}

/** A titled, outlined pane with a status line and a drawing area. */
@Composable
private fun ColumnScope.Pane(title: String, status: String, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val colors = XrThemes.Additive.colors
    Column(Modifier.fillMaxWidth().weight(1f).border(1.dp, colors.hairline).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = XrType.Body, color = colors.textHi)
        Text(status, style = XrType.Meta, color = colors.text)
        Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black), content = content)
    }
}

/**
 * Two labels as the eye sees them (pinhole projection): on the left one at its authored size, shrinking with distance;
 * on the right one scaled by [ConstantViewSize], keeping its apparent size. [frame] only forces the redraw.
 */
private fun DrawScope.drawSizes(scene: SolversScene, @Suppress("UNUSED_PARAMETER") frame: Int, ink: Color, accent: Color) {
    // At 1 m a 0.2 m label spans a quarter of the pane's width.
    val focal = size.width * 0.25f / LabelWidthM
    val d = scene.labelDistanceM
    fun label(cx: Float, widthM: Float, colour: Color) {
        val w = focal * widthM / d
        val h = w * 0.45f
        drawRoundRect(colour, Offset(cx - w / 2, size.height / 2 - h / 2), Size(w, h),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(h * 0.2f), style = Stroke(2.dp.toPx()))
        drawLine(colour, Offset(cx - w * 0.3f, size.height / 2), Offset(cx + w * 0.3f, size.height / 2), strokeWidth = 2.dp.toPx())
    }
    label(size.width * 0.27f, LabelWidthM, ink)
    label(size.width * 0.73f, LabelWidthM * scene.size.scale, accent)
}

/** The head's view (60 x 40 degrees): the target as a dot while in view. [frame] only forces the redraw. */
private fun DrawScope.drawView(arrow: IndicatorState, @Suppress("UNUSED_PARAMETER") frame: Int, accent: Color) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
    drawRect(Color(0x5580E8FF), style = Stroke(1.5.dp.toPx(), pathEffect = dash))
    val o = arrow.offset
    val x = -o.yaw / CardPlacement.OffViewYawDeg
    val y = o.pitch / CardPlacement.OffViewPitchDeg
    if (!arrow.outOfView && kotlin.math.abs(x) <= 1f && kotlin.math.abs(y) <= 1f) {
        drawCircle(accent, radius = 10.dp.toPx(), center = Offset((x + 1f) / 2f * size.width, (1f - y) / 2f * size.height))
    }
}

/**
 * The chain seen from above (-Z up, +X right): the two walls, the head and where it looks, the follow spot alone (a
 * ring) and the chain's smoothed result as a bar along its face with a tick toward its face normal. [frame] only forces
 * the redraw.
 */
private fun DrawScope.drawChain(scene: SolversScene, @Suppress("UNUSED_PARAMETER") frame: Int, ink: Color, accent: Color) {
    val s = minOf(size.width / 3.6f, size.height / 3.4f)
    val ox = size.width / 2 - 0.1f * s
    val oy = size.height / 2 + 0.1f * s
    fun px(v: Vec3) = Offset(ox + v.x * s, oy + v.z * s)
    val surfaceInk = Color(0xFF8899AA)
    drawLine(surfaceInk, px(Vec3(-1.6f, 0f, scene.chainWallZ)), px(Vec3(scene.chainWallX, 0f, scene.chainWallZ)), strokeWidth = 3.dp.toPx())
    drawLine(surfaceInk, px(Vec3(scene.chainWallX, 0f, scene.chainWallZ)), px(Vec3(scene.chainWallX, 0f, 1.4f)), strokeWidth = 3.dp.toPx())
    val head = scene.head()
    val eye = px(SolverEye)
    drawLine(Color(0xAAFFFFFF), eye, px(SolverEye + head.forward * 1.2f), strokeWidth = 1.5.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
    drawCircle(ink, radius = 7.dp.toPx(), center = eye)
    drawCircle(ink.copy(alpha = 0.6f), radius = 8.dp.toPx(), center = px(scene.chainFollowSpot()), style = Stroke(1.5.dp.toPx()))
    val p = scene.chainPose
    drawLine(accent, px(p.transformPoint(Vec3(-0.2f, 0f, 0f))), px(p.transformPoint(Vec3(0.2f, 0f, 0f))),
        strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
    drawLine(accent, px(p.position), px(p.transformPoint(Vec3(0f, 0f, 0.15f))), strokeWidth = 2.dp.toPx())
}

/**
 * Seen from the side (-Z to the right, +Y up): floor, table, wall, the gaze ray, and the snapped content as a bar
 * along its surface with a tick along its face normal. [frame] only forces the redraw.
 */
private fun DrawScope.drawSide(scene: SolversScene, @Suppress("UNUSED_PARAMETER") frame: Int, ink: Color, accent: Color) {
    val s = minOf(size.width / 4.2f, size.height / 2.2f)
    val ox = size.width / 2 - 1.85f * s
    val oy = size.height / 2 + 1.0f * s
    fun px(z: Float, y: Float) = Offset(ox - z * s, oy - y * s)
    fun px(v: Vec3) = px(v.z, v.y)
    val surfaceInk = Color(0xFF8899AA)
    drawLine(surfaceInk, px(0.3f, 0f), px(scene.wallZ, 0f), strokeWidth = 3.dp.toPx())
    drawLine(surfaceInk, px(scene.wallZ, 0f), px(scene.wallZ, 2.1f), strokeWidth = 3.dp.toPx())
    val t = scene.table
    drawLine(surfaceInk, px(t.centre.z + t.halfExtentM, t.centre.y), px(t.centre.z - t.halfExtentM, t.centre.y), strokeWidth = 3.dp.toPx())
    drawLine(surfaceInk.copy(alpha = 0.5f), px(t.centre.z, 0f), px(t.centre.z, t.centre.y), strokeWidth = 2.dp.toPx())
    val eye = px(SolverEye)
    drawCircle(ink, radius = 7.dp.toPx(), center = eye)
    val ray = scene.gaze()
    val end = scene.magnet.surface?.point ?: ray.at(4f)
    drawLine(Color(0xAAFFFFFF), eye, px(end), strokeWidth = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
    scene.magnet.pose?.let { p ->
        drawLine(accent, px(p.transformPoint(Vec3(0f, -0.18f, 0f))), px(p.transformPoint(Vec3(0f, 0.18f, 0f))),
            strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
        drawLine(accent, px(p.position), px(p.transformPoint(Vec3(0f, 0f, 0.15f))), strokeWidth = 2.dp.toPx())
    }
}
