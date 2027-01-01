// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.conformance

import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandShape
import com.datamesh.xr.toolkit.input.HandShapeModel
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.ArPlacement
import java.util.Locale
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs

/*
 * The conformance cases: scripted recordings (HandShapeModel hands on a virtual clock, optional seeded joint noise and
 * irregular frame intervals) and the scenarios run on them. ConformanceTest writes or verifies the files.
 */

/** Values that change over time: keyframes, linear or eased in between, held before the first and after the last. */
internal class Track<T>(private val keys: List<Pair<Long, T>>, private val eased: Boolean, private val lerp: (T, T, Float) -> T) {
    fun at(t: Long): T {
        if (t <= keys.first().first) return keys.first().second
        for (k in 1 until keys.size) {
            val (t1, v1) = keys[k]
            if (t <= t1) {
                val (t0, v0) = keys[k - 1]
                var u = (t - t0).toFloat() / (t1 - t0)
                if (eased) u = u * u * (3 - 2 * u)
                return lerp(v0, v1, u)
            }
        }
        return keys.last().second
    }

    companion object {
        fun moves(vararg keys: Pair<Long, Vec3>) = Track(keys.toList(), eased = true) { a, b, u -> a + (b - a) * u }
        fun gaps(vararg keys: Pair<Long, Float>) = Track(keys.toList(), eased = false) { a, b, u -> a + (b - a) * u }
    }
}

/**
 * One scripted hand. [palm] is the PALM joint's position, [rotation] its orientation. With [gap] the hand aims and
 * pinches ([HandShape.AIMING], the thumb closing to leave that thumb-to-index gap); without, it points
 * ([HandShape.POINTING]). [lost] are the untracked time spans. [noiseMm] adds seeded Gaussian noise to every joint.
 */
internal class ScriptedHand(
    val side: HandSide,
    val palm: Track<Vec3>,
    val rotation: Quat = Quat.IDENTITY,
    val gap: Track<Float>? = null,
    val shape: HandShape? = null,
    val lost: List<LongRange> = emptyList(),
    val noiseMm: Float = 0f,
    private val seed: Long = 1,
    val rotationAt: ((Long) -> Quat)? = null,
) {
    private var random = Random(seed)

    /** Starts the noise over, so every pass over the frames gives the same recording. */
    fun restart() { random = Random(seed) }

    fun frame(t: Long): HandFrame {
        if (lost.any { t in it }) return HandFrame(side, false, emptyMap())
        val s = shape ?: gap?.let { aimingFor(side, it.at(t)) } ?: HandShape.POINTING
        val joints = HandShapeModel.joints(side, Pose3(palm.at(t), rotationAt?.invoke(t) ?: rotation), s)
        if (noiseMm <= 0f) return HandFrame(side, true, joints)
        val noisy = joints.mapValues { (_, p) ->
            val n = Vec3(random.nextGaussian().toFloat(), random.nextGaussian().toFloat(), random.nextGaussian().toFloat())
            p.copy(position = p.position + n * (noiseMm / 1000f))
        }
        return HandFrame(side, true, noisy)
    }

    companion object {
        /** The thumb-to-index gap of an open [HandShape.AIMING] hand. */
        fun openGap(side: HandSide): Float = HandShapeModel.local(side, HandShape.AIMING).let {
            it.getValue(HandJoint.THUMB_TIP).position.distanceTo(it.getValue(HandJoint.INDEX_TIP).position)
        }

        /** [HandShape.AIMING] with the thumb closed to [gap] (the thumb tip moves straight toward the index tip). */
        fun aimingFor(side: HandSide, gap: Float): HandShape {
            val open = openGap(side)
            require(gap <= open) { "gap $gap is wider than an open hand ($open)" }
            return HandShape.AIMING.copy(pinch = 1f - gap / open)
        }

        /** The palm position that puts the INDEX_TIP of [shape] at [tip] with the palm turned by [rotation]. */
        fun palmFor(side: HandSide, tip: Vec3, rotation: Quat, shape: HandShape): Vec3 =
            tip - rotation.rotate(HandShapeModel.local(side, shape).getValue(HandJoint.INDEX_TIP).position)
    }
}

/** A recording: frames every 1000/[hz] ms (or seeded irregular intervals) up to [endMs], with [hands] and [head]. */
internal class RecordingSpec(
    val name: String,
    val endMs: Long,
    val hands: List<ScriptedHand>,
    val hz: Int = 30,
    val irregularSeed: Long? = null,
    val head: Pose3? = null,
) {
    fun frames(): List<HandsFrame> {
        hands.forEach { it.restart() }
        val times = mutableListOf(0L)
        val random = irregularSeed?.let { Random(it) }
        var k = 0
        while (true) {
            val step = if (random != null) 12L + random.nextInt(34) else ((k + 1) * 1000L / hz) - (k * 1000L / hz)
            k++
            val t = times.last() + step
            if (t > endMs) break
            times += t
        }
        return times.map { t ->
            val left = hands.firstOrNull { it.side == HandSide.LEFT }?.frame(t)
            val right = hands.firstOrNull { it.side == HandSide.RIGHT }?.frame(t)
            HandsFrame(left = left, right = right, head = head, timeMs = t)
        }
    }
}

/**
 * One case: [subject] run on [recording] with [config] overrides and [scene] (JSON object texts). [check] asserts that
 * the outputs show what the case is meant to show (so a case cannot silently stop exercising its feature).
 */
internal class CaseSpec(
    val name: String,
    val recording: String?,
    val subject: String,
    val hand: String?,
    val config: String = "{}",
    val scene: String? = null,
    val script: String? = null,
    val about: String,
    val check: (List<Map<*, *>>) -> Unit = {},
) {
    fun scenarioLine(): String = buildString {
        val rec = if (recording == null) "null" else "\"$recording\""
        append("""{"format":"datamesh-xr-conformance","version":1,"recording":$rec,"subject":"$subject"""")
        if (hand != null) append(""","hand":"$hand"""")
        append(""","config":$config""")
        if (scene != null) append(""","scene":$scene""")
        if (script != null) append(""","script":$script""")
        append(""","tolerance":0.001}""")
    }
}

internal object ConformanceCases {
    private val R = HandSide.RIGHT
    private val L = HandSide.LEFT

    // ---- Shared geometry ----

    /** Where the pinching hands start (PALM joint), right hand; the left hand mirrors it. */
    private val stickPalm = Vec3(0.12f, 1.10f, -0.35f)
    private fun mirror(v: Vec3, side: HandSide) = if (side == L) Vec3(-v.x, v.y, v.z) else v

    /** The panel for the poke and near-pinch cases: 1.2 m up, 0.45 m ahead, turned 20 degrees to the left. */
    private val panelMm = floatArrayOf(100f, 1200f, -450f, 0f, 0.173648f, 0f, 0.984808f)
    private val panel = Pose3(Vec3(panelMm[0] / 1000f, panelMm[1] / 1000f, panelMm[2] / 1000f), Quat(panelMm[3], panelMm[4], panelMm[5], panelMm[6]))
    private val buttonsMm = listOf(floatArrayOf(-75f, -20f, -35f, 20f), floatArrayOf(-20f, -20f, 20f, 20f), floatArrayOf(35f, -20f, 75f, 20f))
    private val panelScene = scene(panelMm, buttonsMm)

    private fun scene(pose: FloatArray, buttons: List<FloatArray>): String =
        """{"panel":${pose(pose)},"buttons":[${buttons.joinToString(",") { b -> """{"rect":${b.joinToString(",", "[", "]") { num(it, 1) }},"enabled":true}""" }}]}"""

    /** A scene pose: millimetres with 1 decimal, the quaternion with 6. */
    private fun pose(a: FloatArray) = a.withIndex().joinToString(",", "[", "]") { (k, n) -> num(n, if (k < 3) 1 else 6) }

    /** [n] with at most [decimals] decimals, no exponent, no trailing zeros. */
    fun num(n: Float, decimals: Int): String {
        val s = String.format(Locale.ROOT, "%.${decimals}f", n.toDouble()).let { if ('.' in it) it.trimEnd('0').trimEnd('.') else it }
        return if (s == "-0") "0" else s
    }

    /** A pinch-and-drag hand: it follows [moves], closes from [closeAt] (150 ms) and opens from [openAt] (200 ms). */
    private fun stickHand(
        side: HandSide,
        moves: Track<Vec3>,
        closeAt: Long = 150, openAt: Long = 1100,
        noiseMm: Float = 0f, seed: Long = 1, lost: List<LongRange> = emptyList(),
        gap: Track<Float> = Track.gaps(closeAt to 0.045f, closeAt + 150 to 0.008f, openAt to 0.008f, openAt + 200 to 0.045f),
    ) = ScriptedHand(side, moves, gap = gap, noiseMm = noiseMm, seed = seed, lost = lost)

    private fun drag(side: HandSide, by: Vec3, from: Long = 300, to: Long = 700): Track<Vec3> {
        val p = mirror(stickPalm, side)
        return Track.moves(from to p, to to p + by)
    }

    // ---- Recordings ----

    val recordings: List<RecordingSpec> by lazy { buildRecordings() + flightRecordings() }

    private fun buildRecordings(): List<RecordingSpec> {
        val list = mutableListOf<RecordingSpec>()

        // Pinch: the right hand closes fully and opens slowly; the left hand makes a light pinch (closest 15 mm).
        list += RecordingSpec("pinch-basic", 1700, listOf(
            ScriptedHand(R, Track.moves(0L to stickPalm), noiseMm = 0.2f, seed = 11,
                gap = Track.gaps(200L to 0.05f, 420L to 0.005f, 700L to 0.005f, 1500L to 0.05f)),
            ScriptedHand(L, Track.moves(0L to mirror(stickPalm, L)), noiseMm = 0.2f, seed = 12,
                gap = Track.gaps(500L to 0.05f, 700L to 0.015f, 1000L to 0.015f, 1300L to 0.05f)),
        ))
        // A short pinch (about 0.3 s) and a long one (about 1 s).
        list += RecordingSpec("pinch-tap", 800, listOf(
            ScriptedHand(R, Track.moves(0L to stickPalm), gap = Track.gaps(150L to 0.045f, 250L to 0.006f, 450L to 0.006f, 550L to 0.045f)),
        ))
        list += RecordingSpec("pinch-hold", 1500, listOf(
            ScriptedHand(R, Track.moves(0L to stickPalm), gap = Track.gaps(150L to 0.045f, 250L to 0.006f, 1250L to 0.006f, 1350L to 0.045f)),
        ))

        // Poke: a pointing right hand pushes through the middle button and backs out, then hovers the right one.
        val pokePath = Track.moves(
            200L to Vec3(0.005f, 0.003f, 0.09f), 500L to Vec3(0.005f, 0.003f, 0.02f), 700L to Vec3(0.005f, 0.003f, -0.012f),
            900L to Vec3(0.005f, 0.003f, 0.03f), 1100L to Vec3(0.06f, 0f, 0.03f),
        )
        list += RecordingSpec("poke-button", 1300, listOf(
            ScriptedHand(R, mapped(pokePath) { tip -> ScriptedHand.palmFor(R, panel.transformPoint(tip), panel.rotation, HandShape.POINTING) },
                rotation = panel.rotation, noiseMm = 0.2f, seed = 21),
        ))

        // Sticks: pinch, drag, hold, release.
        list += RecordingSpec("stick-drag-right", 1500, listOf(stickHand(R, drag(R, Vec3(0.05f, 0f, 0f)), noiseMm = 0.3f, seed = 31)))
        list += RecordingSpec("stick-drag-left", 1500, listOf(stickHand(R, drag(R, Vec3(-0.05f, 0f, 0f)))))
        list += RecordingSpec("stick-drag-up", 1500, listOf(stickHand(L, drag(L, Vec3(0f, 0.045f, 0f)))))
        list += RecordingSpec("stick-drag-down", 1500, listOf(stickHand(R, drag(R, Vec3(0f, -0.05f, 0f)))), irregularSeed = 34)
        // Diagonal: mostly right and a little up, then mostly up and a little right (each cone suppresses once).
        list += RecordingSpec("stick-drag-diagonal", 1900, listOf(stickHand(R,
            Track.moves(300L to stickPalm, 700L to stickPalm + Vec3(0.05f, 0.012f, 0f), 900L to stickPalm + Vec3(0.05f, 0.012f, 0f),
                1300L to stickPalm + Vec3(0.012f, 0.05f, 0f)),
            openAt = 1500, noiseMm = 0.3f, seed = 35)))
        // Overshoot: 12 cm right and 3 cm up (twice the travel), back to 8 cm, then through the pinch start to 5 cm left.
        list += RecordingSpec("stick-overshoot", 2300, listOf(stickHand(R,
            Track.moves(300L to stickPalm, 700L to stickPalm + Vec3(0.12f, 0.03f, 0f), 900L to stickPalm + Vec3(0.12f, 0.03f, 0f),
                1100L to stickPalm + Vec3(0.08f, 0.02f, 0f), 1300L to stickPalm + Vec3(0.08f, 0.02f, 0f), 1700L to stickPalm + Vec3(-0.05f, 0f, 0f)),
            openAt = 1950, noiseMm = 0.3f, seed = 36)))
        // Fingers opening while dragging: the gap widens at 0.135 m/s for 200 ms but stays below the release distance.
        list += RecordingSpec("stick-open-freeze", 1400, listOf(stickHand(R, drag(R, Vec3(0.03f, 0f, 0f), 250, 550),
            gap = Track.gaps(100L to 0.045f, 250L to 0.006f, 700L to 0.006f, 900L to 0.033f, 1100L to 0.033f, 1220L to 0.05f))), hz = 60)
        // Tracking lost while dragging: 200 ms (the stick survives) and 500 ms (released; a new pinch is needed).
        list += RecordingSpec("stick-lost-200", 1500, listOf(stickHand(R, drag(R, Vec3(0.04f, 0f, 0f), 300, 600), lost = listOf(701L..899L))))
        list += RecordingSpec("stick-lost-500", 1900, listOf(stickHand(R, drag(R, Vec3(0.04f, 0f, 0f), 300, 600), lost = listOf(701L..1199L),
            gap = Track.gaps(150L to 0.045f, 300L to 0.008f, 1400L to 0.008f, 1550L to 0.045f, 1700L to 0.008f))))

        // Near pinch at the panel's right button: an aiming hand, its fingertip 3 cm in front of the button.
        val aimRot = panel.rotation
        fun aimPalm(tipLocal: Vec3) = ScriptedHand.palmFor(R, panel.transformPoint(tipLocal), aimRot, HandShape.AIMING)
        list += RecordingSpec("near-pinch-button", 1000, listOf(
            ScriptedHand(R, Track.moves(0L to aimPalm(Vec3(0.055f, 0f, 0.03f))), rotation = aimRot, noiseMm = 0.2f, seed = 41,
                gap = Track.gaps(200L to 0.045f, 350L to 0.006f, 650L to 0.006f, 800L to 0.045f)),
        ))
        // Aim at the left button, move up off it, then pinch soon (within the aim grace) or late.
        val off = Track.moves(200L to aimPalm(Vec3(-0.055f, 0f, 0.03f)), 300L to aimPalm(Vec3(-0.055f, 0.1f, 0.03f)))
        list += RecordingSpec("near-pinch-grace", 900, listOf(ScriptedHand(R, off, rotation = aimRot,
            gap = Track.gaps(300L to 0.045f, 400L to 0.006f, 600L to 0.006f, 700L to 0.045f))))
        list += RecordingSpec("near-pinch-late", 1100, listOf(ScriptedHand(R, off, rotation = aimRot,
            gap = Track.gaps(500L to 0.045f, 600L to 0.006f, 800L to 0.006f, 900L to 0.045f))))

        // Palm up: the left palm turns to the eye, then away.
        val head = Pose3(Vec3(0f, 1.6f, 0f))
        val up = palmRotation(L, facing = true); val away = palmRotation(L, facing = false)
        list += RecordingSpec("palm-up", 1800, listOf(ScriptedHand(L, Track.moves(0L to head.position + palmAt(L)), shape = HandShape.OPEN,
            rotationAt = { t -> if (t < 900) up else away })), head = head)
        // Far pointer: the right hand aims at a panel placed where its ray points, pinches and releases.
        list += RecordingSpec("far-pointer", 900, listOf(ScriptedHand(R, Track.moves(0L to farPalm), rotation = farRotation,
            gap = Track.gaps(300L to 0.045f, 400L to 0.006f, 600L to 0.006f, 700L to 0.045f))), head = head)

        // Far pointer slip: after the pinch closes on the middle button the hand drifts sideways while pinched, moving
        // the ray off the button (as closing a pinch does on a device), then lets go: a little (onto the neighbour's
        // edge, within a 1 degree slop), farther (beyond it), or farther and back onto the middle button.
        val pinchedGap = Track.gaps(300L to 0.045f, 400L to 0.006f, 800L to 0.006f, 900L to 0.045f)
        fun slip(name: String, vararg moves: Pair<Long, Vec3>) =
            RecordingSpec(name, 1000, listOf(ScriptedHand(R, Track.moves(*moves), rotation = farRotation, gap = pinchedGap)), head = head)
        list += slip("far-pointer-slip", 450L to farPalm, 600L to farPalm + Vec3(FAR_SLIP_M, 0f, 0f))
        list += slip("far-pointer-slip-far", 450L to farPalm, 600L to farPalm + Vec3(FAR_SLIP_FAR_M, 0f, 0f))
        list += slip("far-pointer-slip-back", 450L to farPalm, 550L to farPalm + Vec3(FAR_SLIP_FAR_M, 0f, 0f), 700L to farPalm)

        // Object manipulation. Near: the right hand pinches inside the box, carries it and turns it 30 degrees.
        val nearPalm = grabPalm(R, mm(manipNearMm) + Vec3(0.02f, 0.01f, 0.02f))
        list += RecordingSpec("manip-near", 1500, listOf(ScriptedHand(R, Track.moves(300L to nearPalm, 700L to nearPalm + Vec3(0.1f, 0.05f, -0.05f)),
            gap = Track.gaps(150L to 0.045f, 300L to 0.008f, 1100L to 0.008f, 1300L to 0.045f),
            rotationAt = { t -> Quat.axisAngle(Vec3.UP, (30.0 * PI / 180).toFloat() * ((t - 300L).coerceIn(0L, 400L) / 400f)) })), head = head)
        // Far: the far-pointer hand's ray on a box 1.2 m out; pinch, pull the hand 8 cm toward the eye, release.
        val towardEye = (head.position - farPalm).normalized()
        list += RecordingSpec("manip-far", 1400, listOf(ScriptedHand(R,
            Track.moves(500L to farPalm, 900L to farPalm + towardEye * 0.08f + Vec3(0.03f, 0f, 0f)), rotation = farRotation,
            gap = Track.gaps(300L to 0.045f, 400L to 0.006f, 1100L to 0.006f, 1200L to 0.045f))), head = head)
        // Far, with the ray drifting while the fingers close: the hand moves 1.2 cm to the left as the gap closes, so the
        // ray leaves the small box beside it just before the pinch is recognised; then pull in as in manip-far.
        val drift = Vec3(-0.012f, 0f, 0f)
        list += RecordingSpec("manip-far-drift", 1400, listOf(ScriptedHand(R,
            Track.moves(300L to farPalm, 400L to farPalm + drift, 900L to farPalm + drift + towardEye * 0.08f), rotation = farRotation,
            gap = Track.gaps(300L to 0.045f, 400L to 0.006f, 1100L to 0.006f, 1200L to 0.045f))), head = head)
        // Two hands: pinch either side of the box (right first), pull apart and turn, then let go right, then left.
        val c2 = mm(manipNearMm)
        val r2 = grabPalm(R, c2 + Vec3(0.06f, 0f, 0f)); val l2 = grabPalm(L, c2 - Vec3(0.06f, 0f, 0f))
        val spread = Vec3(0.06f, 0.02f, -0.06f)
        list += RecordingSpec("manip-two-hands", 1600, listOf(
            ScriptedHand(R, Track.moves(550L to r2, 950L to r2 + spread), gap = Track.gaps(150L to 0.045f, 300L to 0.008f, 1100L to 0.008f, 1250L to 0.045f)),
            ScriptedHand(L, Track.moves(550L to l2, 950L to l2 - spread), gap = Track.gaps(300L to 0.045f, 450L to 0.008f, 1300L to 0.008f, 1450L to 0.045f)),
        ), head = head)
        // A bounds scale handle: pinch at the top front right corner and drag it out by half its distance from the centre.
        val corner = mm(manipHandleMm) + Vec3(0.06f, 0.06f, 0.06f)
        val hPalm = grabPalm(R, corner)
        list += RecordingSpec("manip-handle", 1300, listOf(ScriptedHand(R, Track.moves(400L to hPalm, 800L to hPalm + Vec3(0.03f, 0.03f, 0.03f)),
            gap = Track.gaps(150L to 0.045f, 300L to 0.008f, 1000L to 0.008f, 1150L to 0.045f))), head = head)
        return list
    }

    /** The PALM position that puts [side]'s pinch point (at the pinch threshold, 2 cm gap) at [at], palm not turned. */
    private fun grabPalm(side: HandSide, at: Vec3): Vec3 {
        val local = HandShapeModel.local(side, ScriptedHand.aimingFor(side, 0.02f))
        return at - (local.getValue(HandJoint.THUMB_TIP).position + local.getValue(HandJoint.INDEX_TIP).position) * 0.5f
    }

    private fun mm(a: FloatArray) = Vec3(a[0] / 1000f, a[1] / 1000f, a[2] / 1000f)

    /** The manipulated boxes: 1.25 m up, 0.4 m ahead (near and two hands); 1.2 m up, 0.45 m ahead (handle). */
    private val manipNearMm = floatArrayOf(50f, 1250f, -400f, 0f, 0f, 0f, 1f)
    private val manipHandleMm = floatArrayOf(0f, 1200f, -450f, 0f, 0f, 0f, 1f)
    private fun manipScene(pose: FloatArray, halfMm: Float, extra: String = "") =
        """{"pose":${pose(pose)},"halfExtents":[${num(halfMm, 1)},${num(halfMm, 1)},${num(halfMm, 1)}]$extra}"""

    private fun mapped(track: Track<Vec3>, f: (Vec3) -> Vec3): Track<Vec3> =
        Track((0L..2000L step 10).map { it to f(track.at(it)) }, eased = false) { a, b, u -> a + (b - a) * u }

    /** A palm-up placement as the simulator makes it: ahead, below and to the side of the eye. */
    private fun palmAt(side: HandSide) = Vec3(if (side == L) -0.10f else 0.10f, -0.15f, -0.35f)
    private fun palmRotation(side: HandSide, facing: Boolean): Quat {
        val toEye = (-palmAt(side)).normalized()
        val fingers = (Vec3.UP - toEye * (Vec3.UP dot toEye)).normalized()
        return Quat.lookRotation(fingers, if (facing) -toEye else toEye)
    }

    private val farPalm = Vec3(0.15f, 1.30f, -0.30f)
    /**
     * The far pointer slips: how far the hand drifts sideways while pinched, metres. The ray's hit moves about 2.7
     * times as far: to about 40 mm (on the right button's edge, 20 mm off the middle one, inside a 1 degree slop of
     * about 27.6 mm at 1.58 m) and to about 65 mm (beyond it).
     */
    private const val FAR_SLIP_M = 0.015f
    private const val FAR_SLIP_FAR_M = 0.0245f
    private val farRotation = Quat.axisAngle(Vec3.RIGHT, (-10.0 * PI / 180).toFloat())

    /**
     * The far-pointer panel: where the open aiming hand's ray (HandRay.compute with the head at 1.6 m) is 1.2 m out,
     * facing back along the ray. Computed once and written out, so the scenario line does not depend on the JDK's `sin`;
     * the case's check (a click on the middle button) shows it still sits on the ray.
     */
    private val farPanelMm = floatArrayOf(195.8f, 1261.4f, -1529.1f, -0.013774f, -0.028688f, -0.000395f, 0.999493f)
    /** The far panel with a 1 degree press slop. */
    private val slopScene: String by lazy { scene(farPanelMm, buttonsMm).dropLast(1) + ",\"pressSlopDeg\":1}" }

    // ---- Cases ----

    private fun List<Map<*, *>>.col(key: String) = map { it[key] }
    private fun List<Map<*, *>>.firstIndex(key: String, v: Any?) = indexOfFirst { it[key] == v }

    /** The frame index where [key] goes from true to false after first being true. */
    private fun List<Map<*, *>>.fallIndex(key: String): Int {
        val on = firstIndex(key, true); require(on >= 0) { "$key never true" }
        val off = drop(on).indexOfFirst { it[key] == false }; require(off >= 0) { "$key never falls" }
        return on + off
    }

    private fun axes(o: Map<*, *>) = (o["axes"] as List<*>).map { (it as Double) }
    private fun offset(o: Map<*, *>) = (o["offset"] as List<*>).map { (it as Double) }

    private fun stickCase(name: String, recording: String, hand: String, about: String, config: String = "{}", frame: String? = null, check: (List<Map<*, *>>) -> Unit) =
        CaseSpec(name, "$recording.jsonl", "pinch-drag-stick", hand, config, frame?.let { """{"frame":$it}""" }, about = about, check = check)

    private fun List<Map<*, *>>.between(from: Double, to: Double) = filter { (it["t"] as Double) in from..to }

    /** The largest |axis k| while active. */
    private fun List<Map<*, *>>.peak(k: Int) = filter { it["active"] == true }.maxOf { kotlin.math.abs(axes(it)[k]) }
    private fun List<Map<*, *>>.peakSigned(k: Int) = filter { it["active"] == true }.map { axes(it)[k] }.maxBy { kotlin.math.abs(it) }

    val cases: List<CaseSpec> by lazy { buildCases() + flightCases() }

    private fun buildCases(): List<CaseSpec> = listOf(
        CaseSpec("pinch-basic", "pinch-basic.jsonl", "pinch", null, about = "Both hands: a full pinch (right) and a light one (left), plain hysteresis: release beyond releaseM") {
            require(it.col("right").contains(true) && it.col("left").contains(true))
        },
        CaseSpec("pinch-adaptive", "pinch-basic.jsonl", "pinch", null, config = """{"adaptive":{}}""",
            about = "The same recording with the adaptive release: both hands release earlier (closest + openM, at least pinchM + minAboveStartM)") {},
        CaseSpec("hold-short", "pinch-tap.jsonl", "hold", "right", about = "A 0.3 s pinch: progress rises, never fires, back to 0 on release") {
            require(!it.col("fired").contains(true) && it.mapNotNull { o -> o["progress"] as Double }.max() in 0.3..0.9)
        },
        CaseSpec("hold-full", "pinch-hold.jsonl", "hold", "right", about = "A 1 s pinch: fires once at holdMs, progress stays 1 until the release") {
            require(it.count { o -> o["fired"] == true } == 1)
        },
        CaseSpec("poke-button", "poke-button.jsonl", "poke", "right", scene = panelScene,
            about = "A fingertip pushes through the middle button of a turned panel: NEAR, PRESSED, click on the way out; then hovers the right button") {
            require(it.mapNotNull { o -> o["clicked"] } == listOf(1.0))
        },
        CaseSpec("poke-or-pinch-poke", "poke-button.jsonl", "poke-or-pinch", "right", scene = panelScene,
            about = "The poke recording through poke-or-pinch: the same click by poke (no pinch), plus aimed and pressed") {
            require(it.mapNotNull { o -> o["clicked"] } == listOf(1.0) && it.col("pressed").contains(1.0))
        },
        CaseSpec("poke-or-pinch-pinch", "near-pinch-button.jsonl", "poke-or-pinch", "right", scene = panelScene,
            about = "A pinch with the fingertip in front of the right button: pressed while pinching, click on release") {
            require(it.mapNotNull { o -> o["clicked"] } == listOf(2.0) && it.col("pressed").contains(2.0))
        },
        CaseSpec("poke-or-pinch-grace", "near-pinch-grace.jsonl", "poke-or-pinch", "right", scene = panelScene,
            about = "Aim at the left button, move off it, pinch within aimGraceMs: the left button is pressed and clicked") {
            val pinchFrame = it.indexOfFirst { o -> o["pressed"] == 0.0 }
            require(pinchFrame > 0 && it[pinchFrame]["aimed"] == null) { "the press must come from the aim grace" }
            require(it.mapNotNull { o -> o["clicked"] } == listOf(0.0))
        },
        CaseSpec("poke-or-pinch-late", "near-pinch-late.jsonl", "poke-or-pinch", "right", scene = panelScene,
            about = "The same, pinching after aimGraceMs: nothing is pressed or clicked") {
            require(it.all { o -> o["pressed"] == null && o["clicked"] == null })
        },
        stickCase("stick-drag-right", "stick-drag-right", "right", "Drag right 5 cm with joint noise: x rises to about 0.81, y and z stay near 0") {
            require(it.peakSigned(0) > 0.7 && it.peak(1) < 0.1)
        },
        stickCase("stick-drag-right-turned", "stick-drag-right", "right", "The same drag measured in a frame turned 30 degrees to the left: x and z both move",
            frame = "[0,0,0,0,0.258819,0,0.965926]") {
            require(it.peak(0) > 0.5 && it.peak(2) > 0.3)
        },
        stickCase("stick-drag-left", "stick-drag-left", "right", "Drag left 5 cm: x falls to about -0.81") { require(it.peakSigned(0) < -0.7) },
        stickCase("stick-drag-up", "stick-drag-up", "left", "Left hand, drag up 4.5 cm: y rises to about 0.71") { require(it.peakSigned(1) > 0.6 && it.peak(0) < 0.1) },
        stickCase("stick-drag-down", "stick-drag-down", "right", "Drag down 5 cm with irregular frame intervals (12 to 45 ms)") { require(it.peakSigned(1) < -0.7) },
        stickCase("stick-drag-diagonal", "stick-drag-diagonal", "right", "Diagonal drags without cross cones: the minor axis shows") {
            require(it.peak(1) > 0.6 && it.filter { o -> o["active"] == true && axes(o)[0] > 0.7 }.any { o -> axes(o)[1] > 0.04 })
        },
        stickCase("stick-drag-diagonal-cones", "stick-drag-diagonal", "right", "The same with crossConeY 0.3 and crossConeX 0.45: the minor axis is suppressed",
            config = """{"crossConeY":0.3,"crossConeX":0.45}""") {
            require(it.any { o -> o["active"] == true && axes(o)[0] > 0.7 && axes(o)[1] == 0.0 })
            require(it.any { o -> o["active"] == true && axes(o)[1] > 0.7 && axes(o)[0] == 0.0 })
        },
        stickCase("stick-overshoot", "stick-overshoot", "right", "Drag to twice the travel and part of the way back: x stays at 1 (the default)") {
            require(it.between(1150.0, 1300.0).all { o -> axes(o)[0] == 1.0 })
        },
        stickCase("stick-overshoot-follow", "stick-overshoot", "right", "The same with followHand: x falls as the hand turns back, and changes sign only past the pinch start",
            config = """{"followHand":true}""") {
            require(it.between(800.0, 900.0).all { o -> axes(o)[0] > 0.99 })
            require(it.between(1200.0, 1300.0).all { o -> axes(o)[0] in 0.1..0.5 })
            require(it.filter { o -> o["active"] == true && axes(o)[0] < 0.0 }.all { o -> offset(o)[0] < 0.0 })
            require(it.peakSigned(1) > 0.3 && it.any { o -> o["active"] == true && axes(o)[0] < -0.7 })
        },
        stickCase("stick-overshoot-follow-turned", "stick-overshoot", "right", "followHand with cross cones, in a frame turned 30 degrees to the left",
            config = """{"crossConeY":0.3,"crossConeX":0.45,"followHand":true}""", frame = "[0,0,0,0,0.258819,0,0.965926]") {
            require(it.between(1200.0, 1300.0).all { o -> axes(o)[0] in 0.1..0.7 } && it.peak(1) == 0.0)
        },
        stickCase("stick-open-freeze", "stick-open-freeze", "right", "Fingers open fast while pinched: the offset holds for openingFreezeMs, then follows while they still open") {
            val window = it.filter { o -> (o["t"] as Double) in 700.0..900.0 }
            val steps = window.zipWithNext { a, b -> offset(b).zip(offset(a)).maxOf { (x, y) -> kotlin.math.abs(x - y) } }
            val frozen = steps.indexOfFirst { s -> s == 0.0 }
            require(frozen >= 0 && steps.drop(frozen).take(5).all { s -> s == 0.0 }) { "no freeze: $steps" }
            require(steps.drop(frozen).any { s -> s > 1e-4 }) { "never follows again: $steps" }
            require(window.all { o -> o["active"] == true })
        },
        stickCase("stick-lost-200", "stick-lost-200", "right", "Tracking lost for 200 ms while dragging: the stick stays active (axes 0 while lost) and continues") {
            require(it.fallIndex("active") > it.indexOfFirst { o -> (o["t"] as Double) > 1100.0 })
        },
        stickCase("stick-lost-500", "stick-lost-500", "right", "Lost for 500 ms: released after lostGraceMs; still pinching when back, so inactive until the fingers open and pinch again") {
            val release = it.fallIndex("active")
            require((it[release]["t"] as Double) in 1001.0..1199.0) { "released at ${it[release]["t"]}" }
            require(it.drop(release).any { o -> o["active"] == true })
        },
        CaseSpec("grace-lost-200", "stick-lost-200.jsonl", "tracking-grace", "right", about = "TrackingGrace over the 200 ms loss: tracked throughout") {
            require(it.drop(1).all { o -> o["tracked"] == true })
        },
        CaseSpec("grace-lost-500", "stick-lost-500.jsonl", "tracking-grace", "right", about = "TrackingGrace over the 500 ms loss: false after graceMs, true again when back") {
            require(it.col("tracked").contains(false))
        },
        CaseSpec("palm-up", "palm-up.jsonl", "palm-up", null, about = "Left palm to the eye: shown after dwellMs; turned away: hidden after graceMs") {
            require(it.col("shown").contains(true) && it.last()["shown"] == false)
        },
        CaseSpec("hand-menu", "../sample/src/main/assets/recordings/hand-menu-poke.jsonl", "hand-menu", null,
            scene = """{"buttonCount":8,"metresPerDp":${num(ArPlacement.MmPerDpAt1m / 1000f * HandMenuEngine.HandMenuScale, 7)}}""",
            about = "The sample's bundled recording: palm up, then a poke clicks the second button") {
            require(it.mapNotNull { o -> o["clicked"] } == listOf(1.0))
        },
        CaseSpec("far-pointer", "far-pointer.jsonl", "far-pointer", "right",
            scene = scene(farPanelMm, buttonsMm),
            about = "A hand ray on the middle button of a far panel; pinch and release click it") {
            require(it.mapNotNull { o -> o["clicked"] } == listOf(listOf(0.0, 1.0)))
        },
        CaseSpec("far-pointer-slip", "far-pointer-slip.jsonl", "far-pointer", "right", scene = slopScene,
            about = "The ray slips off the middle button while pinched, onto the right button's edge but within the 1 degree slop: the release clicks the middle button; the right one is not lit while the pinch holds, and only hovers after") {
            require(it.mapNotNull { o -> o["clicked"] } == listOf(listOf(0.0, 1.0)))
            require(it.none { o -> o["pinching"] == true && (o["phase"] as List<*>)[2] != "IDLE" }) { "the neighbour was lit" }
            require(it.any { o -> o["pinching"] == true && (o["phase"] as List<*>)[1] == "PRESSED" })
        },
        CaseSpec("far-pointer-slip-no-slop", "far-pointer-slip.jsonl", "far-pointer", "right", scene = scene(farPanelMm, buttonsMm),
            about = "The same slip without a slop (the default): the press cancels when the ray leaves the middle button, and nothing clicks") {
            require(it.none { o -> o["clicked"] != null })
            require(it.any { o -> (o["phase"] as List<*>)[2] == "NEAR" })
        },
        CaseSpec("far-pointer-slip-far", "far-pointer-slip-far.jsonl", "far-pointer", "right", scene = slopScene,
            about = "The ray slips beyond the slop, onto the right button, and the pinch is released there: nothing clicks, and the right button only hovers") {
            require(it.none { o -> o["clicked"] != null })
            require(it.none { o -> "PRESSED" == (o["phase"] as List<*>)[2] })
            require(it.last()["phase"] == listOf("IDLE", "IDLE", "NEAR"))
        },
        CaseSpec("far-pointer-slip-back", "far-pointer-slip-back.jsonl", "far-pointer", "right", scene = slopScene,
            about = "The ray slips beyond the slop and comes back onto the middle button while still pinched: the press stays cancelled, and the release clicks nothing") {
            require(it.none { o -> o["clicked"] != null })
            require(it.last()["phase"] == listOf("IDLE", "NEAR", "IDLE"))
        },
        CaseSpec("manip-near", "manip-near.jsonl", "object-manipulation", null, scene = manipScene(manipNearMm, 50f),
            about = "A pinch inside the box grabs it near: it moves and turns 30 degrees with the hand, and stays when let go") {
            require(it.col("phase").contains("NEAR") && it.last()["phase"] == "IDLE")
            val (p0, p1) = vec(it.first(), "position") to vec(it.last(), "position")
            require(p0.indices.sumOf { k -> (p1[k] - p0[k]) * (p1[k] - p0[k]) } > 0.05 * 0.05 && p1[1] - p0[1] > 0.04) { "moved $p1" }
            require(vec(it.last(), "rotation")[1] > 0.2) { "turned ${it.last()["rotation"]}" }
        },
        CaseSpec("manip-near-constrained", "manip-near.jsonl", "object-manipulation", null,
            scene = manipScene(manipNearMm, 50f, ""","constraints":[{"moveAxes":[true,false,true]},{"faceUser":{"yawOnly":true}}]"""),
            about = "The near recording with moveAxes (y locked) and faceUser: the box keeps its height and turns its face to the eye") {
            require(it.col("phase").contains("NEAR"))
            require(it.all { o -> abs(vec(o, "position")[1] - 1.25) < 1e-4 }) { "the height changed" }
            val p = vec(it.last(), "position"); val q = vec(it.last(), "rotation")
            val yaw = Math.atan2(-p[0], -p[2]) // the face (+Z) toward the eye at the origin: a turn about +Y by atan2(-x, -z)
            require(abs(q[1] - Math.sin(yaw / 2)) < 0.01 && abs(q[0]) < 1e-3 && abs(q[2]) < 1e-3) { "not facing the eye: $q" }
        },
        CaseSpec("manip-far", "manip-far.jsonl", "object-manipulation", null, scene = manipScene(farPanelMm.copyOf(3) + floatArrayOf(0f, 0f, 0f, 1f), 100f),
            about = "A pinch with the hand ray on a far box grabs it from afar; pulling the hand 8 cm in brings it nearer (gain 2)") {
            require(it.col("phase").contains("FAR") && "NEAR" !in it.col("phase"))
            val d0 = dist(vec(it.first(), "position")); val d1 = dist(vec(it.last(), "position"))
            require(d0 - d1 in 0.1..0.25) { "pulled in ${d0 - d1}" }
        },
        CaseSpec("manip-two-hands", "manip-two-hands.jsonl", "object-manipulation", null, scene = manipScene(manipNearMm, 50f),
            about = "Two hands either side of the box: near, then two-handed scale and turn as they pull apart, then the left hand carries on") {
            val phases = it.col("phase")
            require(phases.contains("TWO_HANDED") && phases.lastIndexOf("NEAR") > phases.indexOf("TWO_HANDED"))
            require(it.maxOf { o -> o["scale"] as Double } > 1.8)
            require(abs(vec(it.last(), "rotation")[1]) > 0.1)
        },
        CaseSpec("manip-near-smoothed", "manip-near.jsonl", "object-manipulation", null, scene = manipScene(manipNearMm, 50f, ""","smoothing":{}"""),
            about = "The near recording with smoothing (the defaults of spec version 1): the box follows the hand with a short lag and ends where the hand left it") {
            require(it.col("phase").contains("NEAR") && it.last()["phase"] == "IDLE")
            val p1 = vec(it.last(), "position")
            require(p1[1] - vec(it.first(), "position")[1] > 0.04) { "moved $p1" }
        },
        CaseSpec("manip-two-hands-smoothed", "manip-two-hands.jsonl", "object-manipulation", null, scene = manipScene(manipNearMm, 50f, ""","smoothing":{}"""),
            about = "The two-hands recording with smoothing: the scale eases up to the hands' and the left hand carries on") {
            val phases = it.col("phase")
            require(phases.contains("TWO_HANDED") && phases.lastIndexOf("NEAR") > phases.indexOf("TWO_HANDED"))
            require(it.maxOf { o -> o["scale"] as Double } > 1.7)
        },
        CaseSpec("manip-far-padded", "manip-far.jsonl", "object-manipulation", null,
            scene = manipScene(floatArrayOf(farPanelMm[0] + 130f, farPanelMm[1], farPanelMm[2], 0f, 0f, 0f, 1f), 100f, ""","smoothing":{},"rayPaddingDeg":2"""),
            about = "The far recording with the box moved 13 cm aside, so the hand ray passes just beside it: 2 degrees of padding still grab it from afar") {
            require(it.col("phase").contains("FAR") && "NEAR" !in it.col("phase"))
        },
        CaseSpec("manip-far-drift", "manip-far-drift.jsonl", "object-manipulation", null,
            scene = manipScene(floatArrayOf(farPanelMm[0] + 70f, farPanelMm[1], farPanelMm[2], 0f, 0f, 0f, 1f), 50f, ""","smoothing":{},"rayPaddingDeg":1.5"""),
            about = "The ray is on a 10 cm box (in its 1.5 degrees of padding) while the fingers are open and slips off it as they close: the pinch still grabs it from afar (farGrabGraceMs 200, farGrabGraceDeg 5)") {
            require(it.col("phase").contains("FAR") && "NEAR" !in it.col("phase"))
        },
        CaseSpec("manip-far-drift-no-grace", "manip-far-drift.jsonl", "object-manipulation", null,
            scene = manipScene(floatArrayOf(farPanelMm[0] + 70f, farPanelMm[1], farPanelMm[2], 0f, 0f, 0f, 1f), 50f, ""","smoothing":{},"rayPaddingDeg":1.5,"farGrabGraceMs":0"""),
            about = "The same with farGrabGraceMs 0: the pinch starts with the ray off the box, so nothing is grabbed (the behaviour before the grace)") {
            require(it.all { o -> o["phase"] == "IDLE" })
        },
        CaseSpec("manip-far-drift-short-grace", "manip-far-drift.jsonl", "object-manipulation", null,
            scene = manipScene(floatArrayOf(farPanelMm[0] + 70f, farPanelMm[1], farPanelMm[2], 0f, 0f, 0f, 1f), 50f, ""","smoothing":{},"rayPaddingDeg":1.5,"farGrabGraceMs":10"""),
            about = "The same with farGrabGraceMs 10, shorter than the time since the ray was last on the box: nothing is grabbed") {
            require(it.all { o -> o["phase"] == "IDLE" })
        },
        CaseSpec("manip-far-drift-narrow-grace", "manip-far-drift.jsonl", "object-manipulation", null,
            scene = manipScene(floatArrayOf(farPanelMm[0] + 70f, farPanelMm[1], farPanelMm[2], 0f, 0f, 0f, 1f), 50f, ""","smoothing":{},"rayPaddingDeg":1.5,"farGrabGraceDeg":0"""),
            about = "The same with farGrabGraceDeg 0: within the time but no wider than the padded box the ray has left, so nothing is grabbed") {
            require(it.all { o -> o["phase"] == "IDLE" })
        },
        CaseSpec("manip-handle", "manip-handle.jsonl", "object-manipulation", null, scene = manipScene(manipHandleMm, 60f, ""","bounds":true"""),
            about = "Visible bounds: a pinch at a corner drags the scale handle out by half: scale 1.5 about the centre, no move") {
            require(it.col("phase").contains("HANDLE") && "NEAR" !in it.col("phase"))
            require((it.last()["scale"] as Double) in 1.4..1.6)
            require(vec(it.last(), "position").let { p -> abs(p[0]) < 1e-4 && abs(p[1] - 1.2) < 1e-4 })
        },
    ) + scriptCases()

    // ---- Script cases (no recording) ----

    private fun steps(vararg steps: String) = steps.joinToString(",", "[", "]")
    private fun report(t: Int, m: String) = """{"t":$t,"report":"$m"}"""
    private fun override(t: Int, m: String?) = """{"t":$t,"override":${m?.let { "\"$it\"" } ?: "null"}}"""
    private fun claim(t: Int, side: String, owner: String, priority: Int, distanceM: String, engaged: Boolean = false) =
        """{"t":$t,"claim":{"side":"$side","owner":"$owner","priority":$priority,"distanceM":$distanceM,"engaged":$engaged}}"""
    private fun release(t: Int, side: String, owner: String) = """{"t":$t,"release":{"side":"$side","owner":"$owner"}}"""
    private fun frameFor(t: Int, owner: String) = """{"t":$t,"frameFor":"$owner"}"""
    private fun modalityCase(name: String, about: String, config: String = "{}", script: String, check: (List<Map<*, *>>) -> Unit) =
        CaseSpec(name, null, "input-modality", null, config, script = script, about = about, check = check)
    private fun arbiterCase(name: String, about: String, script: String, check: (List<Map<*, *>>) -> Unit) =
        CaseSpec(name, null, "input-arbiter", null, script = script, about = about, check = check)

    /** An `anchor-arrow` step: the head's yaw and pitch, and the entity's fix (null when the locator has none). */
    private fun look(t: Int, yawDeg: Int, pitchDeg: Int = 0, at: String? = "[0,1.6,-2.5]", confidence: String = "LOCKED") =
        """{"t":$t,"head":{"yawDeg":$yawDeg,"pitchDeg":$pitchDeg},"fix":""" +
            (if (at == null) "null" else """{"position":$at,"confidence":"$confidence"}""") + "}"
    private fun anchorCase(name: String, about: String, config: String = "{}", script: String, check: (List<Map<*, *>>) -> Unit) =
        CaseSpec(name, null, "anchor-arrow", null, config, script = script, about = about, check = check)

    /** The device half angles of an optical see-through glasses profile: 25 by 15 degrees. */
    private const val glassesFov = """{"halfFovHorizontalDeg":25,"halfFovVerticalDeg":15}"""

    private fun anchorCases(): List<CaseSpec> = listOf(
        anchorCase("anchor-arrow-turn", "Device half angles 25 by 15: turning away 40 degrees shows the arrow on the right; it stays until 3 degrees back inside",
            config = glassesFov,
            script = steps(look(0, 0), look(100, 20), look(200, 40), look(300, 60), look(400, 23), look(500, 21), look(600, -40, at = "[0,1.8,-2.5]"))) {
            require(it.col("arrow") == listOf(false, false, true, true, true, false, true))
            require((it[2]["x"] as Double) > 0.8 && (it[6]["x"] as Double) < -0.8)
            require(it.all { o -> o["highlight"] == "SOLID" })
        },
        anchorCase("anchor-arrow-lost", "A lost fix hides the arrow and the highlight; an approximate fix brings the arrow back and is drawn dashed",
            config = glassesFov,
            script = steps(
                look(0, 50), look(100, 50, at = null), look(200, 50, confidence = "LOST"), look(300, 50, confidence = "APPROXIMATE"),
                look(400, 0, confidence = "APPROXIMATE"),
            )) {
            require(it.col("arrow") == listOf(true, false, false, true, false))
            require(it.col("highlight") == listOf("SOLID", "HIDDEN", "HIDDEN", "DASHED", "DASHED"))
        },
        anchorCase("anchor-arrow-defaults", "Without device values the defaults (30 by 20) hold: 25 degrees is in view, 35 is not; above the gaze the arrow points up",
            script = steps(look(0, 25), look(100, 35), look(200, 0, at = "[0,3.0,-2.0]"), look(300, 0, pitchDeg = 30, at = "[0,3.0,-2.0]"))) {
            require(it.col("arrow") == listOf(false, true, true, false))
            require(kotlin.math.abs((it[2]["rotationDeg"] as Double) - 90.0) < 1e-3)
        },
        anchorCase("anchor-arrow-behind", "An entity moving behind the wearer keeps the arrow on the side it left from; the glow style hides nothing",
            config = """{"halfFovHorizontalDeg":25,"halfFovVerticalDeg":15,"highlight":"GLOW"}""",
            script = steps(
                look(0, 0, at = "[-2.5,1.8,0]"), look(100, 0, at = "[-0.3,1.8,2.5]"), look(200, 0, at = "[0.3,1.8,2.5]"),
                look(300, 0, at = "[2.5,1.6,0]"),
            )) {
            require(it.col("arrow").all { a -> a == true })
            require(it.take(3).all { o -> (o["x"] as Double) < 0 } && (it[3]["x"] as Double) > 0)
            // No arrow points exactly left: +180 and -180 degrees would be one float sign apart between runners.
            require(it.none { o -> kotlin.math.abs(kotlin.math.abs(o["rotationDeg"] as Double) - 180.0) < 1.0 })
        },
        anchorCase("anchor-arrow-none", "The none style draws no highlight; the arrow still works",
            config = """{"highlight":"NONE"}""",
            script = steps(look(0, 0), look(100, 90))) {
            require(it.col("highlight").all { h -> h == "HIDDEN" } && it.col("arrow") == listOf(false, true))
        },
    )

    /** A `beside-anchor` step: the head, the entity's fix (null when the locator has none) and the card's size. */
    private fun card(t: Int, at: String?, widthM: String, heightM: String = "0.3", yawDeg: Int = 0, pitchDeg: Int = 0,
        extent: String = "[0.3,0.3,0.3]", confidence: String = "LOCKED") =
        """{"t":$t,"head":{"yawDeg":$yawDeg,"pitchDeg":$pitchDeg},"fix":""" +
            (if (at == null) "null" else """{"position":$at,"extent":$extent,"confidence":"$confidence"}""") +
            ""","card":{"widthM":$widthM,"heightM":$heightM}}"""
    private fun besideCase(name: String, about: String, config: String, script: String, check: (List<Map<*, *>>) -> Unit) =
        CaseSpec(name, null, "beside-anchor", null, config, script = script, about = about, check = check)

    /** The limits of IndustrialGlasses on the XREAL Aura: a 61.4 by 40.7 degree field of view, a 55 by 30 budget. */
    private const val auraLimits = """{"fovHDeg":61.4,"fovVDeg":40.7,"viewBudgetHDeg":55,"viewBudgetVDeg":30}"""

    /** An entity 2.5 m from the eye, [yawDeg] right and [pitchDeg] up of straight ahead, as a JSON position. */
    private fun entityAt(yawDeg: Double, pitchDeg: Double = 0.0): String {
        val y = Math.toRadians(yawDeg); val p = Math.toRadians(pitchDeg)
        fun n(v: Double) = String.format(java.util.Locale.ROOT, "%.4f", v)
        return "[${n(2.5 * kotlin.math.sin(y) * kotlin.math.cos(p))},${n(1.6 + 2.5 * kotlin.math.sin(p))},${n(-2.5 * kotlin.math.cos(y) * kotlin.math.cos(p))}]"
    }

    private fun besideCases(): List<CaseSpec> = listOf(
        // Outer edges, seen from the eye: the entity's half width (3.7 degrees at 2.5 m), the 2 degree gap, the card.
        besideCase("beside-anchor-sides", "The preferred side (right) when it fits; the other side when the right passes the 29.7 degree limit; " +
            "the row when neither fits; nothing for a lost fix",
            config = auraLimits,
            script = steps(
                card(0, entityAt(0.0), "0.4"), // outer 14.8 degrees on the right
                card(100, entityAt(20.0), "0.4"), // right 34.8, left 14.4
                card(200, entityAt(0.0), "1.4"), // 36.9 either side
                card(300, entityAt(0.0), "0.4", confidence = "LOST"),
                card(400, null, "0.4"),
            )) {
            require(it.col("placed") == listOf(true, true, true, false, false))
            require(it.col("onRight") == listOf(true, false, true, false, false))
            require(it.col("fallbackToRow") == listOf(false, false, true, false, false))
        },
        besideCase("beside-anchor-fov-known", "With the field of view known the limits are 29.7 across and 19.35 up and down: " +
            "a card reaching 28.6 degrees across fits, and so does one 17 degrees below a level gaze or 5 looking at the entity",
            config = auraLimits,
            script = steps(
                card(0, entityAt(0.0), "1.015"), card(100, entityAt(0.0, -12.0), "0.4", heightM = "0.437"),
                card(200, entityAt(0.0, -12.0), "0.4", heightM = "0.437", pitchDeg = -12),
            )) {
            require(it.col("fallbackToRow") == listOf(false, false, false) && it.col("onRight") == listOf(true, true, true))
        },
        besideCase("beside-anchor-fov-unknown", "Without a field of view half the view budget holds, 27.5 across and 15 up and down: " +
            "the same two cards fit on neither side and go to the row; looking at the entity the second fits",
            config = """{"viewBudgetHDeg":55,"viewBudgetVDeg":30}""",
            script = steps(
                card(0, entityAt(0.0), "1.015"), card(100, entityAt(0.0, -12.0), "0.4", heightM = "0.437"),
                card(200, entityAt(0.0, -12.0), "0.4", heightM = "0.437", pitchDeg = -12),
            )) {
            require(it.col("fallbackToRow") == listOf(true, true, false))
        },
    )

    private fun scriptCases(): List<CaseSpec> = anchorCases() + besideCases() + listOf(
        modalityCase("modality-hold-short", "The mouse keeps coming for 799 ms only: the hand stays active",
            script = steps(report(0, "HAND_POKE"), report(16, "HAND_POKE"), report(100, "MOUSE"), report(500, "MOUSE"), report(899, "MOUSE"))) {
            require(it.all { o -> o["active"] == "HAND_POKE" })
        },
        modalityCase("modality-hold-switch", "The mouse for 800 ms takes over; a hand report cancels its next change, which starts over",
            script = steps(
                report(0, "HAND_POKE"), report(100, "MOUSE"), report(500, "MOUSE"), report(900, "MOUSE"),
                report(1000, "HAND_RAYCAST"), report(1200, "MOUSE"), report(1900, "HAND_RAYCAST"), report(2000, "HAND_RAYCAST"),
                report(2700, "HAND_RAYCAST"),
            )) {
            require(it.col("active") == listOf("HAND_POKE", "HAND_POKE", "HAND_POKE", "MOUSE", "MOUSE", "MOUSE", "MOUSE", "MOUSE", "HAND_RAYCAST"))
        },
        modalityCase("modality-disabled", "Only the hand modalities enabled, hold 300 ms: the mouse is ignored, even first",
            config = """{"enabled":["HAND_POKE","HAND_RAYCAST"],"holdMs":300,"useHeadForGaze":false}""",
            script = steps(
                report(0, "MOUSE"), report(10, "HAND_POKE"), report(100, "MOUSE"), report(900, "MOUSE"),
                report(1000, "HAND_RAYCAST"), report(1299, "HAND_RAYCAST"), report(1300, "HAND_RAYCAST"),
            )) {
            require(it.first()["active"] == null && it.last()["active"] == "HAND_RAYCAST" && "MOUSE" !in it.col("active"))
        },
        modalityCase("modality-override", "An override wins over reports, which still switch underneath; null returns to the automatic choice",
            script = steps(
                report(0, "HAND_POKE"), override(10, "CONTROLLER"), report(100, "MOUSE"), report(900, "MOUSE"),
                override(950, null), override(1000, "VOICE"), report(1100, "HAND_POKE"), override(1200, null),
            )) {
            require(it.col("active") == listOf("HAND_POKE", "CONTROLLER", "CONTROLLER", "CONTROLLER", "MOUSE", "VOICE", "VOICE", "MOUSE"))
        },
        arbiterCase("arbiter-priority", "The hand menu (priority 10) takes the hand from an object hovered first, whatever the distances",
            script = steps(
                claim(0, "right", "object", 0, "1.5"), claim(1, "right", "menu", 10, "2.0"), claim(2, "right", "object", 0, "0.1"),
                frameFor(3, "object"), frameFor(4, "menu"),
            )) {
            require(it.col("result") == listOf(true, true, false, listOf("left"), listOf("left", "right")))
        },
        arbiterCase("arbiter-distance", "At equal priority the nearer target wins; a tie keeps the owner",
            script = steps(
                claim(0, "left", "far", 0, "2.0"), claim(1, "left", "near", 0, "1.2"), claim(2, "left", "far", 0, "2.0"),
                claim(3, "left", "far", 0, "1.2"), frameFor(4, "far"),
            )) {
            require(it.col("result") == listOf(true, true, false, false, listOf("right")) && it.last()["left"] == "near")
        },
        arbiterCase("arbiter-engaged", "An engaged owner keeps the hand against a higher priority until it claims again not engaged",
            script = steps(
                claim(0, "right", "object", 0, "1.5", engaged = true), claim(1, "right", "menu", 10, "0.3"),
                claim(2, "right", "object", 0, "1.5", engaged = true), claim(3, "right", "menu", 10, "0.3"),
                claim(4, "right", "object", 0, "1.5"), claim(5, "right", "menu", 10, "0.3"),
            )) {
            require(it.col("result") == listOf(true, false, true, false, true, true) && it.last()["right"] == "menu")
        },
        arbiterCase("arbiter-release-reset", "Release frees only the owner's hand; each hand has its own owner; reset frees both",
            script = steps(
                claim(0, "right", "object", 0, "1", engaged = true), release(1, "right", "menu"), release(2, "right", "object"),
                claim(3, "right", "menu", -5, "9"), claim(4, "left", "object", 0, "1"), frameFor(5, "object"),
                """{"t":6,"reset":true}""", frameFor(7, "object"),
            )) {
            require(it.col("right") == listOf("object", "object", null, "menu", "menu", "menu", null, null))
            require(it[5]["result"] == listOf("left") && it[7]["result"] == listOf("left", "right"))
        },
    )

    // ---- Flight sticks (toolkit-kit-game) ----

    /**
     * A flight pinch: closed to 16 mm by 250 ms, just past the 20 mm start, so closing further does not slide the pinch
     * point after the stick is placed (as fake hands with fixed fingertips do not); opened from 1100 ms.
     */
    private val flightGap = Track.gaps(150L to 0.045f, 250L to 0.016f, 1100L to 0.016f, 1300L to 0.045f)

    /** A left-hand stick dragged by [by] from 300 to 700 ms, held, and opened at 1100 ms. */
    private fun leftDrag(name: String, by: Vec3, noiseMm: Float = 0.3f, seed: Long = 61, lost: List<LongRange> = emptyList(), endMs: Long = 1500) =
        RecordingSpec(name, endMs, listOf(stickHand(L, drag(L, by), noiseMm = noiseMm, seed = seed, lost = lost, gap = flightGap)))

    private fun flightRecordings(): List<RecordingSpec> {
        val list = mutableListOf<RecordingSpec>()
        // The rules a two-hand flight game checks with fake hands: a slanted climb (20 degrees right, then left), a
        // slanted descent and a hovering hand's drift must not yaw; a sideways push only yaws.
        list += leftDrag("flight-slant-right", Vec3(0.022f, 0.06f, 0f), seed = 61)
        list += leftDrag("flight-slant-left", Vec3(-0.022f, 0.06f, 0f), seed = 72)
        list += leftDrag("flight-slant-down", Vec3(-0.016f, -0.045f, 0f), seed = 63)
        list += leftDrag("flight-drift", Vec3(0.014f, 0.003f, 0f), seed = 64)
        list += leftDrag("flight-sideways", Vec3(0.06f, 0.015f, 0f), seed = 65)
        list += leftDrag("flight-climb-yaw", Vec3(0.045f, 0.045f, 0f), seed = 66)
        // Letting go: the fingers open fast while the pinch point slides 2 cm up and right (60 Hz).
        val p = mirror(stickPalm, L)
        list += RecordingSpec("flight-release", 1100, listOf(stickHand(L,
            Track.moves(700L to p, 800L to p + Vec3(0.02f, 0.02f, 0f)),
            gap = Track.gaps(150L to 0.045f, 250L to 0.016f, 700L to 0.016f, 800L to 0.045f))), hz = 60)
        // Tracking lost while climbing: 200 ms (the stick carries on) and 500 ms (released; a new pinch is needed).
        list += leftDrag("flight-lost-short", Vec3(0f, 0.06f, 0f), noiseMm = 0f, lost = listOf(801L..999L))
        list += RecordingSpec("flight-lost-long", 2000, listOf(stickHand(L, drag(L, Vec3(0f, 0.06f, 0f)), lost = listOf(801L..1299L),
            gap = Track.gaps(150L to 0.045f, 250L to 0.016f, 1450L to 0.016f, 1600L to 0.045f, 1700L to 0.016f))))
        // The right hand forward and to the right, the left climbing and yawing, at irregular frame intervals.
        list += RecordingSpec("flight-right", 1500, listOf(stickHand(R, drag(R, Vec3(0.03f, 0f, -0.05f)), noiseMm = 0.3f, seed = 67, gap = flightGap)))
        list += RecordingSpec("flight-two-hands", 1500, listOf(
            stickHand(L, drag(L, Vec3(0.045f, 0.045f, 0f)), noiseMm = 0.3f, seed = 78, gap = flightGap),
            stickHand(R, drag(R, Vec3(0f, 0.004f, -0.05f)), noiseMm = 0.3f, seed = 69,
                gap = Track.gaps(200L to 0.045f, 300L to 0.016f, 1150L to 0.016f, 1350L to 0.045f)),
        ), irregularSeed = 70)
        return list
    }

    private fun throttle(o: Map<*, *>) = o["throttle"] as Double
    private fun yaw(o: Map<*, *>) = o["yaw"] as Double
    private fun pitch(o: Map<*, *>) = o["pitch"] as Double
    private fun roll(o: Map<*, *>) = o["roll"] as Double
    private fun List<Map<*, *>>.max(f: (Map<*, *>) -> Double) = maxOf { abs(f(it)) }

    private fun flightCase(name: String, recording: String, about: String, config: String = "{}", scene: String? = null, check: (List<Map<*, *>>) -> Unit) =
        CaseSpec(name, "$recording.jsonl", "flight-sticks", null, config, scene, about = about) { lines ->
            try { check(lines) } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("${e.message}; peaks: throttle ${lines.max(::throttle)}, yaw ${lines.max(::yaw)}, " +
                    "pitch ${lines.max(::pitch)}, roll ${lines.max(::roll)}")
            }
        }

    private fun flightCases(): List<CaseSpec> = listOf(
        flightCase("flight-slant-right", "flight-slant-right", "Mode2Hands, left hand up 6 cm and 2.2 cm right (20 degrees): it climbs and does not yaw") {
            require(it.max(::yaw) == 0.0 && it.max(::throttle) > 0.8)
        },
        flightCase("flight-slant-left", "flight-slant-left", "Up and 2.2 cm left: no yaw either way") {
            require(it.max(::yaw) == 0.0 && it.max(::throttle) > 0.8)
        },
        flightCase("flight-slant-down", "flight-slant-down", "Down 4.5 cm and 1.6 cm left: it descends without yawing") {
            require(it.max(::yaw) == 0.0 && it.minOf(::throttle) < -0.6)
        },
        flightCase("flight-drift", "flight-drift", "A hovering hand drifting 14 mm sideways and 3 mm up: inside the dead zones, nothing moves") {
            require(it.max(::yaw) == 0.0 && it.max(::throttle) == 0.0 && it.any { o -> o["left"] == true })
        },
        flightCase("flight-drift-linear", "flight-drift", "The same drift with yaw's dead zone at 8 mm and no cone: now it yaws (the dead zone is what holds it)",
            config = """{"yaw":{"deadZoneM":0.008,"crossCone":0}}""") {
            require(it.max(::yaw) > 0.02)
        },
        flightCase("flight-sideways", "flight-sideways", "Sideways 6 cm and 1.5 cm up: only yaw (about 0.68 with the expo), no throttle") {
            require(it.max(::throttle) == 0.0 && it.max(::yaw) in 0.6..0.75)
        },
        flightCase("flight-sideways-no-expo", "flight-sideways", "The same without expo: yaw is linear (about 0.82)", config = """{"yaw":{"expo":0}}""") {
            require(it.max(::yaw) in 0.78..0.86)
        },
        flightCase("flight-climb-yaw", "flight-climb-yaw", "Up and right 4.5 cm each: climbs and yaws together") {
            require(it.max(::yaw) > 0.2 && it.max(::throttle) > 0.5)
        },
        flightCase("flight-release", "flight-release", "Letting go while the pinch point slides 2 cm: the stick does not twist") {
            require(it.max(::yaw) == 0.0 && it.max(::throttle) < 0.02 && it.any { o -> o["left"] == true } && it.last()["left"] == false)
        },
        flightCase("flight-lost-short", "flight-lost-short", "Lost for 200 ms while climbing: throttle is 0 at once, the stick stays, and it climbs again when the hand is back") {
            val lost = it.filter { o -> (o["t"] as Double) in 801.0..999.0 }
            require(lost.isNotEmpty() && lost.all { o -> throttle(o) == 0.0 && o["left"] == true })
            require(it.filter { o -> (o["t"] as Double) in 1050.0..1100.0 }.all { o -> throttle(o) > 0.8 })
        },
        flightCase("flight-lost-long", "flight-lost-long", "Lost for 500 ms: released after the grace; back while still pinching, nothing until a new pinch") {
            val release = it.fallIndex("left")
            require((it[release]["t"] as Double) in 1101.0..1299.0) { "released at ${it[release]["t"]}" }
            require(it.filter { o -> (o["t"] as Double) in 1300.0..1600.0 }.all { o -> o["left"] == false && throttle(o) == 0.0 })
            require(it.any { o -> (o["t"] as Double) > 1750.0 && o["left"] == true })
        },
        flightCase("flight-right-radial", "flight-right", "Mode2Hands, right hand 5 cm forward and 3 cm right: radial, so the direction is kept (pitch about 0.83, roll about 0.5)") {
            val last = it.filter { o -> o["right"] == true }.last()
            require(pitch(last) in 0.78..0.88 && roll(last) in 0.45..0.55) { "radial $last" }
            require(it.max(::throttle) == 0.0 && it.max(::yaw) == 0.0)
        },
        flightCase("flight-right-per-axis", "flight-right", "The same with rightRadial null: each axis on its own (pitch about 0.81, roll about 0.42)",
            config = """{"rightRadial":null}""") {
            val last = it.filter { o -> o["right"] == true }.last()
            require(pitch(last) in 0.76..0.86 && roll(last) in 0.37..0.5) { "per axis $last" }
        },
        flightCase("flight-right-turned", "flight-right", "Radial in a right frame turned 90 degrees to the left (a map whose forward is the user's left): forward becomes right",
            scene = """{"rightFrame":[0,0,0,0,0.707107,0,0.707107]}""") {
            val last = it.filter { o -> o["right"] == true }.last()
            require(roll(last) in 0.78..0.88 && pitch(last) in -0.55..-0.45) { "turned $last" }
        },
        flightCase("flight-two-hands", "flight-two-hands", "Both hands at once, irregular frame intervals: climb and yaw on the left, forward on the right") {
            require(it.any { o -> o["left"] == true && o["right"] == true })
            require(it.max(::throttle) > 0.5 && it.max(::yaw) > 0.2 && it.max(::pitch) > 0.7 && it.max(::roll) < 0.1)
        },
    )

    private fun vec(o: Map<*, *>, key: String) = (o[key] as List<*>).map { it as Double }
    private fun dist(p: List<Double>) = Math.sqrt(p[0] * p[0] + (p[1] - 1.6) * (p[1] - 1.6) + p[2] * p[2])

    /** Checks across cases. */
    fun crossChecks(outputs: Map<String, List<Map<*, *>>>) {
        // Radial shaping keeps the drag's direction, so the minor axis keeps more than when shaped on its own.
        val radial = outputs.getValue("flight-right-radial").last { it["right"] == true }
        val perAxis = outputs.getValue("flight-right-per-axis").last { it["right"] == true }
        require(roll(radial) - roll(perAxis) > 0.03) { "radial roll ${roll(radial)} vs per-axis ${roll(perAxis)}" }
        for (hand in listOf("left", "right")) {
            val plain = outputs.getValue("pinch-basic").fallIndex(hand)
            val adaptive = outputs.getValue("pinch-adaptive").fallIndex(hand)
            require(adaptive < plain) { "$hand: the adaptive release ($adaptive) must come before the plain one ($plain)" }
        }
    }
}
