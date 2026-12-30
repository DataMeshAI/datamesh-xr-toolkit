// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sim

import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3

/** How [SimTargetSweep] reaches a target. */
public enum class SimTargetKind {
    /** A press with the right index finger along the face's normal. */
    POKE,

    /** The right hand aims its far ray at the target, pinches and lets go. */
    FAR,

    /** The left palm up (the hand menu shows), then a press with the right index finger. */
    HAND_MENU,
}

/**
 * One target for [SimTargetSweep].
 *
 * @property id names the target; the sweep's `step` returns the ID of the target a frame triggered.
 * @property kind how to reach it.
 * @property locate where it is now: its centre in ActivitySpace with +Z out of its face (toward the user), or null when
 *   it is not shown. A hand-menu button is located after the palm is up, as the menu follows the hand.
 */
public class SimTarget(public val id: String, public val kind: SimTargetKind, public val locate: () -> Pose3?)

/** What [SimTargetSweep] found for one target. */
public enum class SimSweepOutcome {
    /** Triggered exactly once, and nothing else was. */
    ONCE,

    /** Nothing was triggered. */
    MISSED,

    /** Another target was triggered. */
    WRONG_TARGET,

    /** Triggered more than once by one press. */
    REPEATED,

    /** [SimTarget.locate] gave no place: the target is not shown (a hand menu that does not open, for example). */
    NOT_SHOWN,
}

/**
 * The sweep's result for one target.
 *
 * @property id the target's ID.
 * @property outcome what happened.
 * @property triggered every ID `step` returned while the target was pressed, in order.
 */
public class SimSweepResult internal constructor(
    public val id: String,
    public val outcome: SimSweepOutcome,
    public val triggered: List<String>,
) {
    override fun toString(): String = "$id: $outcome" + if (triggered.isEmpty()) "" else " $triggered"
}

/**
 * The full simulated-hand check, for CI and debug builds only (toolkit-sim is `debugImplementation`): drives
 * [SimulatedHandSource] over a list of targets in virtual time and reports, for each, whether one press triggered it
 * exactly once. It pokes each [SimTargetKind.POKE] target, aims and pinches at each [SimTargetKind.FAR] one, and raises
 * the left palm for the [SimTargetKind.HAND_MENU] ones. Feed each frame to your engines in `step` and return the ID
 * of the target it triggered, if any.
 *
 * It is the end-to-end form of toolkit-render's geometry probe (`XrUiProbe`), which uses ideal synthetic frames and
 * runs in release builds: the sweep uses the simulated hand model, its timing and its far ray. Neither tests how real
 * hands feel.
 *
 * @param head the head pose, fixed during the sweep.
 * @param config the simulated hands' placement and timing.
 */
public class SimTargetSweep(private val head: Pose3 = HeadPose.DEFAULT, private val config: SimHandConfig = SimHandConfig()) {
    private var now = 0L
    private val hands = SimulatedHandSource(headPose = { head }, config = config, clock = { now })

    /** Sweeps [targets] in order, feeding every frame to [step]; returns one result per target. */
    public fun run(targets: List<SimTarget>, step: (HandsFrame) -> String?): List<SimSweepResult> {
        val out = ArrayList<SimSweepResult>(targets.size)
        val seen = ArrayList<String>()
        fun advance(ms: Long) {
            val end = now + ms
            while (now < end) {
                now += config.tickMs
                hands.tick()
                step(hands.frames.value)?.let { seen += it }
            }
        }
        // The hands start away from the targets, as when a view is shown (engines made for it wait for that).
        advance(REST_MS)
        var palmUp = false
        for (t in targets) {
            seen.clear()
            if (t.kind == SimTargetKind.HAND_MENU && !palmUp) { hands.palmUp(HandSide.LEFT); advance(SETTLE_MS); palmUp = true }
            if (t.kind != SimTargetKind.HAND_MENU && palmUp) { hands.hide(HandSide.LEFT); advance(REST_MS); palmUp = false }
            seen.clear()
            val pose = t.locate()
            if (pose == null) { out += SimSweepResult(t.id, SimSweepOutcome.NOT_SHOWN, emptyList()); continue }
            val normal = pose.rotation.rotate(BACK)
            when (t.kind) {
                SimTargetKind.POKE, SimTargetKind.HAND_MENU -> { hands.press(HandSide.RIGHT, pose.position, normal); advance(PRESS_MS) }
                SimTargetKind.FAR -> {
                    hands.aimAt(HandSide.RIGHT, pose.position)
                    advance(AIM_MS)
                    hands.pinch(HandSide.RIGHT, true)
                    advance(AIM_MS)
                    hands.pinch(HandSide.RIGHT, false)
                    advance(AIM_MS)
                }
            }
            hands.hide(HandSide.RIGHT)
            advance(REST_MS)
            val self = seen.count { it == t.id }
            val other = seen.firstOrNull { it != t.id }
            val outcome = when {
                other != null -> SimSweepOutcome.WRONG_TARGET
                self == 0 -> SimSweepOutcome.MISSED
                self > 1 -> SimSweepOutcome.REPEATED
                else -> SimSweepOutcome.ONCE
            }
            out += SimSweepResult(t.id, outcome, seen.toList())
        }
        hands.hideAll()
        advance(REST_MS)
        return out
    }

    private companion object {
        val BACK = Vec3(0f, 0f, 1f)
    }
}

private const val SETTLE_MS = 1500L
private const val PRESS_MS = 1200L
private const val AIM_MS = 400L
private const val REST_MS = 500L
