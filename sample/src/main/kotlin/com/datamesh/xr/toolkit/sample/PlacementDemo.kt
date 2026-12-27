// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.anchors.AnchorTracking
import com.datamesh.xr.toolkit.anchors.InMemoryWorldAnchors
import com.datamesh.xr.toolkit.anchors.SimPlane
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.CardPlacement
import com.datamesh.xr.toolkit.solvers.NearMenuPlacement
import com.datamesh.xr.toolkit.solvers.TapToPlace
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.NearMenu
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The simulation's step, milliseconds of scene time per tick. */
private const val StepMs = 16L

/** One pass of the auto-play script, milliseconds. */
private const val LoopMs = 20_000L

/**
 * A room with no XR session: a simulated head, a near menu ([NearMenuPlacement]) and tap to place ([TapToPlace]) on
 * [InMemoryWorldAnchors] with a floor, a table and a wall. Plain state, stepped on scene time.
 */
internal class PlacementScene {
    val table = SimPlane(Vec3(0.9f, 0.75f, -1.6f), Vec3.UP, halfExtentM = 0.4f)
    val wallZ = -3.5f
    val anchors = InMemoryWorldAnchors(listOf(SimPlane(Vec3.ZERO, Vec3.UP), table, SimPlane(Vec3(0f, 0f, wallZ), Vec3(0f, 0f, 1f))))
    val menu = NearMenuPlacement()
    val tap = TapToPlace(anchors)

    var headX = 0f
    var headZ = 0f
    var headYawDeg = 0f

    /** The placement ray's turn from the heading, degrees. */
    var aimYawDeg = 0f

    /** How far ahead (horizontally) the placement ray meets the floor when nothing is in the way, metres. */
    var aimDistanceM = 1.5f

    var timeMs = 0L
        private set

    fun head(): Pose3 = Pose3(Vec3(headX, 1.6f, headZ), Quat.axisAngle(Vec3.UP, CardPlacement.rad(headYawDeg)))

    fun ray(): Ray3 {
        val a = CardPlacement.rad(headYawDeg + aimYawDeg)
        val eye = Vec3(headX, 1.6f, headZ)
        return Ray3.of(eye, Vec3(headX - sin(a) * aimDistanceM, 0f, headZ - cos(a) * aimDistanceM) - eye)
    }

    fun step() {
        timeMs += StepMs
        menu.update(head(), timeMs)
        if (tap.phase == TapToPlace.Phase.PLACING) tap.aim(ray())
        tap.update(timeMs)
    }

    /** Pauses or resumes tracking of the placed content's anchor. */
    fun setTrackingLost(lost: Boolean) {
        val a = anchors.anchors.lastOrNull() ?: return
        anchors.setTracking(a, if (lost) AnchorTracking.PAUSED else AnchorTracking.TRACKING)
    }

    /** Back to the start of the script. */
    fun reset() {
        tap.clear()
        headX = 0f; headZ = 0f; headYawDeg = 0f; aimYawDeg = 0f; aimDistanceM = 1.5f
        menu.setPinned(false)
        menu.follow.snap(head(), timeMs)
    }
}

/** A head keyframe of the script: at [t] ms the head is at ([x], [z]) turned [yaw] degrees (left positive). */
private class Key(val t: Long, val x: Float, val z: Float, val yaw: Float)

/** The script's head path: turn within the cone, turn out of it, walk away, walk around. */
private val HeadKeys = listOf(
    Key(0, 0f, 0f, 0f), Key(1_500, 0f, 0f, 20f), Key(2_200, 0f, 0f, 20f), Key(3_200, 0f, 0f, 65f), Key(4_500, 0f, 0f, 65f),
    Key(7_500, 1.0f, 0.9f, 10f), Key(9_500, 1.0f, 0.9f, 10f), Key(12_500, 1.0f, 0.9f, 10f),
    Key(14_500, -0.9f, 0.6f, -40f), Key(16_000, -0.9f, -0.6f, -80f), Key(20_000, -0.9f, -0.6f, -80f),
)

/** Applies the script at loop time [t] (ms), firing the events between [prev] and [t]. */
private fun PlacementScene.script(prev: Long, t: Long) {
    fun at(ms: Long) = prev < ms && ms <= t
    if (t < prev || at(0)) reset()
    val i = HeadKeys.indexOfLast { it.t <= t }.coerceAtLeast(0)
    val a = HeadKeys[i]; val b = HeadKeys.getOrElse(i + 1) { a }
    val k = if (b.t > a.t) (t - a.t).toFloat() / (b.t - a.t) else 0f
    headX = a.x + (b.x - a.x) * k; headZ = a.z + (b.z - a.z) * k; headYawDeg = a.yaw + (b.yaw - a.yaw) * k
    if (at(4_600)) menu.setPinned(true)
    if (at(8_400)) menu.setPinned(false)
    if (at(9_600)) tap.start()
    if (t in 9_600..12_400) {
        val s = (t - 9_600) / 2_800f
        aimYawDeg = -35f + 30f * s
        aimDistanceM = 1.2f + 1.4f * s
    }
    if (at(12_500)) tap.confirm(timeMs)
    if (at(16_500)) setTrackingLost(true)
    if (at(17_800)) setTrackingLost(false)
}

/** Runs the auto-play script from its start to [toMs], stepping the scene as the demo does. */
internal fun PlacementScene.runScript(toMs: Long) {
    var t = 0L
    while (t < toMs) { val n = t + StepMs; script(t, n); step(); t = n }
}

/**
 * Placement without a headset: a top-down view of a room with a simulated head (its view cone drawn), a near menu that
 * follows lazily and can be pinned, and tap to place (a ray previews on the floor, table or wall; confirm anchors it).
 * It auto-plays a loop for hands-free recording; any button switches to manual control. The real [NearMenu] is drawn
 * in the corner; its pin switch works too.
 *
 * @param startAtMs run the script this far before the first frame (used for screenshots).
 * @param autoPlay whether to start in auto-play.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlacementDemo(modifier: Modifier = Modifier, startAtMs: Long = 0L, autoPlay: Boolean = true) {
    val scene = remember {
        PlacementScene().also { it.reset(); it.runScript(startAtMs) }
    }
    var auto by remember { mutableStateOf(autoPlay) }
    var loopT by remember { mutableStateOf(startAtMs) }
    var frame by remember { mutableIntStateOf(0) }
    var lost by remember { mutableStateOf(false) }

    // Stepped on the main thread's handler (Dispatchers.Main), like the simulator's ticker (startSimHands): real time
    // on a device, the looper's virtual time in the screenshot tests, so a shot shows exactly the moment it asks for.
    LaunchedEffect(scene) {
        withContext(Dispatchers.Main) {
            while (true) {
                delay(StepMs)
                if (auto) {
                    val next = (loopT + StepMs) % LoopMs
                    scene.script(loopT, next)
                    loopT = next
                }
                scene.step()
                frame++
            }
        }
    }

    fun manual(action: PlacementScene.() -> Unit) { auto = false; scene.action() }
    val pinned = scene.menu.pinned
    val pinnedText = stringResource(R.string.placement_pinned)
    val followingText = stringResource(R.string.placement_following)
    val texts = StatusText(pinnedText, followingText, stringResource(R.string.placement_idle),
        stringResource(R.string.placement_placing), stringResource(R.string.placement_anchored),
        stringResource(R.string.placement_lost), stringResource(R.string.placement_status))

    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.placement_intro), style = XrType.Meta, color = XrThemes.Additive.colors.meta)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { auto = !auto; if (auto) { loopT = 0L; scene.script(LoopMs, 0L) } }) {
                Text(stringResource(if (auto) R.string.placement_stop else R.string.placement_auto))
            }
            OutlinedButton(onClick = { manual { headYawDeg += 30f } }) { Text(stringResource(R.string.placement_turn_left)) }
            OutlinedButton(onClick = { manual { headYawDeg -= 30f } }) { Text(stringResource(R.string.placement_turn_right)) }
            OutlinedButton(onClick = {
                manual { val a = CardPlacement.rad(headYawDeg); headX += sin(a) * 0.5f; headZ += cos(a) * 0.5f }
            }) { Text(stringResource(R.string.placement_step_back)) }
            OutlinedButton(onClick = { manual { menu.togglePin() } }) {
                Text(stringResource(if (pinned) R.string.placement_unpin else R.string.placement_pin))
            }
            OutlinedButton(onClick = { manual { tap.start(); aimYawDeg = 0f } }) { Text(stringResource(R.string.placement_place)) }
            OutlinedButton(onClick = { manual { aimYawDeg += 15f } }) { Text(stringResource(R.string.placement_aim_left)) }
            OutlinedButton(onClick = { manual { aimYawDeg -= 15f } }) { Text(stringResource(R.string.placement_aim_right)) }
            OutlinedButton(onClick = { manual { tap.confirm(timeMs) } }) { Text(stringResource(R.string.placement_confirm)) }
            OutlinedButton(onClick = { manual { tap.cancel() } }) { Text(stringResource(R.string.placement_cancel)) }
            OutlinedButton(onClick = { manual { lost = !lost; setTrackingLost(lost) } }) {
                Text(stringResource(R.string.placement_lose_tracking))
            }
        }
        // The scene is plain state: reading the frame counter here recomposes the status and redraws the view each tick.
        val tick = frame
        Text(status(scene, texts), style = XrType.Body, color = XrThemes.Additive.colors.textHi)
        Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black)) {
            Canvas(Modifier.fillMaxSize()) { drawRoom(scene, tick) }
            Box(Modifier.align(Alignment.TopEnd).wrapContentSize(Alignment.TopEnd, unbounded = true)
                .graphicsLayer { scaleX = 0.6f; scaleY = 0.6f; transformOrigin = TransformOrigin(1f, 0f) }) {
                XrThemeProvider(XrThemes.Mrtk3Style) {
                    NearMenu(sampleCommands().take(4), emptyList(), pinned = pinned,
                        onPinnedChange = { v -> manual { menu.setPinned(v) } },
                        pinLabel = stringResource(R.string.placement_pin_label), pinnedState = pinnedText, followingState = followingText)
                }
            }
            Text(stringResource(R.string.placement_caption), style = XrType.Meta, color = Color(0xFFE6FBFF),
                modifier = Modifier.align(Alignment.BottomCenter).padding(4.dp))
        }
    }
}

/** The status line's texts, resolved once per composition. */
private class StatusText(val pinned: String, val following: String, val idle: String, val placing: String,
    val anchored: String, val lost: String, val format: String)

private fun status(scene: PlacementScene, t: StatusText): String {
    val menu = if (scene.menu.pinned) t.pinned else t.following
    val place = when (scene.tap.phase) {
        TapToPlace.Phase.IDLE -> t.idle
        TapToPlace.Phase.PLACING -> t.placing
        TapToPlace.Phase.PLACED -> if (scene.tap.tracking == AnchorTracking.TRACKING) t.anchored else t.lost
    }
    return String.format(t.format, menu, place)
}

/**
 * World x from -2.5 to 2.5 m and z from -4 to 1.5 m, seen from above (-Z up the screen). [frame] is unused; passing it
 * makes the draw block change, so the view redraws every tick.
 */
private fun DrawScope.drawRoom(scene: PlacementScene, @Suppress("UNUSED_PARAMETER") frame: Int) {
    val s = minOf(size.width / 5f, size.height / 5.5f)
    val ox = size.width / 2
    val oy = (size.height - 5.5f * s) / 2 + 4f * s
    fun px(x: Float, z: Float) = Offset(ox + x * s, oy + z * s)
    fun px(v: Vec3) = px(v.x, v.z)

    val grid = Color(0x22FFFFFF)
    var g = -2.5f
    while (g <= 2.5f) { drawLine(grid, px(g, -4f), px(g, 1.5f)); g += 0.5f }
    g = -4f
    while (g <= 1.5f) { drawLine(grid, px(-2.5f, g), px(2.5f, g)); g += 0.5f }
    // Wall and table.
    drawLine(Color(0xFF8899AA), px(-2.5f, scene.wallZ), px(2.5f, scene.wallZ), strokeWidth = 4.dp.toPx())
    val t = scene.table
    drawRect(Color(0x335C6B7A), px(t.centre.x - t.halfExtentM, t.centre.z - t.halfExtentM), Size(2 * t.halfExtentM * s, 2 * t.halfExtentM * s))

    // Head: view cone (the follow's yaw limits), heading.
    val head = scene.head()
    val eye = px(head.position)
    val cone = scene.menu.follow.config.maxYawDeg
    for (d in listOf(-cone, cone)) {
        val a = CardPlacement.rad(scene.headYawDeg + d)
        drawLine(Color(0x5580E8FF), eye, px(head.position.x - sin(a) * 1.2f, head.position.z - cos(a) * 1.2f), strokeWidth = 1.5.dp.toPx())
    }
    drawCircle(Color(0xFFE6FBFF), radius = 9.dp.toPx(), center = eye)
    drawLine(Color(0xFFE6FBFF), eye, px(head.transformPoint(Vec3(0f, 0f, -0.3f))), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)

    // Near menu: a short bar across its face; amber when pinned.
    scene.menu.pose?.let { m ->
        val colour = if (scene.menu.pinned) Color(0xFFFFC857) else Color(0xFF80E8FF)
        drawLine(colour, px(m.transformPoint(Vec3(-0.12f, 0f, 0f))), px(m.transformPoint(Vec3(0.12f, 0f, 0f))),
            strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
        if (scene.menu.pinned) drawCircle(colour, radius = 4.dp.toPx(), center = px(m.transformPoint(Vec3(0f, 0f, -0.06f))))
    }

    // Tap to place: the ray and the preview while placing; the anchored content after.
    val tap = scene.tap
    val pose = tap.pose
    if (tap.phase == TapToPlace.Phase.PLACING && pose != null) {
        drawLine(Color(0xAAFFFFFF), eye, px(pose.position), strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        drawContent(pose, Color(0xFFFFFFFF), Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))), ::px)
    } else if (tap.phase == TapToPlace.Phase.PLACED && pose != null) {
        val ok = tap.tracking == AnchorTracking.TRACKING
        drawContent(pose, if (ok) Color(0xFF7CF29A) else Color(0xFF888888), null, ::px)
        val c = px(pose.position)
        val r = 5.dp.toPx()
        drawLine(Color.Black, c - Offset(r, 0f), c + Offset(r, 0f), strokeWidth = 2.dp.toPx())
        drawLine(Color.Black, c - Offset(0f, r), c + Offset(0f, r), strokeWidth = 2.dp.toPx())
    }
}

/** Placed content: a 0.3 m square at [pose], seen from above (its outline when [stroke] is set). */
private fun DrawScope.drawContent(pose: Pose3, colour: Color, stroke: Stroke?, px: (Vec3) -> Offset) {
    val h = 0.15f
    val corners = listOf(Vec3(-h, 0f, -h), Vec3(h, 0f, -h), Vec3(h, 0f, h), Vec3(-h, 0f, h)).map { px(pose.transformPoint(it)) }
    val path = Path().apply {
        moveTo(corners[0].x, corners[0].y); corners.drop(1).forEach { lineTo(it.x, it.y) }; close()
    }
    if (stroke != null) drawPath(path, colour, style = stroke) else drawPath(path, colour.copy(alpha = 0.85f))
}
