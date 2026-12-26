// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.anchors

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import kotlinx.coroutines.flow.StateFlow

/** Whether the runtime currently tracks an anchor. */
public enum class AnchorTracking {
    /** Tracked: the pose is current. */
    TRACKING,

    /** Tracking is lost for now (for example the room is too dark); it may come back. The pose is stale. */
    PAUSED,

    /** The anchor is gone (released, or the runtime gave up on it) and will not come back. */
    STOPPED,
}

/**
 * An anchor's latest report.
 *
 * @property tracking whether the pose is current.
 * @property pose where the anchor is (ActivitySpace); meaningful while [tracking] is [AnchorTracking.TRACKING].
 */
public data class AnchorState(val tracking: AnchorTracking, val pose: Pose3)

/** A point fixed in the world. The runtime re-poses it as its map of the room improves. */
public interface WorldAnchor {
    /** The anchor's state; a new value whenever its pose or tracking changes. */
    public val state: StateFlow<AnchorState>

    /** Frees the anchor. Its state turns [AnchorTracking.STOPPED]. Calling it again does nothing. */
    public fun release()
}

/**
 * Where a ray met a real (or simulated) surface.
 *
 * @property point the hit point (ActivitySpace).
 * @property normal the surface normal at the hit, unit length, pointing out of the surface.
 * @property distance the distance from the ray's origin, metres.
 */
public data class SurfaceHit(val point: Vec3, val normal: Vec3, val distance: Float)

/**
 * Creates world anchors and finds surfaces. Implementations: [InMemoryWorldAnchors] (tests, the sample, anything with
 * no XR session) and [ArCoreWorldAnchors] (ARCore for Jetpack XR). Poses and rays are in ActivitySpace.
 */
public interface WorldAnchors {
    /** An anchor at [pose], or null when the runtime cannot make one now (tracking lost, too many anchors). */
    public fun create(pose: Pose3): WorldAnchor?

    /** The nearest surface [ray] hits, or null when it hits none. */
    public fun hitTest(ray: Ray3): SurfaceHit?
}
