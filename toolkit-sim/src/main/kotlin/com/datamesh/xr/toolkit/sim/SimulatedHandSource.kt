// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sim

import com.datamesh.xr.toolkit.input.HandAvailability
import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandRay
import com.datamesh.xr.toolkit.input.HandRayConfig
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.input.recording.HandRecording
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Tuning for [SimulatedHandSource]. Hand placements are in the HEAD frame (x right, y up, -z ahead, metres from the eye).
 *
 * @property animationMs default time for a hand to move to a new pose.
 * @property tickMs re-emit period (about 30 Hz) while started.
 * @property palmAhead how far ahead of the eye the palm-up hand is.
 * @property palmBelow how far below the eye.
 * @property palmSide how far to its own side (left hand to the left).
 * @property pointerAt where [SimulatedHandSource.pointer] puts the index tip (right hand; mirrored for the left).
 * @property shoulder the point a pointing hand aims from (right hand; mirrored for the left), so it looks like an arm.
 * @property aimAt where [SimulatedHandSource.aim] points the ray (head frame, right hand; mirrored for the left).
 * @property aimReachM how far from [HandRay]'s shoulder pivot an aiming hand's knuckle is, metres (at most half of
 *   the way to the aimed point, so the hand stays out of poke range of near targets).
 * @property pinchMs how long the thumb takes to close or open for [SimulatedHandSource.pinch].
 * @property ray the hand-ray estimate [SimulatedHandSource.aimAt] solves against; use the same one as your far pointer.
 */
public data class SimHandConfig(
    val animationMs: Long = 250L,
    val tickMs: Long = 33L,
    val palmAhead: Float = 0.35f,
    val palmBelow: Float = 0.15f,
    val palmSide: Float = 0.10f,
    val pointerAt: Vec3 = Vec3(0.05f, -0.12f, -0.30f),
    val shoulder: Vec3 = Vec3(0.18f, -0.35f, 0.05f),
    val aimAt: Vec3 = Vec3(0.1f, -0.15f, -1.5f),
    val aimReachM: Float = 0.40f,
    val pinchMs: Long = 100L,
    val ray: HandRayConfig = HandRayConfig(),
)

/**
 * Simulated hands for developing on the emulator and for tests (the concept of MRTK3's input simulation). Intended
 * for debug builds: depend on toolkit-sim with debugImplementation and decide in your app when to use it. Android XR's
 * emulator cannot produce gestures such as palm up or a fingertip poke; this source can. Hands are posed in the head frame and turned into ActivitySpace with
 * [headPose] each frame (fallback [HeadPose.DEFAULT]), so they stay in view wherever the emulator's head points; a
 * point given in ActivitySpace ([pointerAt], [pokeTo], [press]) is taken into the head frame at the time of the call.
 *
 * Every control is thread-safe, emits a frame at once, and moves the hand smoothly (positions lerped, rotations
 * nlerped, eased) over [SimHandConfig.animationMs] unless it says otherwise. While started, a frame is re-emitted every
 * [SimHandConfig.tickMs] with a fresh time (hands shown or not), so time-based recognizers (palm-up dwell and grace)
 * and head motion keep working.
 *
 * @param headPose the current head pose (ActivitySpace), or null to use [HeadPose.DEFAULT].
 * @param config placement and timing.
 * @param clock milliseconds, monotonic (pass `SystemClock::uptimeMillis` in an app; tests pass virtual time).
 */
public class SimulatedHandSource(
    private val headPose: () -> Pose3? = { null },
    private val config: SimHandConfig = SimHandConfig(),
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) : HandSource {
    /** What a simulated hand is doing (for toggles). */
    public enum class Gesture {
        /** Not shown (untracked). */
        HIDDEN,

        /** Open, palm toward the eye. */
        PALM_UP,

        /** Open, palm turned away from the eye. */
        PALM_AWAY,

        /** Index straight, the rest curled. */
        POINTING,

        /** Aiming a far ray ([HandRay] passes through the aimed point), pinching or not. */
        AIMING,
    }

    private class Key(val pose: SimPose, val durationMs: Long)
    private data class SimPose(val palm: Pose3, val curls: FingerCurls) {
        fun lerp(o: SimPose, t: Float) = SimPose(Pose3(palm.position + (o.palm.position - palm.position) * t, nlerp(palm.rotation, o.palm.rotation, t)), curls.lerp(o.curls, t))
    }

    private inner class SimHand(val side: HandSide) {
        var gesture = Gesture.HIDDEN
        var shown = false
        var from: SimPose? = null
        var startMs = 0L
        val keys = ArrayDeque<Key>()

        /** The pose now; drops finished keyframes. */
        fun pose(now: Long): SimPose? {
            var start = from ?: return null
            while (keys.isNotEmpty()) {
                val k = keys.first()
                val t = if (k.durationMs <= 0) 1f else ((now - startMs).toFloat() / k.durationMs).coerceIn(0f, 1f)
                if (t < 1f) return start.lerp(k.pose, t * t * (3 - 2 * t))
                keys.removeFirst(); start = k.pose; from = start; startMs += k.durationMs.coerceAtLeast(0)
            }
            return start
        }

        /** The pose the hand is heading for (the last keyframe), or where it is. */
        fun target(now: Long): SimPose? = keys.lastOrNull()?.pose ?: pose(now)

        fun moveTo(pose: SimPose, durationMs: Long, now: Long) = moveThrough(listOf(Key(pose, durationMs)), now)

        fun moveThrough(path: List<Key>, now: Long) {
            val current = if (shown) pose(now) else null
            keys.clear()
            if (current == null) { from = path.first().pose; startMs = now; keys.addAll(path.drop(1)) }
            else { from = current; startMs = now; keys.addAll(path) }
            shown = true
        }
    }

    private val lock = Any()
    private val hands = mapOf(HandSide.LEFT to SimHand(HandSide.LEFT), HandSide.RIGHT to SimHand(HandSide.RIGHT))
    private val _frames = MutableStateFlow(HandsFrame.EMPTY)
    private val _availability = MutableStateFlow(HandAvailability.OFF)
    private var ticker: Job? = null
    private var playback: Playback? = null

    private class Playback(val recording: HandRecording, val loop: Boolean, val speed: Float, val startMs: Long)

    override val frames: StateFlow<HandsFrame> = _frames.asStateFlow()
    override val availability: StateFlow<HandAvailability> = _availability.asStateFlow()

    override fun start(scope: CoroutineScope) {
        synchronized(lock) {
            if (ticker?.isActive == true) return
            _availability.value = HandAvailability.RUNNING
            emitLocked()
            ticker = scope.launch {
                while (isActive) {
                    delay(config.tickMs)
                    synchronized(lock) { emitLocked() }
                }
            }
        }
    }

    override fun stop() {
        synchronized(lock) { ticker?.cancel(); ticker = null; _availability.value = HandAvailability.OFF }
    }

    /** What [side]'s hand is doing. */
    public fun gesture(side: HandSide): Gesture = synchronized(lock) { hand(side).gesture }

    /** [side]'s hand open, palm toward the eye, ahead, below and to its side of the eye ([SimHandConfig]). */
    public fun palmUp(side: HandSide): Unit = control(side, Gesture.PALM_UP) { now -> moveTo(palmPose(side, facing = true), config.animationMs, now) }

    /** [side]'s hand in the palm-up place, turned so the palm faces away from the eye. */
    public fun palmAway(side: HandSide): Unit = control(side, Gesture.PALM_AWAY) { now -> moveTo(palmPose(side, facing = false), config.animationMs, now) }

    /** [side]'s hand untracked. */
    public fun hide(side: HandSide): Unit = control(side, Gesture.HIDDEN) { shown = false; keys.clear() }

    /** Both hands untracked. */
    public fun hideAll() { hide(HandSide.LEFT); hide(HandSide.RIGHT) }

    /** [side]'s hand pointing, its index tip at [SimHandConfig.pointerAt] (head frame). */
    public fun pointer(side: HandSide): Unit = control(side, Gesture.POINTING) { now ->
        moveTo(pointingPose(side, mirror(side, config.pointerAt), null), config.animationMs, now)
    }

    /** [side]'s hand pointing (index straight, the rest curled) with its INDEX_TIP at [worldPoint] (ActivitySpace). */
    public fun pointerAt(side: HandSide, worldPoint: Vec3): Unit = control(side, Gesture.POINTING) { now ->
        moveTo(pointingPose(side, HeadPose.toHead(head(), worldPoint), null), config.animationMs, now)
    }

    /** Moves [side]'s index tip smoothly to [worldPoint] over [durationMs], keeping the hand's angle if it already points. */
    public fun pokeTo(side: HandSide, worldPoint: Vec3, durationMs: Long = config.animationMs): Unit = control(side, Gesture.POINTING) { now ->
        moveTo(pointingPose(side, HeadPose.toHead(head(), worldPoint), keepRotationOf(this, now)), durationMs, now)
    }

    /**
     * A full press with [side]'s index: to [approachM] in front of [surfacePoint] (ActivitySpace, on a button's face),
     * in to [depthM] behind it, and back out, along the face's [normal] (unit, pointing out toward the user), taking
     * [durationMs] in all. For "poke_button": your app finds the button's centre and its panel's normal.
     */
    public fun press(side: HandSide, surfacePoint: Vec3, normal: Vec3, depthM: Float = 0.015f, approachM: Float = 0.03f, durationMs: Long = 900L): Unit =
        control(side, Gesture.POINTING) { now ->
            val head = head()
            val n = normal.normalized()
            val front = HeadPose.toHead(head, surfacePoint + n * approachM)
            val inside = HeadPose.toHead(head, surfacePoint - n * depthM)
            val keep = keepRotationOf(this, now)
            val a = pointingPose(side, front, keep)
            val b = pointingPose(side, inside, a.palm.rotation)
            moveThrough(listOf(Key(a, durationMs * 4 / 10), Key(b, durationMs * 3 / 10), Key(a, durationMs * 3 / 10)), now)
        }

    /** [side]'s hand aiming its ray at [SimHandConfig.aimAt] (head frame), keeping its pinch. */
    public fun aim(side: HandSide): Unit = aimAt(side, head().transformPoint(mirror(side, config.aimAt)))

    /**
     * [side]'s hand aiming so that its [HandRay] (with [SimHandConfig.ray]) passes through [worldPoint] (ActivitySpace),
     * moving over [durationMs]. The hand keeps its pinch state; the ray is exact once the move ends and the head stays put.
     */
    public fun aimAt(side: HandSide, worldPoint: Vec3, durationMs: Long = config.animationMs): Unit = control(side, Gesture.AIMING) { now ->
        val pinched = if (shown && gesture == Gesture.AIMING) target(now)?.curls?.pinch ?: 0f else 0f
        moveTo(aimingPose(side, worldPoint, pinched), durationMs, now)
    }

    /**
     * [side]'s thumb closing on the index tip ([down] true: a pinch) or opening, over [SimHandConfig.pinchMs]. A hand
     * that is not aiming first aims at [SimHandConfig.aimAt].
     */
    public fun pinch(side: HandSide, down: Boolean): Unit = control(side, Gesture.AIMING) { now ->
        val base = if (shown && gesture == Gesture.AIMING) target(now)
        else aimingPose(side, head().transformPoint(mirror(side, config.aimAt)), 0f)
        moveTo(base!!.copy(curls = if (down) FingerCurls.PINCHING else FingerCurls.AIMING), config.pinchMs, now)
    }

    /** Whether [side]'s hand is pinching or heading for a pinch. */
    public fun pinching(side: HandSide): Boolean = synchronized(lock) {
        val h = hand(side)
        h.shown && h.gesture == Gesture.AIMING && (h.target(clock())?.curls?.pinch ?: 0f) > 0.5f
    }

    /** Moves [side]'s hand by ([dx], [dy], [dz]) metres in the head frame (keyboard control); shows it pointing if hidden. */
    public fun nudge(side: HandSide, dx: Float, dy: Float, dz: Float): Unit = synchronized(lock) {
        playback = null
        val h = hand(side); val now = clock()
        if (!h.shown) { h.gesture = Gesture.POINTING; h.moveTo(pointingPose(side, mirror(side, config.pointerAt), null), 0, now) }
        val t = h.target(now)!!
        // Short moves so held keys feel direct.
        h.moveTo(t.copy(palm = t.palm.copy(position = t.palm.position + Vec3(dx, dy, dz))), config.animationMs / 3, now)
        emitLocked()
    }

    /**
     * Plays [recording] instead of the posed hands, from its first frame, on this source's clock: every emitted frame
     * is the recording's frame at the elapsed time times [speed] ([HandRecording.frameAt]) with the current time, and
     * the recorded head pose when it has one. Without [loop] the posed hands come back after the last frame. Any hand
     * control ([palmUp], [press], [nudge], ...) or [stopPlayback] ends the playback.
     */
    public fun play(recording: HandRecording, loop: Boolean = false, speed: Float = 1f): Unit = synchronized(lock) {
        require(speed > 0f && speed.isFinite()) { "speed must be above 0" }
        playback = Playback(recording, loop, speed, clock())
        emitLocked()
    }

    /** Ends a [play] playback; the posed hands come back. */
    public fun stopPlayback(): Unit = synchronized(lock) { playback = null; emitLocked() }

    /** Whether a [play] playback is running. */
    public val playing: Boolean get() = synchronized(lock) { playbackFrame(clock()) != null }

    /** Re-emits the current frame (the ticker does this; also handy in tests). */
    public fun tick(): Unit = synchronized(lock) { emitLocked() }

    private fun control(side: HandSide, gesture: Gesture, block: SimHand.(Long) -> Unit) = synchronized(lock) {
        playback = null
        val h = hand(side)
        h.block(clock())
        h.gesture = gesture
        emitLocked()
    }

    private fun hand(side: HandSide) = hands.getValue(side)
    private fun head(): Pose3 = headPose() ?: HeadPose.DEFAULT
    private fun mirror(side: HandSide, v: Vec3) = if (side == HandSide.LEFT) Vec3(-v.x, v.y, v.z) else v

    private fun keepRotationOf(h: SimHand, now: Long): Quat? =
        if (h.shown && h.gesture == Gesture.POINTING) h.target(now)?.palm?.rotation else null

    private fun palmPose(side: HandSide, facing: Boolean): SimPose {
        val sign = if (side == HandSide.LEFT) -1f else 1f
        val at = Vec3(sign * config.palmSide, -config.palmBelow, -config.palmAhead)
        val toEye = (-at).normalized()
        val fingers = (Vec3.UP - toEye * (Vec3.UP dot toEye)).normalized()
        // +Y of the palm is the back of the hand: away from the eye when the palm faces it.
        return SimPose(Pose3(at, Quat.lookRotation(fingers, if (facing) -toEye else toEye)), FingerCurls.OPEN)
    }

    /** A pointing hand with its index tip at [tip] (head frame), aimed from the shoulder unless [rotation] is given. */
    private fun pointingPose(side: HandSide, tip: Vec3, rotation: Quat?): SimPose {
        val r = rotation ?: Quat.lookRotation((tip - mirror(side, config.shoulder)).normalized(), Vec3.UP)
        val localTip = SimHandModel.local(side, FingerCurls.POINTING).getValue(HandJoint.INDEX_TIP).position
        return SimPose(Pose3(tip - r.rotate(localTip), r), FingerCurls.POINTING)
    }

    /**
     * An aiming hand (head frame) whose knuckle lies on the line from [HandRay]'s pivot to [worldPoint]. The pivot
     * depends on where the knuckle is, so iterate to the fixed point.
     */
    private fun aimingPose(side: HandSide, worldPoint: Vec3, pinch: Float): SimPose {
        val head = head()
        val knuckleInPalm = SimHandModel.joints(side, Pose3(), FingerCurls.AIMING).getValue(HandJoint.INDEX_PROXIMAL).position
        var knuckle = head.transformPoint(mirror(side, Vec3(0.15f, -0.25f, -0.45f)))
        var dir = Vec3.FORWARD
        repeat(12) {
            val pivot = HandRay.pivot(knuckle, head, side, config.ray)
            val toPoint = worldPoint - pivot
            dir = toPoint.normalized().takeIf { it != Vec3.ZERO } ?: head.forward
            knuckle = pivot + dir * minOf(config.aimReachM, toPoint.length * 0.5f)
        }
        // Fingers along the ray, back of the hand up (palm down): the palm never faces the eye, so the ray shows.
        val headDir = head.rotation.inverse().rotate(dir)
        val r = Quat.lookRotation(headDir, Vec3.UP)
        val k = head.inverseTransformPoint(knuckle)
        return SimPose(Pose3(k - r.rotate(knuckleInPalm), r), FingerCurls.AIMING.copy(pinch = pinch))
    }

    /** The playback's frame at [now], or null (ending the playback) when there is none or it is over. */
    private fun playbackFrame(now: Long): HandsFrame? {
        val p = playback ?: return null
        val elapsed = ((now - p.startMs) * p.speed.toDouble()).toLong()
        if (!p.loop && elapsed > p.recording.durationMs || p.recording.frames.isEmpty()) { playback = null; return null }
        return p.recording.frameAt(elapsed, p.loop)
    }

    private fun emitLocked() {
        val now = clock()
        playbackFrame(now)?.let { f -> _frames.value = f.copy(head = f.head ?: head(), timeMs = now); return }
        val head = head()
        fun frame(side: HandSide): HandFrame {
            val h = hand(side)
            val pose = if (h.shown) h.pose(now) else null
            return if (pose == null) HandFrame(side, false, emptyMap())
            else HandFrame(side, true, SimHandModel.joints(side, head.compose(pose.palm), pose.curls))
        }
        _frames.value = HandsFrame(frame(HandSide.LEFT), frame(HandSide.RIGHT), head, now)
    }

    private companion object {
        fun nlerp(a: Quat, b: Quat, t: Float): Quat {
            val s = if (a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w < 0f) -1f else 1f
            val q = Quat(a.x + (s * b.x - a.x) * t, a.y + (s * b.y - a.y) * t, a.z + (s * b.z - a.z) * t, a.w + (s * b.w - a.w) * t)
            val n = sqrt(q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w).takeIf { it > 1e-6f } ?: return b
            return Quat(q.x / n, q.y / n, q.z / n, q.w / n)
        }
    }
}
