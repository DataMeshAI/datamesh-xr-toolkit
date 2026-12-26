// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.math.Pose3

/**
 * Where a near menu is: following the wearer ([FollowSolver]) or pinned in place. Pinning keeps the menu at the pose it
 * had (in ActivitySpace); unpinning lets it follow again from there, so it only moves once it leaves the view cone or
 * the distance band. [moveTo] (a grab) pins it where it was dropped.
 *
 * Pure state on a caller's clock: call [update] once per frame.
 *
 * @param config the follow thresholds.
 * @param pinned whether the menu starts pinned.
 */
public class NearMenuPlacement(config: FollowConfig = FollowConfig(), pinned: Boolean = false) {
    /** The follow behaviour used while not pinned. */
    public val follow: FollowSolver = FollowSolver(config)

    /** Whether the menu is pinned in place. */
    public var pinned: Boolean = pinned
        private set

    /** The menu's pose after the last [update], or null before the first. */
    public val pose: Pose3? get() = follow.pose

    /** Pins the menu ([value] true) or lets it follow ([value] false) from where it is. */
    public fun setPinned(value: Boolean) {
        pinned = value
    }

    /** Flips [pinned]; returns the new value. */
    public fun togglePin(): Boolean {
        pinned = !pinned
        return pinned
    }

    /** Puts the menu at [pose] (a drag ended there) and pins it. */
    public fun moveTo(pose: Pose3, nowMs: Long) {
        follow.hold(pose, nowMs)
        pinned = true
    }

    /** Advances to [nowMs] with the head at [head]; returns the menu's pose. A pinned menu stays put. */
    public fun update(head: Pose3, nowMs: Long): Pose3 {
        val current = follow.pose
        if (pinned && current != null) {
            follow.hold(current, nowMs)
            return current
        }
        return follow.update(head, nowMs)
    }
}
