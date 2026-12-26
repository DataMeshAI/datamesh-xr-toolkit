// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.anchors

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A flat patch standing in for a detected plane (a floor, a table, a wall). A hit counts when it lies within
 * [halfExtentM] of [centre] along each world axis (exact for axis-aligned planes, which is all a simulation needs).
 *
 * @property centre the patch's centre (ActivitySpace).
 * @property normal its normal, pointing out of the surface (normalised when hit-tested).
 * @property halfExtentM half the patch's side, metres; [Float.POSITIVE_INFINITY] for an unbounded plane.
 */
public data class SimPlane(val centre: Vec3, val normal: Vec3, val halfExtentM: Float = Float.POSITIVE_INFINITY)

/**
 * [WorldAnchors] with no runtime: anchors stay exactly where they were made, and hit tests run against [planes]. Use it
 * in tests and on devices or screens with no XR session. [move] and [setTracking] simulate the runtime re-posing an
 * anchor or losing it.
 *
 * @param planes the surfaces [hitTest] sees (see [InMemoryWorldAnchors.planes]).
 * @param available whether [create] succeeds (see [InMemoryWorldAnchors.available]).
 */
public class InMemoryWorldAnchors(
    planes: List<SimPlane> = emptyList(),
    available: Boolean = true,
) : WorldAnchors {
    /** The surfaces [hitTest] sees. */
    public var planes: List<SimPlane> = planes

    /** Whether [create] succeeds; false simulates tracking being unavailable. */
    public var available: Boolean = available

    private val live = mutableListOf<Anchor>()

    /** The anchors made and not yet released. */
    public val anchors: List<WorldAnchor> get() = live.toList()

    override fun create(pose: Pose3): WorldAnchor? {
        if (!available) return null
        return Anchor(pose).also { live += it }
    }

    override fun hitTest(ray: Ray3): SurfaceHit? = planes.mapNotNull { hit(ray, it) }.minByOrNull { it.distance }

    /** Moves [anchor] to [pose], as the runtime does when its map improves. */
    public fun move(anchor: WorldAnchor, pose: Pose3) {
        val a = anchor as? Anchor ?: return
        if (a.flow.value.tracking != AnchorTracking.STOPPED) a.flow.value = a.flow.value.copy(pose = pose)
    }

    /** Sets [anchor]'s tracking (for example [AnchorTracking.PAUSED] to simulate lost tracking). */
    public fun setTracking(anchor: WorldAnchor, tracking: AnchorTracking) {
        val a = anchor as? Anchor ?: return
        a.flow.value = a.flow.value.copy(tracking = tracking)
        if (tracking == AnchorTracking.STOPPED) live -= a
    }

    private fun hit(ray: Ray3, plane: SimPlane): SurfaceHit? {
        val n = plane.normal.normalized()
        val t = ray.intersectPlane(plane.centre, n) ?: return null
        val p = ray.at(t)
        val off = p - plane.centre
        val inPlane = off - n * (off dot n)
        if (maxOf(abs(inPlane.x), abs(inPlane.y), abs(inPlane.z)) > plane.halfExtentM) return null
        return SurfaceHit(p, n, t)
    }

    private inner class Anchor(pose: Pose3) : WorldAnchor {
        val flow = MutableStateFlow(AnchorState(AnchorTracking.TRACKING, pose))
        override val state: StateFlow<AnchorState> = flow.asStateFlow()
        override fun release() {
            if (flow.value.tracking == AnchorTracking.STOPPED) return
            flow.value = flow.value.copy(tracking = AnchorTracking.STOPPED)
            live -= this
        }
    }
}
