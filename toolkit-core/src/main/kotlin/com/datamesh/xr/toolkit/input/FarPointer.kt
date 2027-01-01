// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.PI
import kotlin.math.sqrt
import kotlin.math.tan

/*
 * Far pointing: a hand ray plus pinch selecting buttons on flat targets whose hit test the toolkit owns (the hand menu,
 * app-registered 3D panels or entities). It produces the same PokeResult as poke, so PressableButton and HandMenu draw
 * it without change. Panels shown by the system (SpatialPanel content) already get the system's ray and pinch: do not
 * register those here (see docs/far-interaction.md).
 */

/**
 * One flat target for [FarPointer]: buttons on a panel, in the panel's local frame (as for [PokeStateMachine]: origin at
 * the centre, x right, y up, +z out of the face toward the user).
 *
 * @property pose the panel's centre in ActivitySpace, +Z out of the face.
 * @property buttons the buttons on its face.
 * @property bounds the panel's whole face, or null. A ray that hits the face outside every button stops there (it does
 *   not reach targets behind) only when [bounds] is given.
 */
public data class FarTarget(val pose: Pose3, val buttons: List<PokeButton>, val bounds: RectM? = null)

/**
 * Tuning for [FarPointer]. Tune on your device.
 *
 * @property maxDistanceM targets farther along the ray than this are ignored, metres.
 * @property debounceMs after a click, no new press starts for this long.
 * @property ray the hand ray, for [FarPointer.update] with a hand.
 * @property pinch the pinch thresholds, for [FarPointer.update] with a hand.
 */
public data class FarPointerConfig(
    val maxDistanceM: Float = 10f,
    val debounceMs: Long = 250L,
    val ray: HandRayConfig = HandRayConfig(),
    val pinch: PinchConfig = PinchConfig(),
)

/**
 * Where a ray meets a target.
 *
 * @property target the index of the target in the list passed to [FarPointer.update].
 * @property button the index of the button under the ray, or null when the ray hits the target's bounds between buttons.
 * @property point the hit point in ActivitySpace (for drawing the ray's end or a cursor).
 * @property distanceM the distance from the ray's origin to [point], metres.
 */
public data class FarHit(val target: Int, val button: Int?, val point: Vec3, val distanceM: Float) {
    /**
     * The opaque entity ID of the hit target, from [entities] aligned with the targets passed to the hit test (entry
     * [target] is this hit's entity). Null when that entry is null or the list is shorter. Allocates nothing.
     */
    public fun entityIn(entities: List<String?>): String? = if (target >= 0 && target < entities.size) entities[target] else null
}

/**
 * The result of one [FarPointer.update].
 *
 * @property targets what each target's buttons should draw and which was clicked, by target index (the same
 *   [PokeResult] a [PokeStateMachine] gives, so components need no change).
 * @property ray the ray used, or null when there was none.
 * @property hit the nearest hit, or null.
 * @property pinching whether the hand pinches.
 */
public data class FarPointerResult(
    val targets: List<PokeResult>,
    val ray: Ray3? = null,
    val hit: FarHit? = null,
    val pinching: Boolean = false,
) {
    /** The click of this update as (target index, button index), or null. */
    public val clicked: Pair<Int, Int>? get() = targets.withIndex().firstNotNullOfOrNull { (i, r) -> r.clicked?.let { i to it } }
}

/**
 * Far pointing for one hand over any list of [FarTarget]s (use one instance per hand). Each update takes a ray and
 * whether the hand pinches, or a hand frame ([HandRay] and [PinchRecognizer] inside).
 *
 * Semantics (the click model of a pressable button, driven by pinch instead of depth):
 *  - The nearest front-facing hit within [FarPointerConfig.maxDistanceM] wins across all targets; a target's bounds
 *    block what is behind them. Hits from behind a face are ignored.
 *  - Hover: the enabled button under the ray is NEAR with proximity 1.
 *  - A pinch that STARTS on an enabled button presses it (PRESSED, depth 1), unless within
 *    [FarPointerConfig.debounceMs] of the previous click. A pinch already held when the ray arrives (or at the first
 *    update, or across [reset]) does nothing until it is released.
 *  - Releasing the pinch while the ray is still on the pressed button clicks it, once.
 *  - The ray leaving the pressed button, losing the ray or the hand, or a changed button list cancels the press: no
 *    click. Moving targets (a pose change) do not cancel. With [pressSlopDeg] above 0, the ray still counts as on the
 *    pressed button while it stays within that angle of the button's edges: closing and opening a pinch moves the
 *    ray a little. Only the button the pinch started on
 *    is ever pressed or clicked; once cancelled, a press stays cancelled until the pinch is released.
 *
 * A disabled button stays IDLE but still stops the ray.
 *
 * @param config the thresholds.
 */
public class FarPointer(private val config: FarPointerConfig = FarPointerConfig()) {
    private val handRay = HandRay(config.ray)
    private val pinch = PinchRecognizer(config.pinch)
    private val layout = TargetLayout()
    // Starts true so a pinch already held at the first update (or after reset) must be released before it can press.
    private var wasPinching = true
    private var pressed: Pair<Int, Int>? = null
    private var lastClickMs: Long? = null

    /**
     * How far the ray may leave the button a pinch pressed before the press cancels, as an angle seen from the eye,
     * degrees (0 or more, below 45). 0 (the default) cancels as soon as the ray leaves the button's face. The margin
     * around the button is this angle at the hit's distance from the head ([update] with a hand) or from the ray's
     * origin (the overload with a ray, which has no head). A starting value to tune on a device, not a measure of
     * pointing precision: about 1 degree covers the small slip of a ray as a pinch closes and opens. Within the
     * margin the ray may cross the gap onto a neighbour's edge; the press stays with the button it started on, and
     * the neighbour is neither lit nor clicked.
     */
    public var pressSlopDeg: Float = 0f
        set(value) {
            require(value >= 0f && value < 45f) { "pressSlopDeg must be in 0 until 45: $value" }
            field = value
            slopTan = tan(value * PI.toFloat() / 180f)
        }
    private var slopTan = 0f

    /** Feeds [hand] (the pointing hand) and the [head] pose: the ray comes from [HandRay], the pinch from [PinchRecognizer]. */
    public fun update(hand: HandFrame?, head: Pose3?, targets: List<FarTarget>, timeMs: Long): FarPointerResult {
        val ray = handRay.update(hand, head, timeMs)
        val pinching = pinch.update(hand)
        return update(ray, pinching, targets, timeMs, head?.position)
    }

    /** Feeds a [ray] (ActivitySpace, unit direction, or null for none), whether the hand is [pinching], the [targets] and the time. */
    public fun update(ray: Ray3?, pinching: Boolean, targets: List<FarTarget>, timeMs: Long): FarPointerResult =
        update(ray, pinching, targets, timeMs, null)

    /** [update] with the [eye] the press slop is measured from, or null for the ray's origin. */
    private fun update(ray: Ray3?, pinching: Boolean, targets: List<FarTarget>, timeMs: Long, eye: Vec3?): FarPointerResult {
        if (layout.update(targets)) pressed = null
        val idle = layout.idle
        if (ray == null) { pressed = null; wasPinching = pinching; return FarPointerResult(idle, pinching = pinching) }

        val hit = hitTest(ray, targets, config.maxDistanceM)
        val on = hit?.button?.takeIf { targets[hit.target].buttons[it].enabled }?.let { hit.target to it }
        val started = pinching && !wasPinching
        val released = !pinching && wasPinching
        wasPinching = pinching
        var clicked: Pair<Int, Int>? = null
        val p = pressed
        if (p != null) {
            // Still on the pressed button: on its face, or (with a slop) within the margin around it, even where that
            // margin reaches a neighbour's edge.
            val kept = on == p || withinSlop(ray, targets[p.first], p.second, eye)
            if (!kept) pressed = null
            else if (released) { clicked = p; pressed = null; lastClickMs = timeMs }
        } else if (started && on != null && !debouncing(timeMs)) {
            pressed = on
        }

        // While a press holds, only its button is lit; otherwise the enabled button under the ray hovers.
        val held = pressed
        val lit = held ?: on
        val c = clicked
        if (lit == null && c == null) return FarPointerResult(idle, ray, hit, pinching)
        val visual = if (held != null) PressVisual(PressPhase.PRESSED, 1f, 1f) else PressVisual(PressPhase.NEAR, 1f, 0f)
        val results = idle.mapIndexed { i, r ->
            val v = if (lit != null && i == lit.first) r.visuals.toMutableList().also { it[lit.second] = visual } else r.visuals
            PokeResult(v, c?.takeIf { it.first == i }?.second)
        }
        return FarPointerResult(results, ray, hit, pinching)
    }

    /**
     * Whether [ray] meets [target]'s face within [pressSlopDeg] of button [button]'s edges, seen from [eye] (or the
     * ray's origin). Scalar maths only: it allocates nothing (the same result as `ray.toLocal(target.pose)`).
     */
    private fun withinSlop(ray: Ray3, target: FarTarget, button: Int, eye: Vec3?): Boolean {
        if (slopTan <= 0f) return false
        val q = target.pose.rotation
        val o = ray.origin; val d = ray.direction; val c = target.pose.position
        // The ray in the target's frame: the inverse rotation of the origin's offset and of the direction.
        val ox = inv(q, 0, o.x - c.x, o.y - c.y, o.z - c.z); val oy = inv(q, 1, o.x - c.x, o.y - c.y, o.z - c.z)
        val oz = inv(q, 2, o.x - c.x, o.y - c.y, o.z - c.z)
        val dx = inv(q, 0, d.x, d.y, d.z); val dy = inv(q, 1, d.x, d.y, d.z); val dz = inv(q, 2, d.x, d.y, d.z)
        if (oz <= 0f || dz >= 0f) return false
        val t = -oz / dz
        if (t > config.maxDistanceM) return false
        val x = ox + dx * t
        val y = oy + dy * t
        val dist = if (eye == null) t else {
            val ex = o.x + d.x * t - eye.x; val ey = o.y + d.y * t - eye.y; val ez = o.z + d.z * t - eye.z
            sqrt(ex * ex + ey * ey + ez * ez)
        }
        val m = dist * slopTan
        val r = target.buttons[button].rect
        return x >= r.left - m && x <= r.right + m && y >= r.bottom - m && y <= r.top + m
    }

    /** Component [axis] of ([vx], [vy], [vz]) turned by the inverse of [q] (the formula of `Quat.rotate`). */
    private fun inv(q: Quat, axis: Int, vx: Float, vy: Float, vz: Float): Float {
        val qx = -q.x; val qy = -q.y; val qz = -q.z; val qw = q.w
        val tx = (qy * vz - qz * vy) * 2f
        val ty = (qz * vx - qx * vz) * 2f
        val tz = (qx * vy - qy * vx) * 2f
        return when (axis) {
            0 -> vx + tx * qw + (qy * tz - qz * ty)
            1 -> vy + ty * qw + (qz * tx - qx * tz)
            else -> vz + tz * qw + (qx * ty - qy * tx)
        }
    }

    /**
     * Drops any press in progress (no click) and the ray smoothing, for example when the targets hide. A pinch held
     * across the reset must be released before it can press again.
     */
    public fun reset() { pressed = null; wasPinching = true; handRay.reset() }

    private fun debouncing(timeMs: Long) = lastClickMs?.let { timeMs - it < config.debounceMs } == true

    /** Ray-target geometry. */
    public companion object {
        /**
         * The nearest front-facing hit of [ray] (unit direction) on [targets] within [maxDistanceM]: a button, or a target's bounds
         * between buttons. Null when nothing is hit.
         */
        public fun hitTest(ray: Ray3, targets: List<FarTarget>, maxDistanceM: Float = Float.MAX_VALUE): FarHit? {
            var best: FarHit? = null
            targets.forEachIndexed { i, target ->
                val local = ray.toLocal(target.pose)
                // Front faces only: the ray starts in front of the face (+z) and travels into it.
                if (local.origin.z <= 0f || local.direction.z >= 0f) return@forEachIndexed
                val t = -local.origin.z / local.direction.z
                if (t > maxDistanceM || (best != null && t >= best!!.distanceM)) return@forEachIndexed
                val p = local.at(t)
                val button = target.buttons.indexOfFirst { it.rect.contains(p.x, p.y) }.takeIf { it >= 0 }
                if (button != null || target.bounds?.contains(p.x, p.y) == true) best = FarHit(i, button, ray.at(t), t)
            }
            return best
        }
    }
}

/**
 * The button lists of a frame's targets, kept between updates so that an unchanged layout costs no new lists, and the
 * all-idle results for it (immutable, so they are shared by every update until the layout changes).
 */
internal class TargetLayout {
    private var buttons: List<List<PokeButton>> = emptyList()

    /** One idle [PokeResult] per target. */
    var idle: List<PokeResult> = emptyList()
        private set

    /** Takes [targets]' button lists; true when they differ from the previous update's (compared by value). */
    fun update(targets: List<FarTarget>): Boolean {
        if (targets.size == buttons.size) {
            var same = true
            for (i in targets.indices) if (targets[i].buttons != buttons[i]) { same = false; break }
            if (same) return false
        }
        buttons = targets.map { it.buttons }
        idle = targets.map { t -> PokeResult(List(t.buttons.size) { PressVisual.IDLE }) }
        return true
    }
}
