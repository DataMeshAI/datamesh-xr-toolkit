// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.anchors.AnchorTracking
import com.datamesh.xr.toolkit.anchors.SurfaceHit
import com.datamesh.xr.toolkit.anchors.WorldAnchor
import com.datamesh.xr.toolkit.anchors.WorldAnchors
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.cos

/**
 * Thresholds for [TapToPlace]. Starting points to tune on a device.
 *
 * @property defaultDistanceM with no surface hit (or one farther than [maxHitDistanceM]), the preview floats this far
 *   along the ray, metres.
 * @property maxHitDistanceM surfaces farther than this are ignored, metres.
 * @property surfaceOffsetM the preview sits this far off the surface, along its normal, metres.
 * @property floorMaxTiltDeg a surface whose normal is within this angle of +Y counts as a floor or table top: content
 *   stands upright on it, facing the ray's origin. Steeper surfaces count as walls: content lies flat against them.
 */
public data class TapToPlaceConfig(
    val defaultDistanceM: Float = 1.5f,
    val maxHitDistanceM: Float = 8f,
    val surfaceOffsetM: Float = 0.01f,
    val floorMaxTiltDeg: Float = 30f,
)

/**
 * Tap to place: content previews where a ray meets a surface (or floats at a fixed distance when nothing is hit), the
 * wearer confirms, and it is anchored in the world there.
 *
 * Phases: [Phase.IDLE] -> [start] -> [Phase.PLACING] (call [aim] with the ray every frame) -> [confirm] ->
 * [Phase.PLACED] (call [update] every frame for the world-locked pose). [cancel] while placing goes back to where the
 * content was before [start] (its old anchor, if any). [clear] releases the anchor. The input is only a [Ray3] (from a
 * hand, the head or a controller) and the confirm call, so any pointer or gesture can drive it.
 *
 * @param anchors makes the anchor on confirm and runs the hit tests.
 * @param config the placement thresholds (see [TapToPlace.config]).
 * @param lockConfig how the placed content follows its anchor.
 */
public class TapToPlace(
    private val anchors: WorldAnchors,
    config: TapToPlaceConfig = TapToPlaceConfig(),
    lockConfig: WorldLockConfig = WorldLockConfig(),
) {
    /** The placement thresholds. */
    public var config: TapToPlaceConfig = config

    /** Where tap to place is. */
    public enum class Phase {
        /** Nothing placed. */
        IDLE,

        /** Previewing along a ray, waiting for [confirm]. */
        PLACING,

        /** Anchored in the world. */
        PLACED,
    }

    /** The current phase. */
    public var phase: Phase = Phase.IDLE
        private set

    /** The world lock holding placed content at its anchor. */
    public val lock: WorldLock = WorldLock(lockConfig)

    /** The surface the last [aim] hit, or null (none, or not placing). */
    public var surface: SurfaceHit? = null
        private set

    private var preview: Pose3? = null

    /**
     * The anchor holding placed content: made by [confirm], kept while placing again until the next [confirm], released
     * by [clear]. Null before the first placement. With [com.datamesh.xr.toolkit.anchors.ArCoreWorldAnchors], pass it
     * to `anchorSpace(anchor)` to render the content on Jetpack XR's anchor instead of setting [pose] every frame.
     */
    public var anchor: WorldAnchor? = null
        private set

    /** The content's pose: the preview while placing, the world-locked pose once placed, else null. */
    public val pose: Pose3?
        get() = when (phase) {
            Phase.IDLE -> null
            Phase.PLACING -> preview
            Phase.PLACED -> lock.pose
        }

    /** The anchor's tracking once placed (held at the last pose while not [AnchorTracking.TRACKING]), else null. */
    public val tracking: AnchorTracking? get() = if (phase == Phase.PLACED) lock.tracking else null

    /** Enters [Phase.PLACING]. The previous anchor (if any) is kept until [confirm], so [cancel] can return to it. */
    public fun start() {
        if (phase == Phase.PLACING) return
        phase = Phase.PLACING
        preview = null
        surface = null
    }

    /** While placing: moves the preview to where [ray] points and returns it. Otherwise returns [pose] unchanged. */
    public fun aim(ray: Ray3): Pose3? {
        if (phase != Phase.PLACING) return pose
        val hit = anchors.hitTest(ray)?.takeIf { it.distance <= config.maxHitDistanceM }
        surface = hit
        return previewPose(ray, hit, config).also { preview = it }
    }

    /**
     * While placing, after at least one [aim]: anchors the content at the preview and enters [Phase.PLACED], releasing
     * the previous anchor. Returns false (and stays placing) when there is no preview yet or the runtime cannot make
     * an anchor now.
     */
    public fun confirm(nowMs: Long): Boolean {
        if (phase != Phase.PLACING) return false
        val at = preview ?: return false
        val made = anchors.create(at) ?: return false
        anchor?.release()
        anchor = made
        lock.reset()
        lock.update(made.state.value, nowMs)
        phase = Phase.PLACED
        surface = null
        return true
    }

    /** While placing: drops the preview and returns to [Phase.PLACED] (old anchor) or [Phase.IDLE]. */
    public fun cancel() {
        if (phase != Phase.PLACING) return
        phase = if (anchor != null) Phase.PLACED else Phase.IDLE
        preview = null
        surface = null
    }

    /** Once placed: re-reads the anchor and returns the world-locked pose. Otherwise returns [pose]. */
    public fun update(nowMs: Long): Pose3? {
        val a = anchor
        if (phase == Phase.PLACED && a != null) lock.update(a.state.value, nowMs)
        return pose
    }

    /** Releases the anchor and returns to [Phase.IDLE]. */
    public fun clear() {
        anchor?.release()
        anchor = null
        lock.reset()
        preview = null
        surface = null
        phase = Phase.IDLE
    }

    /** Pure helpers. */
    public companion object {
        /**
         * The preview pose for [ray] and the surface it [hit] (or null): on a floor or table, upright and facing the
         * ray's origin; on a wall, flat against it (its face, +Z, along the normal); with no hit,
         * [TapToPlaceConfig.defaultDistanceM] along the ray, upright and facing the origin.
         */
        public fun previewPose(ray: Ray3, hit: SurfaceHit?, config: TapToPlaceConfig = TapToPlaceConfig()): Pose3 {
            if (hit == null) return FollowSolver.facing(ray.at(config.defaultDistanceM), ray.origin)
            // Use the face the ray came from, whichever way the provider's normal points.
            val n = hit.normal.normalized().let { if ((it dot ray.direction) > 0f) -it else it }
            val at = hit.point + n * config.surfaceOffsetM
            val floorLike = (n dot Vec3.UP) >= cos(CardPlacement.rad(config.floorMaxTiltDeg))
            return if (floorLike) FollowSolver.facing(at, ray.origin) else Pose3(at, Quat.lookRotation(-n))
        }
    }
}
