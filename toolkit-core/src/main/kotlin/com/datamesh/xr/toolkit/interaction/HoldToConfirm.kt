// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.interaction

/**
 * Tuning for [HoldToConfirm].
 *
 * @property holdMs how long the control must be held down to confirm, milliseconds. A starting point; tune it with
 *   your users.
 */
public data class HoldConfig(val holdMs: Long = 600)

/**
 * What a [HoldToConfirm] reports.
 *
 * @property progress 0..1, how much of the hold is done (0 when not pressed; stays 1 after confirming until the
 *   press ends). Show it as the control's [InteractionState.selectedness].
 * @property fired true on the one update that confirms, once per press.
 */
public data class HoldState(val progress: Float, val fired: Boolean)

/**
 * Hold to confirm, for actions that must not happen by accident: the control has to stay pressed for
 * [HoldConfig.holdMs] before it fires, once per press. Releasing early cancels. Feed it any "pressed" signal (a
 * button's pressed state, a pinch) every frame; time is the caller's millisecond clock.
 *
 * Wrap the control's click instead of running it directly, and show the progress through
 * [InteractionState.selectedness], as dwell does. A pressed button draws its selectedness as the fill of its face, so
 * the face fills while the user holds; toolkit-ui's `XrDwellRing(progress)` can add a ring:
 *
 * ```kotlin
 * val hold = remember { HoldToConfirm() }
 * // Every frame, with the button's merged state (a poke, a pinch):
 * val h = hold.update(pressed = state.pressed, timeMs = frame.timeMs)
 * if (h.fired) command.onClick()
 * PressableButton(command, state.copy(selectedness = h.progress))
 * ```
 *
 * The click the button itself reports on release is ignored: only [HoldState.fired] runs the action.
 *
 * @property config the tuning; may be replaced between updates.
 */
public class HoldToConfirm(public var config: HoldConfig = HoldConfig()) {
    private var startMs: Long? = null
    private var done = false

    /** Feeds whether the control is [pressed] at [timeMs] and returns the hold state. */
    public fun update(pressed: Boolean, timeMs: Long): HoldState {
        if (!pressed) { startMs = null; done = false; return RELEASED }
        val start = startMs ?: timeMs.also { startMs = it }
        val elapsed = timeMs - start
        val holdMs = config.holdMs
        val progress = when {
            done -> 1f
            holdMs <= 0L -> 1f
            else -> (elapsed.toFloat() / holdMs.toFloat()).coerceIn(0f, 1f)
        }
        val fired = !done && elapsed >= holdMs
        if (fired) done = true
        return HoldState(progress, fired)
    }

    /** Cancels a hold in progress; the next pressed update starts a new one. */
    public fun reset() { startMs = null; done = false }

    private companion object {
        /** The result while not pressed (immutable, so one instance serves every frame). */
        val RELEASED = HoldState(0f, false)
    }
}
