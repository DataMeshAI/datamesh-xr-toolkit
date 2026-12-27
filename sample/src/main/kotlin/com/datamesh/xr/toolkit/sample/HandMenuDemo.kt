// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.SimKeyboard
import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.solvers.PanelFrame
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.HandMenu
import kotlin.math.roundToInt

/** The hand menu's real scale: a card's metres per dp at 1 m, times the suggested hand-menu scale. */
private const val MenuMetresPerDp = ArPlacement.MmPerDpAt1m / 1000f * HandMenuEngine.HandMenuScale

/**
 * The hand menu driven end to end by a simulated hand: [SimulatedHandSource] produces hand frames, [HandMenuEngine]
 * recognizes the raised palm, places the menu beside it and runs the poke state machine, and [HandMenu] draws it.
 * The 3D scene is shown through a simple perspective view from a fixed head, so it runs on any phone or emulator;
 * on an Android XR device you would draw the menu in a spatial panel at the engine's pose instead.
 *
 * @param startWithPalmUp raise the left palm and point the right hand on start (used for screenshots).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HandMenuDemo(modifier: Modifier = Modifier, startWithPalmUp: Boolean = false) {
    var clicked by remember { mutableStateOf<String?>(null) }
    val commands = sampleCommands(onRun = { clicked = it })
    val latestCommands by rememberUpdatedState(commands)
    val source = remember { SimulatedHandSource(headPose = { HeadPose.DEFAULT }, clock = SystemClock::uptimeMillis) }
    val engine = remember { HandMenuEngine() }
    var frame by remember { mutableStateOf(HandsFrame.EMPTY) }
    var menu by remember { mutableStateOf(HandMenuEngine.HandMenuState()) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(source) {
        startSimHands(source)
        if (startWithPalmUp) { source.palmUp(HandSide.LEFT); source.pointer(HandSide.RIGHT) }
        source.frames.collect { f ->
            frame = f
            val cmds = latestCommands
            val state = engine.update(f, cmds.size, { cmds[it].enabled }, MenuMetresPerDp)
            menu = state
            state.clicked?.let { cmds.getOrNull(it)?.onClick?.invoke() }
        }
    }
    DisposableEffect(source) { onDispose { source.stop() } }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.hand_intro), style = XrType.Meta, color = XrThemes.Additive.colors.meta)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { source.palmUp(HandSide.LEFT) }) { Text(stringResource(R.string.hand_palm_up)) }
            OutlinedButton(onClick = { source.palmAway(HandSide.LEFT) }) { Text(stringResource(R.string.hand_palm_away)) }
            OutlinedButton(onClick = { source.pointer(HandSide.RIGHT) }) { Text(stringResource(R.string.hand_point)) }
            for (i in 0 until minOf(4, commands.size)) {
                OutlinedButton(enabled = menu.shown, onClick = { pokeButton(source, menu, commands.size, i) }) {
                    Text(stringResource(R.string.hand_poke, i + 1))
                }
            }
            OutlinedButton(onClick = { source.hideAll() }) { Text(stringResource(R.string.hand_hide)) }
        }
        Text(clicked?.let { stringResource(R.string.hand_clicked, it) } ?: stringResource(R.string.hand_none),
            style = XrType.Body, color = XrThemes.Additive.colors.textHi)
        Viewport(frame, menu, commands.size, Modifier.fillMaxWidth().weight(1f)
            .focusRequester(focus).focusable()
            .onKeyEvent { e -> e.type == KeyEventType.KeyDown && SimKeyboard.handle(e.nativeKeyEvent.keyCode, source) }) {
            XrThemeProvider(XrThemes.Mrtk3Style) { HandMenu(commands, menu.visuals) }
        }
    }
}

/** Presses button [index] of the shown menu with the right index finger, along the panel's normal. */
private fun pokeButton(source: SimulatedHandSource, menu: HandMenuEngine.HandMenuState, count: Int, index: Int) {
    val pose = menu.pose ?: return
    val r = HandMenuLayout.buttons(count).getOrNull(index) ?: return
    val centre = PanelFrame.toWorld(r.centerX, r.centerY, pose, menu.widthDp, menu.heightDp, MenuMetresPerDp)
    source.press(HandSide.RIGHT, centre, pose.rotation.rotate(Vec3(0f, 0f, 1f)))
}

/** A perspective view from [HeadPose.DEFAULT], looking slightly down toward the hands. */
private class Camera(val widthPx: Float, val heightPx: Float) {
    private val focal = widthPx * 0.9f
    private val head = HeadPose.DEFAULT

    /** Screen position and pixels-per-metre at [world], or null behind the eye. */
    fun project(world: Vec3): Pair<Offset, Float>? {
        val l = head.inverseTransformPoint(world)
        val depth = -l.z
        if (depth < 0.05f) return null
        val x = widthPx / 2 + focal * l.x / depth
        val y = heightPx / 2 - focal * (l.y / depth + LookDown)
        return Offset(x, y) to focal / depth
    }

    companion object {
        /** Tangent of the view's downward tilt (about 19 degrees). */
        const val LookDown = 0.35f
    }
}

/** The hands and the hand menu seen from [HeadPose.DEFAULT]; also used by [ReplayDemo]. */
@Composable
internal fun Viewport(
    frame: HandsFrame,
    menu: HandMenuEngine.HandMenuState,
    count: Int,
    modifier: Modifier,
    @StringRes captionRes: Int = R.string.hand_caption,
    menuContent: @Composable () -> Unit,
) {
    val density = LocalDensity.current.density
    val caption = stringResource(captionRes)
    BoxWithConstraints(modifier.background(Color.Black)) {
        val camera = Camera(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        Canvas(Modifier.fillMaxSize()) {
            frame.left?.let { drawHand(it, camera) }
            frame.right?.let { drawHand(it, camera) }
        }
        val pose = menu.pose
        if (menu.shown && pose != null && count > 0) {
            camera.project(pose.position)?.let { (centre, pxPerM) ->
                val scale = pxPerM * MenuMetresPerDp / density
                val wPx = menu.widthDp * density; val hPx = menu.heightDp * density
                Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
                    .offset { IntOffset((centre.x - wPx / 2).roundToInt(), (centre.y - hPx / 2).roundToInt()) }
                    .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin.Center }) {
                    menuContent()
                }
            }
        }
        Text(caption, style = XrType.Meta, color = Color(0xFFE6FBFF), modifier = Modifier.align(Alignment.BottomCenter).padding(4.dp))
    }
}

private val Bones: List<List<HandJoint>> = listOf(
    listOf(HandJoint.WRIST, HandJoint.THUMB_METACARPAL, HandJoint.THUMB_PROXIMAL, HandJoint.THUMB_DISTAL, HandJoint.THUMB_TIP),
    listOf(HandJoint.WRIST, HandJoint.INDEX_METACARPAL, HandJoint.INDEX_PROXIMAL, HandJoint.INDEX_INTERMEDIATE, HandJoint.INDEX_DISTAL, HandJoint.INDEX_TIP),
    listOf(HandJoint.WRIST, HandJoint.MIDDLE_METACARPAL, HandJoint.MIDDLE_PROXIMAL, HandJoint.MIDDLE_INTERMEDIATE, HandJoint.MIDDLE_DISTAL, HandJoint.MIDDLE_TIP),
    listOf(HandJoint.WRIST, HandJoint.RING_METACARPAL, HandJoint.RING_PROXIMAL, HandJoint.RING_INTERMEDIATE, HandJoint.RING_DISTAL, HandJoint.RING_TIP),
    listOf(HandJoint.WRIST, HandJoint.LITTLE_METACARPAL, HandJoint.LITTLE_PROXIMAL, HandJoint.LITTLE_INTERMEDIATE, HandJoint.LITTLE_DISTAL, HandJoint.LITTLE_TIP),
)

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHand(hand: HandFrame, camera: Camera) {
    if (!hand.tracked) return
    val line = Color(0xCC80E8FF)
    fun at(j: HandJoint): Offset? = hand[j]?.let { camera.project(it.position)?.first }
    for (bone in Bones) bone.zipWithNext().forEach { (a, b) ->
        val p = at(a); val q = at(b)
        if (p != null && q != null) drawLine(line, p, q, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
    }
    for (j in hand.joints.keys) at(j)?.let { drawCircle(Color(0xFFE6FBFF), radius = 3.dp.toPx(), center = it) }
    at(HandJoint.INDEX_TIP)?.let { drawCircle(Color.White, radius = 8.dp.toPx(), center = it, style = Stroke(2.dp.toPx())) }
}
