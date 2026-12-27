// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3

/*
 * Head-gaze dwell: look at a button and hold the look to select it, hands free. The ray is the head's forward (no eye
 * tracking). It works on the same FarTarget list as FarPointer and produces the same PokeResult per target, so
 * PressableButton and HandMenu draw it without change.
 */

/**
 * Tuning for [DwellTimer] and [HeadGazeDwell]. Starting points to tune on a device.
 *
 * @property dwellMs how long the look must stay on a button to select it, milliseconds.
 * @property cooldownMs after a selection, no new dwell starts for this long, milliseconds.
 * @property graceMs looking off a button for less than this (head jitter, a blink of tracking) keeps its progress;
 *   the progress does not advance meanwhile, milliseconds.
 * @property hitRadiusM once the look is on a button, it stays on it while the ray is within this distance outside the
 *   button's edge (so small head tremor does not drop it), metres.
 * @property maxDistanceM targets farther along the ray than this are ignored, metres.
 */
public data class DwellConfig(
    val dwellMs: Long = 1_000L,
    val cooldownMs: Long = 500L,
    val graceMs: Long = 150L,
    val hitRadiusM: Float = 0.01f,
    val maxDistanceM: Float = 10f,
)

/**
 * The dwell timer on its own, over any keys (a button, an entity, a list row): feed it what the look is on each frame
 * and it says how far the dwell is and when it fires. Pure, on the caller's clock.
 *
 * Semantics:
 *  - Progress runs from 0 to 1 over [DwellConfig.dwellMs] while the same key is fed.
 *  - A different key starts over at once. No key (null) for up to [DwellConfig.graceMs] holds the progress; longer
 *    drops it.
 *  - At 1 it fires once. It does not fire again on the same key until the look leaves it (beyond the grace) and comes
 *    back, and no key starts a new dwell within [DwellConfig.cooldownMs] of a fire.
 *
 * @param config the thresholds.
 */
public class DwellTimer(private val config: DwellConfig = DwellConfig()) {
    /**
     * The timer after an [update].
     *
     * @property key what the look is on (kept through the grace time), or null.
     * @property progress 0..1 toward selecting [key].
     * @property fired true on the one update that selects [key].
     */
    public data class State(val key: Any? = null, val progress: Float = 0f, val fired: Boolean = false)

    private var key: Any? = null
    private var accumulatedMs = 0L
    // A primitive and a flag, not a Long?: a boxed time would allocate on every update.
    private var lastMs = 0L
    private var hasLastMs = false
    private var offSinceMs: Long? = null
    private var done = false
    private var lastFireMs: Long? = null

    /** Feeds what the look is on now ([on], or null for nothing) at [timeMs]. */
    public fun update(on: Any?, timeMs: Long): State {
        val dt = if (hasLastMs) (timeMs - lastMs).coerceAtLeast(0L) else 0L
        lastMs = timeMs; hasLastMs = true
        if (on == null) {
            val since = offSinceMs ?: timeMs.also { offSinceMs = it }
            if (key != null && timeMs - since < config.graceMs) return State(key, progress())
            clear()
            return NOTHING
        }
        // Back from a look away within the grace: the time away does not count.
        val returning = offSinceMs != null
        offSinceMs = null
        if (on != key) {
            clear()
            key = on
            return State(key, 0f)
        }
        if (done || cooling(timeMs)) return State(key, progress())
        // Only the time after the cool-down ended counts.
        val counted = if (returning) 0L else dt
        accumulatedMs += lastFireMs?.let { minOf(counted, timeMs - (it + config.cooldownMs)) } ?: counted
        if (accumulatedMs >= config.dwellMs) {
            done = true
            lastFireMs = timeMs
            return State(key, 1f, fired = true)
        }
        return State(key, progress())
    }

    /** Drops the dwell in progress (the cool-down still runs). */
    public fun reset() {
        clear()
        hasLastMs = false
        offSinceMs = null
    }

    private fun clear() {
        key = null
        accumulatedMs = 0L
        done = false
    }

    private fun cooling(timeMs: Long) = lastFireMs?.let { timeMs - it < config.cooldownMs } == true

    private fun progress(): Float =
        if (done) 1f else if (config.dwellMs <= 0L) 0f else (accumulatedMs.toFloat() / config.dwellMs).coerceIn(0f, 1f)

    private companion object {
        /** The result with nothing looked at (immutable, so one instance serves every frame). */
        val NOTHING = State()
    }
}

/**
 * The result of one [HeadGazeDwell.update].
 *
 * @property targets what each target's buttons should draw and which was selected, by target index (the [PokeResult]
 *   shape of poke and [FarPointer]): the button under the look is NEAR with proximity 1 and depth = dwell progress.
 * @property ray the head ray used, or null when there was no head pose.
 * @property hit the nearest hit, or null.
 * @property dwelling the button the look is on as (target index, button index), or null.
 * @property progress 0..1 toward selecting [dwelling] (draw it with a dwell ring).
 */
public data class DwellResult(
    val targets: List<PokeResult>,
    val ray: Ray3? = null,
    val hit: FarHit? = null,
    val dwelling: Pair<Int, Int>? = null,
    val progress: Float = 0f,
) {
    /** The selection of this update as (target index, button index), or null. */
    public val clicked: Pair<Int, Int>? get() = targets.withIndex().firstNotNullOfOrNull { (i, r) -> r.clicked?.let { i to it } }
}

/**
 * Head-gaze dwell over any list of [FarTarget]s: the ray from the head (its forward, [HeadPose]) picks the button, a
 * [DwellTimer] selects it after [DwellConfig.dwellMs]. The hit test is [FarPointer.hitTest] (nearest front face wins;
 * a target's bounds block what is behind them). A disabled button stops the ray but never dwells. A changed button
 * list, like a lost head pose beyond the grace time, drops the dwell.
 *
 * @param config the thresholds.
 */
public class HeadGazeDwell(private val config: DwellConfig = DwellConfig()) {
    private val timer = DwellTimer(config)
    private val layout = TargetLayout()
    private var current: Pair<Int, Int>? = null

    /** Feeds the [head] pose (ActivitySpace, or null when unknown), the [targets] and the time. */
    public fun update(head: Pose3?, targets: List<FarTarget>, timeMs: Long): DwellResult =
        update(head?.let { ray(it) }, targets, timeMs)

    /** Feeds a gaze [ray] (unit direction, or null), the [targets] and the time. */
    public fun update(ray: Ray3?, targets: List<FarTarget>, timeMs: Long): DwellResult {
        if (layout.update(targets)) { timer.reset(); current = null }
        val idle = layout.idle
        val hit = ray?.let { FarPointer.hitTest(it, targets, config.maxDistanceM) }
        var on = hit?.button?.takeIf { targets[hit.target].buttons[it].enabled }?.let { hit.target to it }
        // Sticky: the button already dwelt on keeps the look while the ray is within the hit radius of its edge.
        val held = current
        if (ray != null && held != null && on != held && (hit == null || hit.button == null) && near(ray, targets, held)) on = held
        val s = timer.update(on, timeMs)
        @Suppress("UNCHECKED_CAST")
        val at = s.key as? Pair<Int, Int>
        current = at
        if (at == null) return DwellResult(idle, ray, hit)
        val visual = PressVisual(PressPhase.NEAR, 1f, s.progress)
        val results = idle.mapIndexed { i, r ->
            if (i != at.first) r
            else PokeResult(r.visuals.toMutableList().also { it[at.second] = visual }, if (s.fired) at.second else null)
        }
        return DwellResult(results, ray, hit, at, s.progress)
    }

    /** Drops any dwell in progress. */
    public fun reset() { timer.reset(); current = null }

    private fun near(ray: Ray3, targets: List<FarTarget>, at: Pair<Int, Int>): Boolean {
        val t = targets.getOrNull(at.first) ?: return false
        val b = t.buttons.getOrNull(at.second)?.takeIf { it.enabled } ?: return false
        val local = ray.toLocal(t.pose)
        if (local.origin.z <= 0f || local.direction.z >= 0f) return false
        val p = local.at(-local.origin.z / local.direction.z)
        val r = config.hitRadiusM
        return RectM(b.rect.left - r, b.rect.bottom - r, b.rect.right + r, b.rect.top + r).contains(p.x, p.y)
    }

    /** Head-ray geometry. */
    public companion object {
        /** The head-gaze ray: from the eye along the head's forward. */
        public fun ray(head: Pose3): Ray3 = Ray3(HeadPose.eye(head), HeadPose.forward(head))
    }
}
