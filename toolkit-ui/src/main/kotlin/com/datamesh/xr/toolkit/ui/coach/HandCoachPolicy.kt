// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.coach

/**
 * When the hand coach shows. The defaults are starting points: tune them with your users.
 *
 * @property firstUseDelayMs on first use, how long after start the coach waits before it shows, ms.
 * @property idleMs after first use, how long with no tracked hand and no interaction before it shows again, ms.
 * @property maxDismissals after this many dismissals the coach never shows again (0 = never show it).
 */
public data class HandCoachConfig(
    val firstUseDelayMs: Long = 1_500,
    val idleMs: Long = 20_000,
    val maxDismissals: Int = 2,
)

/**
 * Decides when to show the hand coach ([XrHandCoach]), on a clock you pass in (milliseconds, any monotonic origin).
 *
 * - First use: the coach shows [HandCoachConfig.firstUseDelayMs] after start and stays until the user interacts or
 *   dismisses it. A tracked hand alone does not hide it: the user has not done the gesture yet.
 * - Later: it shows again after [HandCoachConfig.idleMs] with no tracked hand and no interaction, and hides as soon as
 *   a hand is tracked, the user interacts, or dismisses it.
 * - After [HandCoachConfig.maxDismissals] dismissals it never shows again.
 *
 * Call [update] once per frame (or per hand frame) and [onInteraction] when the user presses, pinches or pokes
 * something. To remember across sessions, store [dismissals] and [firstUse] and pass them back in.
 *
 * @param config the timing.
 * @param startMs the clock now.
 * @param dismissals dismissals so far (from an earlier session).
 * @param firstUse whether the user has never interacted (from an earlier session).
 */
public class HandCoachPolicy(
    private val config: HandCoachConfig = HandCoachConfig(),
    startMs: Long,
    dismissals: Int = 0,
    firstUse: Boolean = true,
) {
    private val startMs = startMs
    private var lastActivityMs = startMs

    /** How many times the coach was dismissed. */
    public var dismissals: Int = dismissals
        private set

    /** True until the user first interacts or dismisses the coach. */
    public var firstUse: Boolean = firstUse
        private set

    /** Whether the coach should show, as of the last call. */
    public var visible: Boolean = false
        private set

    /** Whether the coach is retired: dismissed [HandCoachConfig.maxDismissals] times. */
    public val retired: Boolean get() = dismissals >= config.maxDismissals

    /** Advances to [nowMs]; [handTracked] is whether any hand is tracked now. Returns [visible]. */
    public fun update(nowMs: Long, handTracked: Boolean): Boolean {
        if (handTracked && !firstUse) lastActivityMs = nowMs
        visible = when {
            retired -> false
            firstUse -> nowMs - startMs >= config.firstUseDelayMs
            else -> nowMs - lastActivityMs >= config.idleMs
        }
        return visible
    }

    /** The user interacted (pressed, poked, pinched, spoke a command): hides the coach and restarts the idle time. */
    public fun onInteraction(nowMs: Long) {
        firstUse = false
        lastActivityMs = nowMs
        visible = false
    }

    /** The user dismissed the coach: hides it, counts the dismissal and restarts the idle time. */
    public fun dismiss(nowMs: Long) {
        dismissals++
        onInteraction(nowMs)
    }
}
