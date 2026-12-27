// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

/**
 * Bridges short tracking losses: hand tracking often drops a hand for a few frames (fast motion, the hand at the edge
 * of view). [update] keeps reporting "tracked" for up to [graceMs] after the last tracked frame, so a gesture in
 * progress need not end on a blink. Use one per hand. Time is the caller's millisecond clock.
 *
 * ```kotlin
 * val grace = TrackingGrace()
 * val stillThere = grace.update(frame.right?.tracked == true, frame.timeMs)
 * ```
 *
 * @property graceMs how long a lost hand still counts as tracked, milliseconds.
 */
public class TrackingGrace(public var graceMs: Long = 300) {
    // A primitive and a flag, not a Long?: a boxed time would allocate on every tracked frame.
    private var lastTrackedMs = 0L
    private var seen = false

    /** Feeds whether the hand is [tracked] at [timeMs]; true while it is tracked or lost for at most [graceMs]. */
    public fun update(tracked: Boolean, timeMs: Long): Boolean {
        if (tracked) { lastTrackedMs = timeMs; seen = true; return true }
        if (!seen) return false
        return timeMs - lastTrackedMs <= graceMs
    }

    /** Forgets the last tracked time: the next untracked update reports false. */
    public fun reset() { seen = false }
}
