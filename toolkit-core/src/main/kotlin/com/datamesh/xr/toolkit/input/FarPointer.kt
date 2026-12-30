// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3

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
 *    click. Moving targets (a pose change) do not cancel.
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

    /** Feeds [hand] (the pointing hand) and the [head] pose: the ray comes from [HandRay], the pinch from [PinchRecognizer]. */
    public fun update(hand: HandFrame?, head: Pose3?, targets: List<FarTarget>, timeMs: Long): FarPointerResult {
        val ray = handRay.update(hand, head, timeMs)
        val pinching = pinch.update(hand)
        return update(ray, pinching, targets, timeMs)
    }

    /** Feeds a [ray] (ActivitySpace, unit direction, or null for none), whether the hand is [pinching], the [targets] and the time. */
    public fun update(ray: Ray3?, pinching: Boolean, targets: List<FarTarget>, timeMs: Long): FarPointerResult {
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
            if (on != p) pressed = null
            else if (released) { clicked = p; pressed = null; lastClickMs = timeMs }
        } else if (started && on != null && !debouncing(timeMs)) {
            pressed = on
        }

        if (on == null) return FarPointerResult(idle, ray, hit, pinching)
        val visual = if (pressed == on) PressVisual(PressPhase.PRESSED, 1f, 1f) else PressVisual(PressPhase.NEAR, 1f, 0f)
        val results = idle.mapIndexed { i, r ->
            val v = if (i == on.first) r.visuals.toMutableList().also { it[on.second] = visual } else r.visuals
            PokeResult(v, clicked?.takeIf { it.first == i }?.second)
        }
        return FarPointerResult(results, ray, hit, pinching)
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
