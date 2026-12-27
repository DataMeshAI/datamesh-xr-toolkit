// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3

/*
 * Eye gaze as an optional input for dwell. ARCore for Jetpack XR 1.0 exposes the eyes (`androidx.xr.arcore.Eye`, with
 * `Config.eyeTracking` and the EYE_TRACKING_FINE / EYE_TRACKING_COARSE permissions), on devices that have eye
 * tracking. The toolkit takes eye gaze through the small EyeGazeSource interface, so the dwell logic stays pure and an
 * app (or a later toolkit adapter) supplies the device side. With no source, or one that is not available, everything
 * falls back to head gaze.
 */

/**
 * One eye as an eye tracker reports it.
 *
 * @property pose the eye's pose (ActivitySpace); the gaze runs along its -Z.
 * @property open whether the eye is open; a closed eye gives no gaze.
 * @property tracked whether the tracker has the eye now.
 */
public data class EyeSample(val pose: Pose3, val open: Boolean = true, val tracked: Boolean = true)

/**
 * A source of eye gaze, for example one reading ARCore for Jetpack XR's `Eye.left(session)` / `Eye.right(session)`
 * and combining them with [EyeGaze.ray]. Gaze from it drives the same dwell as head gaze ([HeadGazeDwell.update] with
 * a ray) and is reported as [com.datamesh.xr.toolkit.interaction.InteractorKind.GAZE_DWELL].
 *
 * Implementations report [available] false, rather than failing, when the permission is missing, the device has no
 * eye tracking, or the session refused it; callers then fall back to head gaze ([EyeGaze.pick]).
 */
public interface EyeGazeSource {
    /** Whether eye gaze can be read now (permission granted, device support, session configured). */
    public val available: Boolean

    /** The current gaze ray (ActivitySpace, unit direction), or null when the eyes are not known this frame. */
    public fun gaze(): Ray3?
}

/** Pure eye-gaze helpers. */
public object EyeGaze {
    /**
     * The combined gaze of two eyes: from the midpoint of the usable eyes along their mean -Z. An eye that is missing,
     * closed or not tracked is left out; with one usable eye its own ray is returned; with none, null.
     */
    public fun ray(left: EyeSample?, right: EyeSample?): Ray3? {
        val usable = listOfNotNull(left, right).filter { it.open && it.tracked }
        if (usable.isEmpty()) return null
        val origin = usable.map { it.pose.position }.reduce { a, b -> a + b } * (1f / usable.size)
        val dir = usable.map { it.pose.forward }.reduce { a, b -> a + b }
        if (dir.length < 1e-4f) return null
        return Ray3(origin, dir.normalized())
    }

    /**
     * The ray to dwell with: eye gaze from [source] when it is available and has a ray this frame, otherwise head gaze
     * from [head] ([HeadGazeDwell.ray]), otherwise null.
     */
    public fun pick(source: EyeGazeSource?, head: Pose3?): Ray3? =
        source?.takeIf { it.available }?.gaze() ?: head?.let { HeadGazeDwell.ray(it) }
}
