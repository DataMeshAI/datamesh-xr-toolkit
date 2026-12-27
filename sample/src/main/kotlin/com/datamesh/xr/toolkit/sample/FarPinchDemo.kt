// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import com.datamesh.xr.toolkit.commands.XrCommand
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
import com.datamesh.xr.toolkit.input.PanelMapping
import com.datamesh.xr.toolkit.input.PinchRecognizer
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.RectDp
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.SimKeyboard
import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.HandMenu
import com.datamesh.xr.toolkit.ui.PressableButton
import com.datamesh.xr.toolkit.ui.xrGlass
import kotlin.math.roundToInt

/** The hand menu's real scale (as in the hand-menu demo). */
private const val FarMenuMetresPerDp = ArPlacement.MmPerDpAt1m / 1000f * HandMenuEngine.HandMenuScale

/**
 * A panel of three buttons 1.5 m ahead, a little right of and below the eye, facing the user, at a card's scale for that
 * distance. Shared with the Device-mode far-pinch page, which places it in front of the wearer.
 */
internal object FarPanel {
    const val DistanceM = 1.5f
    const val MetresPerDp = ArPlacement.MmPerDpAt1m / 1000f * DistanceM
    const val Pad = 12f
    const val Button = 96f
    const val Gap = 12f
    const val Count = 3
    const val WidthDp = 2 * Pad + Count * Button + (Count - 1) * Gap
    const val HeightDp = 2 * Pad + Button
    val pose = Pose3(Vec3(0.25f, 1.5f, -DistanceM))

    /** Button rectangles in dp: the drawing and the hit test use the same numbers. */
    val rects: List<RectDp> = List(Count) { i -> val l = Pad + i * (Button + Gap); RectDp(l, Pad, l + Button, Pad + Button) }
    private val mapping = PanelMapping(WidthDp, HeightDp, MetresPerDp)

    fun target(enabled: (Int) -> Boolean) = target(pose, enabled)

    /** The same panel at [at] (Device mode places it in front of the wearer). */
    fun target(at: Pose3, enabled: (Int) -> Boolean) = FarTarget(at, mapping.buttons(rects, enabled), mapping.toLocal(RectDp(0f, 0f, WidthDp, HeightDp)))

    fun centre(i: Int): Vec3 = pose.transformPoint(mapping.toLocal(rects[i].centerX, rects[i].centerY))
}

/**
 * A stand-in for a system panel (one the app does not hit-test itself, such as a `SpatialPanel` or another app's
 * window), above the far panel, where the script drags the ray off the third button: a [FarTarget]
 * with no buttons and bounds. The ray stops at it, so nothing behind it can be hovered or pressed through it.
 */
internal object SystemPanelStandIn {
    const val WidthM = 0.24f
    const val HeightM = 0.14f

    /** Where the script drags the ray off the third button: above it, beyond the panel's top edge. */
    val dragOff: Vec3 = FarPanel.centre(2) + Vec3(0.1f, 0.3f, 0f)

    /** Around [dragOff], 5 cm nearer than the panel, so the dragged ray meets it wherever the hand is. */
    val pose: Pose3 = Pose3(dragOff + Vec3(0f, 0f, 0.05f))
    val target: FarTarget = FarTarget(pose, emptyList(), RectM(-WidthM / 2, -HeightM / 2, WidthM / 2, HeightM / 2))
}

/**
 * One step of the auto-play script: at [atMs] into the loop, run [action] on the simulated hand. Times are on the
 * simulator's clock, so the loop runs the same under a screenshot test's virtual time.
 */
private class Step(val atMs: Long, val action: (SimulatedHandSource, HandMenuEngine.HandMenuState) -> Unit)

private val Script: List<Step> = listOf(
    Step(0) { s, _ -> s.palmUp(HandSide.LEFT); s.aimAt(HandSide.RIGHT, FarPanel.centre(0)) },
    Step(900) { s, _ -> s.pinch(HandSide.RIGHT, true) },
    Step(1_200) { s, _ -> s.pinch(HandSide.RIGHT, false) },
    Step(1_800) { s, _ -> s.aimAt(HandSide.RIGHT, FarPanel.centre(1)) },
    Step(2_700) { s, _ -> s.pinch(HandSide.RIGHT, true) },
    Step(3_000) { s, _ -> s.pinch(HandSide.RIGHT, false) },
    Step(3_600) { s, _ -> s.aimAt(HandSide.RIGHT, FarPanel.centre(2)) },
    Step(4_500) { s, _ -> s.pinch(HandSide.RIGHT, true) },
    // Dragged off while pinched: the press is cancelled and the release does nothing.
    Step(4_800) { s, _ -> s.aimAt(HandSide.RIGHT, SystemPanelStandIn.dragOff) },
    Step(5_400) { s, _ -> s.pinch(HandSide.RIGHT, false) },
    Step(6_000) { s, m -> menuButtonCentre(m, 1)?.let { s.aimAt(HandSide.RIGHT, it) } },
    Step(6_900) { s, _ -> s.pinch(HandSide.RIGHT, true) },
    Step(7_200) { s, _ -> s.pinch(HandSide.RIGHT, false) },
)
private const val ScriptLoopMs = 7_800L

private fun menuButtonCentre(menu: HandMenuEngine.HandMenuState, index: Int): Vec3? {
    val pose = menu.pose ?: return null
    val r = HandMenuLayout.buttons(menuCount).getOrNull(index) ?: return null
    return pose.transformPoint(PanelMapping(menu.widthDp, menu.heightDp, FarMenuMetresPerDp).toLocal(r.centerX, r.centerY))
}

/** The hand menu shows four of the sample's commands; the far panel shows three others. */
private const val menuCount = 4

/**
 * Far interaction driven by a simulated hand: the right hand's ray ([HandRay]) and pinch ([PinchRecognizer]) select
 * buttons on a panel 1.5 m away ([FarPointer]) and on the hand menu ([HandMenuEngine] with far select on). Hover makes a
 * button glow, a pinch presses it and the release selects it. The scene is shown through a perspective view from a
 * fixed head, so it runs on any phone or emulator. It plays a loop on its own (for recording) until a simulator key is
 * pressed or auto-play is switched off.
 *
 * This sample turns hand-menu far select on because nothing else gives this view ray input. On a device, leave it off
 * when the menu's panel already gets the system's ray and pinch (see docs/far-interaction.md).
 *
 * With [systemPanel], a system panel stand-in ([SystemPanelStandIn]) hangs where the script drags the ray off the
 * third button: the ray stops at its face.
 *
 * @param autoPlay start with the auto-play loop running.
 * @param scriptOffsetMs start the loop this far in (used for screenshots).
 * @param systemPanel show the system panel stand-in.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FarPinchDemo(modifier: Modifier = Modifier, autoPlay: Boolean = true, scriptOffsetMs: Long = 0L, systemPanel: Boolean = false) {
    var selected by remember { mutableStateOf<String?>(null) }
    val all = sampleCommands(onRun = { selected = it })
    val panelCommands = all.take(FarPanel.Count)
    val menuCommands = all.drop(FarPanel.Count).take(menuCount)
    val latestPanel by rememberUpdatedState(panelCommands)
    val latestMenu by rememberUpdatedState(menuCommands)
    val source = remember { SimulatedHandSource(headPose = { HeadPose.DEFAULT }, clock = SystemClock::uptimeMillis) }
    val engine = remember { HandMenuEngine(farSelect = FarPointerConfig()) }
    val pointer = remember { FarPointer() }
    val ray = remember { HandRay() }
    val pinch = remember { PinchRecognizer() }
    var playing by remember { mutableStateOf(autoPlay) }
    var frame by remember { mutableStateOf(HandsFrame.EMPTY) }
    var menu by remember { mutableStateOf(HandMenuEngine.HandMenuState()) }
    var far by remember { mutableStateOf(FarPointerResult(emptyList())) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(source) {
        startSimHands(source)
        var startMs: Long? = null
        var next = 0
        source.frames.collect { f ->
            frame = f
            if (playing) {
                val t0 = startMs ?: (f.timeMs - scriptOffsetMs).also {
                    // Starting part-way in: set the scene with the first step, then continue from the offset.
                    startMs = it; Script[0].action(source, menu)
                    next = Script.indexOfFirst { s -> s.atMs > scriptOffsetMs % ScriptLoopMs }.let { i -> if (i < 0) Script.size else i }
                }
                val t = (f.timeMs - t0) % ScriptLoopMs
                if (next >= Script.size && t < Script.last().atMs) next = 0
                while (next < Script.size && Script[next].atMs <= t) { Script[next].action(source, menu); next++ }
            } else startMs = null
            val m = latestMenu
            val state = engine.update(f, m.size, { m[it].enabled }, FarMenuMetresPerDp)
            menu = state
            state.clicked?.let { m.getOrNull(it)?.onClick?.invoke() }
            // One hand, two pointers: the hand menu is always nearer, so while its far ray hits the menu the panel gets no ray.
            val p = latestPanel
            val handRay = ray.update(f.right, f.head, f.timeMs)
            val pinching = pinch.update(f.right)
            val panel = FarPanel.target { p[it].enabled }
            val targets = if (systemPanel) listOf(panel, SystemPanelStandIn.target) else listOf(panel)
            val result = pointer.update(if (state.farHit != null) null else handRay, pinching, targets, f.timeMs)
            far = result
            result.targets.firstOrNull()?.clicked?.let { p.getOrNull(it)?.onClick?.invoke() }
        }
    }
    DisposableEffect(source) { onDispose { source.stop() } }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.far_intro), style = XrType.Meta, color = XrThemes.Additive.colors.meta)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { playing = !playing }) {
                Text(stringResource(if (playing) R.string.far_auto_stop else R.string.far_auto_start))
            }
            for (i in 0 until FarPanel.Count) {
                OutlinedButton(onClick = { playing = false; source.aimAt(HandSide.RIGHT, FarPanel.centre(i)) }) {
                    Text(stringResource(R.string.far_aim, i + 1))
                }
            }
            OutlinedButton(onClick = { playing = false; source.pinch(HandSide.RIGHT, !source.pinching(HandSide.RIGHT)) }) {
                Text(stringResource(R.string.far_pinch))
            }
            OutlinedButton(onClick = { playing = false; source.palmUp(HandSide.LEFT) }) { Text(stringResource(R.string.hand_palm_up)) }
        }
        Text(selected?.let { stringResource(R.string.far_selected, it) } ?: stringResource(R.string.far_none),
            style = XrType.Body, color = XrThemes.Additive.colors.textHi)
        FarViewport(frame, menu, far, panelCommands, menuCommands, systemPanel, Modifier.fillMaxWidth().weight(1f)
            .focusRequester(focus).focusable()
            .onKeyEvent { e ->
                val handled = e.type == KeyEventType.KeyDown && SimKeyboard.handle(e.nativeKeyEvent.keyCode, source)
                if (handled) playing = false
                handled
            })
    }
}

/** A perspective view from [HeadPose.DEFAULT], looking slightly down. */
private class FarCamera(val widthPx: Float, val heightPx: Float) {
    private val focal = widthPx * 0.9f
    private val head = HeadPose.DEFAULT

    /** Screen position and pixels-per-metre at [world], or null behind the eye. */
    fun project(world: Vec3): Pair<Offset, Float>? {
        val l = head.inverseTransformPoint(world)
        val depth = -l.z
        if (depth < 0.05f) return null
        return Offset(widthPx / 2 + focal * l.x / depth, heightPx / 2 - focal * (l.y / depth + LookDown)) to focal / depth
    }

    companion object {
        /** Tangent of the view's downward tilt (about 17 degrees). */
        const val LookDown = 0.3f
    }
}

@Composable
private fun FarViewport(
    frame: HandsFrame,
    menu: HandMenuEngine.HandMenuState,
    far: FarPointerResult,
    panelCommands: List<XrCommand>,
    menuCommands: List<XrCommand>,
    systemPanel: Boolean,
    modifier: Modifier,
) {
    val density = LocalDensity.current.density
    val caption = stringResource(R.string.far_caption)
    BoxWithConstraints(modifier.background(Color.Black)) {
        val camera = FarCamera(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())

        @Composable
        fun Placed(at: Vec3, metresPerDp: Float, widthDp: Float, heightDp: Float, content: @Composable () -> Unit) {
            val (centre, pxPerM) = camera.project(at) ?: return
            val scale = pxPerM * metresPerDp / density
            val wPx = widthDp * density; val hPx = heightDp * density
            Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
                .offset { IntOffset((centre.x - wPx / 2).roundToInt(), (centre.y - hPx / 2).roundToInt()) }
                .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin.Center }) { content() }
        }

        XrThemeProvider(XrThemes.Mrtk3Style) {
            val visuals = far.targets.firstOrNull()?.visuals.orEmpty()
            Placed(FarPanel.pose.position, FarPanel.MetresPerDp, FarPanel.WidthDp, FarPanel.HeightDp) {
                FarPanelContent(panelCommands, visuals)
            }
            if (systemPanel) {
                val w = SystemPanelStandIn.WidthM / FarPanel.MetresPerDp
                val h = SystemPanelStandIn.HeightM / FarPanel.MetresPerDp
                Placed(SystemPanelStandIn.pose.position, FarPanel.MetresPerDp, w, h) { SystemPanelContent(w, h) }
            }
            val pose = menu.pose
            if (menu.shown && pose != null) {
                Placed(pose.position, FarMenuMetresPerDp, menu.widthDp, menu.heightDp) { HandMenu(menuCommands, menu.visuals) }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            frame.left?.let { drawSimHand(it, camera) }
            frame.right?.let { drawSimHand(it, camera) }
            val hitPoint = menu.farHit?.point ?: far.hit?.point
            val shown = menu.farRay ?: far.ray
            if (shown != null) drawRay(shown, hitPoint, far.pinching, camera)
        }
        Text(caption, style = XrType.Meta, color = Color(0xFFE6FBFF), modifier = Modifier.align(Alignment.BottomCenter).padding(4.dp))
    }
}

/** The system panel stand-in: a plain grey card with a label, nothing the toolkit can press. */
@Composable
private fun SystemPanelContent(widthDp: Float, heightDp: Float) {
    Box(Modifier.size(widthDp.dp, heightDp.dp).background(Color(0xE0303438), RoundedCornerShape(16.dp)), contentAlignment = Alignment.BottomCenter) {
        Text(stringResource(R.string.far_system_panel), style = XrType.Meta, color = Color(0xFFDDE3EA), modifier = Modifier.padding(10.dp))
    }
}

/** The far panel: three pressable buttons on a glass backplate, at the rectangles the hit test uses. */
@Composable
internal fun FarPanelContent(commands: List<XrCommand>, visuals: List<PressVisual>) {
    val theme = LocalXrTheme.current
    Box(Modifier.size(FarPanel.WidthDp.dp, FarPanel.HeightDp.dp).xrGlass(theme.colors.panel, theme.shapes.panel, theme.colors)) {
        FarPanel.rects.forEachIndexed { i, r ->
            commands.getOrNull(i)?.let { PressableButton(it, visuals.getOrElse(i) { PressVisual.IDLE }, Modifier.offset(r.left.dp, r.top.dp), size = r.width.dp) }
        }
    }
}

private val FarBones: List<List<HandJoint>> = listOf(
    listOf(HandJoint.WRIST, HandJoint.THUMB_METACARPAL, HandJoint.THUMB_PROXIMAL, HandJoint.THUMB_DISTAL, HandJoint.THUMB_TIP),
    listOf(HandJoint.WRIST, HandJoint.INDEX_METACARPAL, HandJoint.INDEX_PROXIMAL, HandJoint.INDEX_INTERMEDIATE, HandJoint.INDEX_DISTAL, HandJoint.INDEX_TIP),
    listOf(HandJoint.WRIST, HandJoint.MIDDLE_METACARPAL, HandJoint.MIDDLE_PROXIMAL, HandJoint.MIDDLE_INTERMEDIATE, HandJoint.MIDDLE_DISTAL, HandJoint.MIDDLE_TIP),
    listOf(HandJoint.WRIST, HandJoint.RING_METACARPAL, HandJoint.RING_PROXIMAL, HandJoint.RING_INTERMEDIATE, HandJoint.RING_DISTAL, HandJoint.RING_TIP),
    listOf(HandJoint.WRIST, HandJoint.LITTLE_METACARPAL, HandJoint.LITTLE_PROXIMAL, HandJoint.LITTLE_INTERMEDIATE, HandJoint.LITTLE_DISTAL, HandJoint.LITTLE_TIP),
)

private fun DrawScope.drawSimHand(hand: HandFrame, camera: FarCamera) {
    if (!hand.tracked) return
    val line = Color(0xCC80E8FF)
    fun at(j: HandJoint): Offset? = hand[j]?.let { camera.project(it.position)?.first }
    for (bone in FarBones) bone.zipWithNext().forEach { (a, b) ->
        val p = at(a); val q = at(b)
        if (p != null && q != null) drawLine(line, p, q, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
    }
    for (j in hand.joints.keys) at(j)?.let { drawCircle(Color(0xFFE6FBFF), radius = 3.dp.toPx(), center = it) }
}

/** The ray from the knuckle to [hit] (or 2 m out), with a cursor ring at the hit that fills while pinching. */
private fun DrawScope.drawRay(ray: Ray3, hit: Vec3?, pinching: Boolean, camera: FarCamera) {
    val start = camera.project(ray.origin)?.first ?: return
    val endWorld = hit ?: ray.at(2f)
    val end = camera.project(endWorld)?.first ?: return
    drawLine(Color(0x99E6FBFF), start, end, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    if (hit != null) {
        if (pinching) drawCircle(Color.White, radius = 5.dp.toPx(), center = end)
        else drawCircle(Color.White, radius = 7.dp.toPx(), center = end, style = Stroke(2.dp.toPx()))
    }
}
