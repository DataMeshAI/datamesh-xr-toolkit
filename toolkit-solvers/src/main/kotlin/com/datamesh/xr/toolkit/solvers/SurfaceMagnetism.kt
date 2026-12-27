// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.anchors.SurfaceHit
import com.datamesh.xr.toolkit.anchors.WorldAnchors
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/** How [SurfaceMagnetism] turns content on the surface it snaps to. */
public enum class MagnetismOrientation {
    /** As [TapToPlace] does: upright and facing the ray's origin on floors and table tops, flat against walls. */
    AUTO,

    /** Faces the ray's origin fully, tilting up or down to look at it. */
    FACE_USER,

    /** Faces the ray's origin, turned about +Y only (stays upright). */
    KEEP_UPRIGHT,

    /** Lies flat on the surface: its face (+Z) along the surface normal. */
    ALIGN_TO_SURFACE,
}

/**
 * Thresholds for [SurfaceMagnetism]. Starting points to tune on a device.
 *
 * @property surfaceOffsetM the content sits this far off the surface, along its normal, metres.
 * @property maxDistanceM surfaces farther along the ray than this are ignored, metres.
 * @property orientation how the content turns on the surface.
 * @property missDistanceM with no surface hit, the content floats this far along the ray (facing its origin, upright);
 *   null keeps it where it last was.
 * @property halfLifeMs smoothing: the gap to the target pose halves every this many milliseconds; 0 snaps at once.
 * @property floorMaxTiltDeg for [MagnetismOrientation.AUTO]: a surface whose normal is within this angle of +Y counts
 *   as a floor or table top.
 */
public data class SurfaceMagnetismConfig(
    val surfaceOffsetM: Float = 0.01f,
    val maxDistanceM: Float = 8f,
    val orientation: MagnetismOrientation = MagnetismOrientation.AUTO,
    val missDistanceM: Float? = null,
    val halfLifeMs: Float = 60f,
    val floorMaxTiltDeg: Float = 30f,
)

/**
 * Snaps content onto the surface a ray meets (a head-gaze ray, a hand ray), continuously: a cursor, a label stuck to a
 * wall, a preview that slides over tables. The concept matches MRTK3's SurfaceMagnetism solver; the rules here are this
 * toolkit's own. Surfaces come from the anchors layer ([WorldAnchors.hitTest]: ARCore planes on a device,
 * [com.datamesh.xr.toolkit.anchors.InMemoryWorldAnchors] with simulated planes in tests). It makes no anchors: to fix
 * the content where it is, use [TapToPlace] or [WorldAnchors.create].
 *
 * Pure maths on a caller's clock: call [update] once per frame with the ray.
 *
 * Panels: to put a panel on a real wall or table, prefer Jetpack XR's own anchorable placement (SceneCore
 * `MovableComponent.createAnchorable` with `AnchorPlacement.createForPlanes`, the component Compose for XR's
 * anchorable modifier is built on): the wearer drags the panel with the system gesture and the system snaps and
 * anchors it. Use this class for 3D entities, custom-drawn content, and content that should slide over surfaces
 * following a ray with no drag. See docs/placement.md, "Jetpack XR or the toolkit".
 *
 * @param anchors runs the hit tests.
 * @param config the thresholds (see [SurfaceMagnetism.config]).
 */
public class SurfaceMagnetism(
    private val anchors: WorldAnchors,
    config: SurfaceMagnetismConfig = SurfaceMagnetismConfig(),
) {
    /** The thresholds. */
    public var config: SurfaceMagnetismConfig = config

    /** The content's smoothed pose after the last [update], or null before the first hit (or float). */
    public var pose: Pose3? = null
        private set

    /** The surface the last [update] hit, or null. */
    public var surface: SurfaceHit? = null
        private set

    private var lastMs: Long? = null

    /** Advances to [nowMs] with [ray] (ActivitySpace, unit direction); returns the content's pose (null: nothing yet). */
    public fun update(ray: Ray3, nowMs: Long): Pose3? {
        val hit = anchors.hitTest(ray)?.takeIf { it.distance <= config.maxDistanceM }
        surface = hit
        val goal = target(ray, hit, config) ?: return pose
        val current = pose
        val last = lastMs
        lastMs = nowMs
        if (current == null || last == null || config.halfLifeMs <= 0f) return goal.also { pose = it }
        val dt = (nowMs - last).coerceAtLeast(0L)
        val k = 1f - exp(-ln(2f) * dt / config.halfLifeMs)
        val p = current.position + (goal.position - current.position) * k
        return Pose3(p, nlerp(current.rotation, goal.rotation, k)).also { pose = it }
    }

    /** Forgets the pose and the smoothing: the next [update] snaps. */
    public fun reset() {
        pose = null
        surface = null
        lastMs = null
    }

    /** Pure helpers. */
    public companion object {
        /**
         * The unsmoothed pose for [ray] and the surface it [hit]: on the surface (offset along the normal on the side
         * the ray came from) turned as [SurfaceMagnetismConfig.orientation] says. With no hit, floating
         * [SurfaceMagnetismConfig.missDistanceM] along the ray, or null when that is null.
         */
        public fun target(ray: Ray3, hit: SurfaceHit?, config: SurfaceMagnetismConfig = SurfaceMagnetismConfig()): Pose3? {
            if (hit == null) return config.missDistanceM?.let { FollowSolver.facing(ray.at(it), ray.origin) }
            if (config.orientation == MagnetismOrientation.AUTO) {
                return TapToPlace.previewPose(ray, hit, TapToPlaceConfig(surfaceOffsetM = config.surfaceOffsetM, floorMaxTiltDeg = config.floorMaxTiltDeg))
            }
            // The face the ray came from, whichever way the provider's normal points.
            val n = hit.normal.normalized().let { if ((it dot ray.direction) > 0f) -it else it }
            val at = hit.point + n * config.surfaceOffsetM
            val rotation = when (config.orientation) {
                MagnetismOrientation.FACE_USER -> (at - ray.origin).let { if (it.length < 1e-4f) Quat.IDENTITY else Quat.lookRotation(it) }
                MagnetismOrientation.KEEP_UPRIGHT -> FollowSolver.facing(at, ray.origin).rotation
                else -> {
                    // On a floor or ceiling +Y has no meaning: point the content's up away from the viewer instead.
                    val flat = Vec3(ray.direction.x, 0f, ray.direction.z)
                    val up = if (abs(n dot Vec3.UP) > 0.99f && flat.length > 1e-4f) flat else Vec3.UP
                    Quat.lookRotation(-n, up)
                }
            }
            return Pose3(at, rotation)
        }

        /** Normalised linear interpolation between unit quaternions, along the shorter arc. */
        internal fun nlerp(a: Quat, b: Quat, t: Float): Quat {
            val s = if (a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w < 0f) -1f else 1f
            val x = a.x + (b.x * s - a.x) * t
            val y = a.y + (b.y * s - a.y) * t
            val z = a.z + (b.z * s - a.z) * t
            val w = a.w + (b.w * s - a.w) * t
            val len = sqrt(x * x + y * y + z * z + w * w)
            return if (len < 1e-6f) b else Quat(x / len, y / len, z / len, w / len)
        }
    }
}
