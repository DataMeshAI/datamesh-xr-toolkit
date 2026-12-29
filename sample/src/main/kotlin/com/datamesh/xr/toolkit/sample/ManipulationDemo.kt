// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.input.ArCoreHandSource
import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandRay
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.FingerCurls
import com.datamesh.xr.toolkit.sim.SimHandModel
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.solvers.manipulation.AppBarPlacement
import com.datamesh.xr.toolkit.solvers.manipulation.BoundsControl
import com.datamesh.xr.toolkit.solvers.manipulation.BoundsHandle
import com.datamesh.xr.toolkit.solvers.manipulation.BoundsHandleKind
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationPhase
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationState
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationTransform
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationSmoothing
import com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulator
import com.datamesh.xr.toolkit.solvers.manipulation.OrientedBox
import com.datamesh.xr.toolkit.solvers.manipulation.TransformConstraint
import com.datamesh.xr.toolkit.solvers.manipulation.TransformConstraints
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.XrAppBar
import com.datamesh.xr.toolkit.ui.XrAppBarLayout
import com.datamesh.xr.toolkit.ui.XrCheckbox
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The simulation's step, milliseconds of scene time per tick. */
private const val ManipStepMs = 16L

/** One pass of the auto-play script, milliseconds. */
private const val ManipLoopMs = 18_000L

/** One pass of the far-grab drift script ([ManipulationScene.farDriftM]), milliseconds. */
private const val FarDriftLoopMs = 4_000L

/** The app bar's scale: a card's angular size at arm's reach. */
private val AppBarMetresPerDp = ArPlacement.mmPerDp(0.5f) / 1000f

/** The constraints the Manipulation page can switch on, in the order they run. */
enum class SampleConstraint(val label: Int) {
    /** Moves only across the floor plane: height locked. */
    SLIDE_FLAT(R.string.manip_c_flat),

    /** Turns only about the vertical. */
    UPRIGHT(R.string.manip_c_upright),

    /** Keeps its distance from the eye. */
    KEEP_DISTANCE(R.string.manip_c_distance),

    /** Always faces the eye. */
    FACE_ME(R.string.manip_c_face);

    /** A fresh constraint (the built-in ones keep per-grab state). */
    fun make(): TransformConstraint = when (this) {
        SLIDE_FLAT -> TransformConstraints.moveAxes(x = true, y = false, z = true)
        UPRIGHT -> TransformConstraints.rotationAxes(x = false, y = true, z = false)
        KEEP_DISTANCE -> TransformConstraints.fixedDistance()
        FACE_ME -> TransformConstraints.faceUser()
    }
}

/** One hand's scripted motion: where its pinch point goes, how its wrist turns and how far it pinches. */
private class HandAnim(rest: Vec3) {
    var path: (Float) -> Vec3 = { rest }
    var t0 = 0L
    var durationMs = 1L
    var yawFrom = 0f
    var yawTo = 0f
    var pinchFrom = 0f
    var pinchTo = 0f
    var pinchT0 = 0L
    var at: Vec3 = rest
    var yawDeg = 0f
    var pinch = 0f

    fun step(nowMs: Long) {
        val k = ((nowMs - t0).toFloat() / durationMs).coerceIn(0f, 1f)
        val e = k * k * (3f - 2f * k)
        at = path(e)
        yawDeg = yawFrom + (yawTo - yawFrom) * e
        val p = ((nowMs - pinchT0).toFloat() / 200f).coerceIn(0f, 1f)
        pinch = pinchFrom + (pinchTo - pinchFrom) * p
    }
}

/**
 * A manipulable cube 0.5 m ahead of a simulated head, held by simulated hands: the real [ObjectManipulator] with a
 * [BoundsControl] and an app bar, stepped on scene time. Plain state, so a test can run it to any point.
 */
internal class ManipulationScene {
    val halfExtents = Vec3(0.06f, 0.06f, 0.06f)
    val home = ManipulationTransform(Pose3(Vec3(0f, 1.3f, -0.55f), Quat.axisAngle(Vec3.UP, rad(-15f))), 1f)

    /** Where the cube starts in the far-grab drift check ([farDriftM]): 1.4 m ahead, out of reach. */
    private val farHome = ManipulationTransform(Pose3(Vec3(0.1f, 1.3f, -1.4f), Quat.axisAngle(Vec3.UP, rad(-15f))), 1f)
    val bounds = BoundsControl()
    val manipulator = ObjectManipulator(home, halfExtents).also { it.bounds = bounds }
    private val restRight = Vec3(0.2f, 1.1f, -0.3f)
    private val restLeft = Vec3(-0.2f, 1.1f, -0.3f)
    private val right = HandAnim(restRight)
    private val left = HandAnim(restLeft)

    var state: ManipulationState = manipulator.update(HandsFrame.EMPTY)
        private set
    var frame: HandsFrame = HandsFrame.EMPTY
        private set
    var timeMs = 0L
        private set

    /** Which app-bar button the script is pressing, or -1. */
    var pressing = -1

    /** The constraints switched on; the manipulator gets fresh instances in [SampleConstraint] order. */
    var constraints: Set<SampleConstraint> = emptySet()
        set(value) {
            field = value
            manipulator.transformConstraints = SampleConstraint.entries.filter { it in value }.map { it.make() }
        }

    var adjusting: Boolean
        get() = bounds.visible
        set(v) { bounds.visible = v }

    /**
     * Simulated tracking jitter, metres: each frame moves each hand by up to this much in a random direction (0, the
     * default, for none). With [ObjectManipulator.smoothing] on, the held cube stays steady anyway. adb:
     * `am start -n com.datamesh.xr.toolkit.sample/.MainActivity --ei tab 7 --ef manipJitterMm 3 --ez manipSmooth true`.
     */
    var jitterM = 0f
    private var noiseSeed = 1L
    private var lastHeld: Vec3? = null
    private var motionSq = 0.0
    private var motionN = 0

    /** The root-mean-square step of the held cube per frame since the last call, metres, and starts again; 0 if never held. */
    fun takeHeldMotion(): Float = (if (motionN == 0) 0f else kotlin.math.sqrt(motionSq / motionN).toFloat()).also { motionSq = 0.0; motionN = 0 }

    fun appBarPose(): Pose3 = AppBarPlacement.pose(state.bounds, HeadPose.DEFAULT.position)

    /**
     * The far-grab drift check, or 0 (the default) for the usual script: the cube is 1.4 m ahead and the right hand
     * points at it, its ray just inside the cube's 1.5 degrees of ray padding, and then pinches while the hand drifts
     * this many metres to the left (3 cm turns this ray by a few degrees: the shoulder pivot follows the hand part of the
     * way), so the ray slips off the cube as the fingers close, then drags. adb:
     * `am start -n com.datamesh.xr.toolkit.sample/.MainActivity --ei tab 7 --es mode simulated --ef manipFarDriftM 0.03`
     * (add `--el manipFarGraceMs 0` to see the pinch miss without the far-grab grace). Each pinch start is logged under
     * XrToolkitHands ([PinchStartLog]).
     */
    var farDriftM = 0f
        set(value) {
            field = value
            if (value > 0f) { manipulator.rayPaddingDeg = 1.5f; manipulator.smoothing = ManipulationSmoothing() }
        }
    val pinchLog = PinchStartLog("manipulation-sim")

    /** Where [side]'s pinch point goes for its hand ray to pass through [target] (from rest, wrist unturned). */
    fun aimAt(side: HandSide, target: Vec3): Vec3 {
        val a = HandAnim(if (side == HandSide.RIGHT) restRight else restLeft)
        var p = a.at
        repeat(40) {
            a.at = p
            val ray = HandRay.compute(hand(side, a), HeadPose.DEFAULT) ?: return p
            val toT = target - ray.origin
            val miss = toT - ray.direction * (toT dot ray.direction)
            p += miss * 0.15f
        }
        return p
    }

    fun step() {
        timeMs += ManipStepMs
        right.step(timeMs); left.step(timeMs)
        frame = HandsFrame(jittered(hand(HandSide.LEFT, left)), jittered(hand(HandSide.RIGHT, right)), HeadPose.DEFAULT, timeMs)
        state = manipulator.update(frame)
        if (farDriftM > 0f) pinchLog.update(frame, state, manipulator)
        val p = state.transform.pose.position
        val prev = lastHeld
        if (state.phase != ManipulationPhase.IDLE && prev != null) { val d = p.distanceTo(prev).toDouble(); motionSq += d * d; motionN++ }
        lastHeld = if (state.phase != ManipulationPhase.IDLE) p else null
    }

    /** [hand] moved by up to [jitterM] in a random direction (a repeatable sequence). */
    private fun jittered(hand: HandFrame): HandFrame {
        if (jitterM <= 0f) return hand
        fun next(): Float { noiseSeed = noiseSeed * 6364136223846793005L + 1442695040888963407L; return ((noiseSeed ushr 33).toInt() and 0xFFFF) / 32767.5f - 1f }
        val d = Vec3(next(), next(), next()) * jitterM
        return hand.copy(joints = hand.joints.mapValues { (_, pose) -> pose.copy(position = pose.position + d) })
    }

    /** Back to the start of the script. */
    fun reset() {
        manipulator.release()
        manipulator.transform = if (farDriftM > 0f) farHome else home
        adjusting = false
        pressing = -1
        for ((a, rest) in listOf(right to restRight, left to restLeft)) {
            a.path = { rest }; a.yawFrom = 0f; a.yawTo = 0f; a.pinchFrom = 0f; a.pinchTo = 0f; a.step(timeMs)
        }
    }

    /** Moves [side]'s pinch point to [to] over [ms], turning the wrist to [yawDeg]. */
    fun move(side: HandSide, to: Vec3, ms: Long, yawDeg: Float? = null) {
        val a = anim(side); val from = a.at
        path(side, ms, yawDeg) { k -> from + (to - from) * k }
    }

    /** Moves [side]'s pinch point along [path] (0..1) over [ms]. */
    fun path(side: HandSide, ms: Long, yawDeg: Float? = null, path: (Float) -> Vec3) {
        val a = anim(side)
        a.path = path; a.t0 = timeMs; a.durationMs = ms.coerceAtLeast(1L)
        a.yawFrom = a.yawDeg; a.yawTo = yawDeg ?: a.yawDeg
    }

    fun pinch(side: HandSide, down: Boolean) {
        val a = anim(side)
        a.pinchFrom = a.pinch; a.pinchTo = if (down) 1f else 0f; a.pinchT0 = timeMs
    }

    fun rest(side: HandSide, ms: Long) = move(side, if (side == HandSide.RIGHT) restRight else restLeft, ms, 0f)

    private fun anim(side: HandSide) = if (side == HandSide.RIGHT) right else left

    /** Where [side]'s pinch point is now. */
    fun handAt(side: HandSide): Vec3 = anim(side).at

    private fun hand(side: HandSide, a: HandAnim): HandFrame {
        val curls = FingerCurls.AIMING.copy(pinch = a.pinch)
        // Thumb up, fingers ahead, palm toward the cube; the wrist turns about the vertical.
        val base = Quat.axisAngle(Vec3(0f, 0f, 1f), rad(if (side == HandSide.RIGHT) -90f else 90f))
        val rotation = Quat.axisAngle(Vec3.UP, rad(a.yawDeg)) * base
        val local = SimHandModel.local(side, curls)
        val pinchLocal = (local.getValue(HandJoint.THUMB_TIP).position + local.getValue(HandJoint.INDEX_TIP).position) * 0.5f
        val palm = Pose3(a.at - rotation.rotate(pinchLocal), rotation)
        return HandFrame(side, true, SimHandModel.joints(side, palm, curls))
    }

    companion object {
        fun rad(deg: Float): Float = Math.toRadians(deg.toDouble()).toFloat()
    }
}

/** The handle of [box] the script grabs: the front, upper right corner, or the front right vertical edge. */
private fun ManipulationScene.handle(kind: BoundsHandleKind): BoundsHandle {
    val hs = bounds.handles(state.bounds).filter { it.kind == kind && (kind == BoundsHandleKind.SCALE || it.axis.y > 0.9f) }
    return hs.maxBy { it.position.x + it.position.z + (if (kind == BoundsHandleKind.SCALE) it.position.y else 0f) }
}

/** Where [side]'s hand grips the cube from the side: just outside the face along the cube's local x axis. */
private fun ManipulationScene.sideGrip(side: HandSide): Vec3 {
    val b = state.bounds
    val x = b.pose.right * (b.halfExtents.x + 0.01f)
    return if (side == HandSide.RIGHT) b.centre + x else b.centre - x
}

/** Applies the script at loop time [t] (ms), firing the events between [prev] and [t]. */
private fun ManipulationScene.script(prev: Long, t: Long) {
    fun at(ms: Long) = prev < ms && ms <= t
    if (t < prev || at(0)) reset()
    val r = HandSide.RIGHT; val l = HandSide.LEFT
    // One hand, near: grab, move and turn.
    if (at(100)) move(r, sideGrip(r), 900)
    if (at(1_100)) pinch(r, true)
    if (at(1_400)) move(r, sideGrip(r) + Vec3(-0.08f, 0.07f, 0.05f), 1_800, 35f)
    if (at(3_300)) pinch(r, false)
    if (at(3_500)) rest(r, 800)
    // Adjust: the bounds handles appear.
    if (at(4_300)) pressing = 0
    if (at(4_600)) { pressing = -1; adjusting = true }
    // Drag a corner in: scale down.
    if (at(4_800)) move(r, handle(BoundsHandleKind.SCALE).position, 1_000)
    if (at(5_900)) pinch(r, true)
    if (at(6_200)) { val c = state.bounds.centre; val h = handle(BoundsHandleKind.SCALE).position; move(r, c + (h - c) * 0.75f, 1_400) }
    if (at(7_700)) pinch(r, false)
    // Drag a vertical edge round: turn.
    if (at(8_000)) move(r, handle(BoundsHandleKind.ROTATE).position, 800)
    if (at(8_900)) pinch(r, true)
    if (at(9_200)) {
        val c = state.bounds.centre; val from = handle(BoundsHandleKind.ROTATE).position - c
        path(r, 1_600) { k -> c + Quat.axisAngle(Vec3.UP, ManipulationScene.rad(-50f * k)).rotate(from) }
    }
    if (at(10_900)) pinch(r, false)
    if (at(11_100)) rest(r, 800)
    // Done: the handles go.
    if (at(11_900)) pressing = 0
    if (at(12_200)) { pressing = -1; adjusting = false }
    // Two hands: pull apart to scale up.
    if (at(12_400)) { move(l, sideGrip(l), 1_000); move(r, sideGrip(r), 1_000) }
    if (at(13_500)) { pinch(l, true); pinch(r, true) }
    if (at(13_800)) {
        val b = state.bounds; val out = b.pose.right * 0.035f; val up = Vec3(0f, 0.03f, 0f)
        move(l, sideGrip(l) - out + up, 1_800); move(r, sideGrip(r) + out + up, 1_800)
    }
    if (at(15_700)) { pinch(l, false); pinch(r, false) }
    if (at(16_000)) { rest(l, 1_000); rest(r, 1_000) }
}

/**
 * The far-grab drift script ([ManipulationScene.farDriftM]) at loop time [t]: point at the cube's left edge (in its ray
 * padding), pinch while the hand drifts left so the ray slips off the cube, drag it right, let go.
 */
internal fun ManipulationScene.farDriftScript(prev: Long, t: Long) {
    fun at(ms: Long) = prev < ms && ms <= t
    val r = HandSide.RIGHT
    if (t < prev || at(0)) reset()
    // Just beside the cube's left face, about 0.6 degrees off it at 1.4 m: in the 1.5 degrees of padding.
    fun aim(): Vec3 { val box = state.bounds; return aimAt(r, box.centre - box.pose.right * (box.halfExtents.x + 0.015f)) }
    if (at(100)) move(r, aim(), 700)
    if (at(1_400)) { val a = aim(); pinch(r, true); move(r, a - Vec3(farDriftM, 0f, 0f), 200) }
    if (at(2_000)) move(r, handAt(r) + Vec3(0.04f, 0.02f, 0f), 900)
    if (at(3_200)) pinch(r, false)
    if (at(3_500)) rest(r, 400)
}

/** Runs the auto-play script from its start to [toMs], stepping the scene as the demo does. */
internal fun ManipulationScene.runScript(toMs: Long) {
    var t = 0L
    while (t < toMs) { val n = t + ManipStepMs; script(t, n); step(); t = n }
}

/**
 * Object manipulation without a headset: simulated hands grab a cube near, move and turn it, then the app bar's Adjust
 * shows the bounds handles, a corner is dragged in to scale it down and an edge round to turn it, Done hides them,
 * and two hands pull it apart to scale it up. It plays a loop on its own (for recording); the app bar's buttons work by touch, and stopping
 * auto-play leaves the cube where it is.
 *
 * With [constraintToggles], a row of checkboxes switches manipulation constraints ([TransformConstraints]) on and off.
 *
 * @param startAtMs run the script this far before the first frame (used for screenshots).
 * @param autoPlay whether to start in auto-play.
 * @param constraintToggles whether to show the constraint checkboxes.
 * @param constraints the constraints switched on at the start.
 */
@Composable
fun ManipulationDemo(
    modifier: Modifier = Modifier,
    startAtMs: Long = 0L,
    autoPlay: Boolean = true,
    constraintToggles: Boolean = false,
    constraints: Set<SampleConstraint> = emptySet(),
) {
    val scene = remember {
        ManipulationScene().also {
            it.constraints = constraints
            it.jitterM = SampleFlags.manipJitterMm / 1000f
            if (SampleFlags.manipSmooth) it.manipulator.smoothing = ManipulationSmoothing()
            it.farDriftM = SampleFlags.manipFarDriftM
            SampleFlags.manipFarGraceMs?.let { ms -> it.manipulator.farGrabGraceMs = ms }
            it.reset(); it.runScript(startAtMs)
        }
    }
    var switchedOn by remember { mutableStateOf(constraints) }
    var auto by remember { mutableStateOf(autoPlay) }
    var loopT by remember { mutableStateOf(startAtMs) }
    var tick by remember { mutableIntStateOf(0) }
    var removed by remember { mutableStateOf(false) }

    // Stepped on the main thread's handler (Dispatchers.Main), like the simulator's ticker (startSimHands): real time
    // on a device, the looper's virtual time in the screenshot tests, so a shot shows exactly the moment it asks for.
    LaunchedEffect(scene) {
        withContext(Dispatchers.Main) {
            while (true) {
                delay(ManipStepMs)
                if (auto) {
                    val drift = scene.farDriftM > 0f
                    val next = (loopT + ManipStepMs) % (if (drift) FarDriftLoopMs else ManipLoopMs)
                    if (drift) scene.farDriftScript(loopT, next) else scene.script(loopT, next)
                    if (next < loopT) removed = false
                    loopT = next
                }
                scene.step()
                tick++
                // With simulated jitter, how much the held cube shakes (compare with and without manipSmooth).
                if (scene.jitterM > 0f && tick % 60 == 0) {
                    android.util.Log.i(ArCoreHandSource.TAG, "manipulation jitter: held cube step %.2f mm/frame, smoothing %s".format(
                        java.util.Locale.ROOT, scene.takeHeldMotion() * 1000f, if (scene.manipulator.smoothing != null) "on" else "off"))
                }
            }
        }
    }

    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.manip_intro), style = XrType.Meta, color = XrThemes.Additive.colors.meta)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { auto = !auto; if (auto) { loopT = 0L; removed = false; scene.script(ManipLoopMs, 0L) } }) {
                Text(stringResource(if (auto) R.string.manip_stop else R.string.manip_auto))
            }
            OutlinedButton(onClick = { auto = false; removed = false; scene.reset() }) { Text(stringResource(R.string.manip_reset)) }
        }
        if (constraintToggles) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                for (c in SampleConstraint.entries) {
                    XrCheckbox(stringResource(c.label), c in switchedOn, { on ->
                        switchedOn = if (on) switchedOn + c else switchedOn - c
                        scene.constraints = switchedOn
                    })
                }
            }
        }
        // Reading the tick here recomposes the status and the view every step.
        val frameTick = tick
        val s = scene.state
        Text(stringResource(R.string.manip_status, phaseText(s.phase), s.transform.scale), style = XrType.Body,
            color = XrThemes.Additive.colors.textHi)
        ManipulationViewport(scene, frameTick, removed, onRemove = { auto = false; removed = true },
            Modifier.fillMaxWidth().weight(1f))
    }
}

@Composable
private fun phaseText(phase: ManipulationPhase): String = stringResource(when (phase) {
    ManipulationPhase.IDLE -> R.string.manip_idle
    ManipulationPhase.NEAR -> R.string.manip_near
    ManipulationPhase.FAR -> R.string.manip_far
    ManipulationPhase.TWO_HANDED -> R.string.manip_two
    ManipulationPhase.HANDLE -> R.string.manip_handle
})

/** A perspective view from [HeadPose.DEFAULT], looking down at arm's reach. */
private class ManipCamera(val widthPx: Float, val heightPx: Float) {
    private val focal = minOf(widthPx, heightPx * 1.2f) * 0.85f
    private val head = HeadPose.DEFAULT

    fun depth(world: Vec3): Float = -head.inverseTransformPoint(world).z

    /** Screen position and pixels per metre at [world], or null behind the eye. */
    fun project(world: Vec3): Pair<Offset, Float>? {
        val l = head.inverseTransformPoint(world)
        val depth = -l.z
        if (depth < 0.05f) return null
        return Offset(widthPx / 2 + focal * l.x / depth, heightPx / 2 - focal * (l.y / depth + LookDown)) to focal / depth
    }

    companion object {
        /** Tangent of the view's downward tilt (about 31 degrees). */
        const val LookDown = 0.6f
    }
}

@Composable
private fun ManipulationViewport(scene: ManipulationScene, tick: Int, removed: Boolean, onRemove: () -> Unit, modifier: Modifier) {
    val density = LocalDensity.current.density
    BoxWithConstraints(modifier.background(Color.Black)) {
        val camera = ManipCamera(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        Canvas(Modifier.fillMaxSize()) {
            if (!removed) drawCube(scene, camera, tick)
            scene.frame.left?.let { drawHand(it, camera) }
            scene.frame.right?.let { drawHand(it, camera) }
            // The far-grab drift check draws the toolkit's ray and where it meets the cube.
            if (scene.farDriftM > 0f) drawRays(scene, camera)
        }
        val bar = scene.appBarPose()
        val projected = camera.project(bar.position)
        if (!removed && projected != null) {
            val (centre, pxPerM) = projected
            val count = 2
            val wDp = XrAppBarLayout.widthDp(count)
            val hDp = XrAppBarLayout.heightDp
            val scale = pxPerM * AppBarMetresPerDp / density
            Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
                .offset { IntOffset((centre.x - wDp * density / 2).roundToInt(), (centre.y - hDp * density / 2).roundToInt()) }
                .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin.Center }) {
                XrThemeProvider(XrThemes.Mrtk3Style) {
                    val pressed = PressVisual(PressPhase.PRESSED, 1f, 1f)
                    XrAppBar(
                        adjusting = scene.adjusting,
                        onAdjustingChange = { scene.adjusting = it },
                        adjustLabel = stringResource(R.string.manip_adjust),
                        doneLabel = stringResource(R.string.manip_done),
                        removeLabel = stringResource(R.string.manip_remove),
                        onRemove = onRemove,
                        adjustIcon = Icons.Filled.Edit,
                        doneIcon = Icons.Filled.Check,
                        removeIcon = Icons.Filled.Delete,
                        visuals = List(count) { if (it == scene.pressing) pressed else PressVisual.IDLE },
                    )
                }
            }
        }
        Text(stringResource(R.string.manip_caption), style = XrType.Meta, color = Color(0xFFE6FBFF),
            modifier = Modifier.align(Alignment.BottomCenter).padding(4.dp))
    }
}

/** The box's six faces as corner indices (see [OrientedBox.corners]). */
private val Faces = listOf(
    intArrayOf(0, 1, 3, 2), intArrayOf(4, 5, 7, 6), intArrayOf(0, 1, 5, 4),
    intArrayOf(2, 3, 7, 6), intArrayOf(0, 2, 6, 4), intArrayOf(1, 3, 7, 5),
)

/** The cube (faces back to front), and its handles while adjusting. [tick] only makes the draw block change. */
private fun DrawScope.drawCube(scene: ManipulationScene, camera: ManipCamera, @Suppress("UNUSED_PARAMETER") tick: Int) {
    val s = scene.state
    val box = s.bounds
    val corners = box.corners
    val px = corners.map { camera.project(it)?.first ?: return }
    val accent = when {
        s.phase != ManipulationPhase.IDLE -> Color(0xFFFFC857)
        s.hovered.isNotEmpty() -> Color(0xFF80E8FF)
        else -> Color(0xFFB8C7D6)
    }
    Faces.sortedByDescending { f -> f.sumOf { camera.depth(corners[it]).toDouble() } }.forEach { f ->
        val path = Path().apply { moveTo(px[f[0]].x, px[f[0]].y); for (i in 1..3) lineTo(px[f[i]].x, px[f[i]].y); close() }
        drawPath(path, accent.copy(alpha = 0.14f))
        drawPath(path, accent.copy(alpha = 0.85f), style = Stroke(2.dp.toPx()))
    }
    if (!scene.adjusting) return
    // Bounds: a thin outer box and the handles (squares scale, discs turn).
    for (h in scene.bounds.handles(box)) {
        val (c, _) = camera.project(h.position) ?: continue
        val hot = s.handle?.index == h.index || s.hoveredHandle?.index == h.index
        val colour = if (hot) Color(0xFFFFC857) else Color.White
        val r = (if (hot) 7 else 5).dp.toPx()
        if (h.kind == BoundsHandleKind.SCALE) drawRect(colour, c - Offset(r, r), Size(2 * r, 2 * r))
        else drawCircle(colour, radius = r, center = c)
    }
}

private val HandBones: List<List<HandJoint>> = listOf(
    listOf(HandJoint.WRIST, HandJoint.THUMB_METACARPAL, HandJoint.THUMB_PROXIMAL, HandJoint.THUMB_DISTAL, HandJoint.THUMB_TIP),
    listOf(HandJoint.WRIST, HandJoint.INDEX_METACARPAL, HandJoint.INDEX_PROXIMAL, HandJoint.INDEX_INTERMEDIATE, HandJoint.INDEX_DISTAL, HandJoint.INDEX_TIP),
    listOf(HandJoint.WRIST, HandJoint.MIDDLE_METACARPAL, HandJoint.MIDDLE_PROXIMAL, HandJoint.MIDDLE_INTERMEDIATE, HandJoint.MIDDLE_DISTAL, HandJoint.MIDDLE_TIP),
    listOf(HandJoint.WRIST, HandJoint.RING_METACARPAL, HandJoint.RING_PROXIMAL, HandJoint.RING_INTERMEDIATE, HandJoint.RING_DISTAL, HandJoint.RING_TIP),
    listOf(HandJoint.WRIST, HandJoint.LITTLE_METACARPAL, HandJoint.LITTLE_PROXIMAL, HandJoint.LITTLE_INTERMEDIATE, HandJoint.LITTLE_DISTAL, HandJoint.LITTLE_TIP),
)

private fun DrawScope.drawRays(scene: ManipulationScene, camera: ManipCamera) {
    val s = scene.state
    for ((side, ray) in s.rays) {
        val hit = s.rayHits[side]
        val from = camera.project(ray.origin)?.first ?: continue
        val to = camera.project(hit ?: ray.at(0.6f))?.first ?: continue
        drawLine(Color(0x99FFFFFF), from, to, strokeWidth = 1.5.dp.toPx())
        if (hit != null) drawCircle(Color.White, radius = 5.dp.toPx(), center = to)
    }
}

private fun DrawScope.drawHand(hand: HandFrame, camera: ManipCamera) {
    if (!hand.tracked) return
    val line = Color(0xCC80E8FF)
    fun at(j: HandJoint): Offset? = hand[j]?.let { camera.project(it.position)?.first }
    for (bone in HandBones) bone.zipWithNext().forEach { (a, b) ->
        val p = at(a); val q = at(b)
        if (p != null && q != null) drawLine(line, p, q, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
    }
    for (j in hand.joints.keys) at(j)?.let { drawCircle(Color(0xFFE6FBFF), radius = 2.5.dp.toPx(), center = it) }
}
