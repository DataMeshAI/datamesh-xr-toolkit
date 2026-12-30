// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.RenderedPanel
import kotlin.math.acos

/**
 * Where the wearer's eye probably is, from the main panel as it is drawn ([RenderedPanel], ActivitySpace).
 *
 * The main panel is the one thing known to be in view at launch: the system puts it in front of the wearer. The
 * emulator's head pose is fixed and is not where its camera is, so content placed from it can land out of view. Content
 * placed from this eye stays between the panel and the viewer, in front of the panel.
 */
object ViewEstimate {
    /**
     * The eye's distance from the panel, per metre of the panel's drawn width. The system sizes the main panel to
     * fill most of the view; 0.55 is a little nearer than that, because content placed from an eye guessed too far
     * away can end up behind the real camera, while an eye guessed too near only makes content look a little
     * smaller.
     */
    const val EyeDistancePerWidth = 0.55f
    const val MinEyeDistanceM = 0.9f
    const val MaxEyeDistanceM = 2.5f

    /** A device head pose is trusted when the panel is this far ahead of it ... */
    val PlausibleDistanceM = 0.3f..4f

    /** ... and within this angle of where it looks. */
    const val PlausibleAngleDeg = 40f

    /** The estimated eye: on the panel's normal through its centre, upright, looking at the panel (-Z ahead). */
    fun eye(panel: RenderedPanel): Pose3 {
        val distance = (panel.widthM * EyeDistancePerWidth).coerceIn(MinEyeDistanceM, MaxEyeDistanceM)
        val normal = panel.pose.rotation.rotate(Vec3(0f, 0f, 1f))
        val flat = Vec3(normal.x, 0f, normal.z).normalized().takeIf { it.length > 0.5f } ?: Vec3(0f, 0f, 1f)
        val at = panel.pose.position + flat * distance
        return Pose3(at, Quat.lookRotation(-flat))
    }

    /**
     * Whether [head] (a device head pose) looks at [panel]: the panel is ahead within [PlausibleDistanceM] and
     * [PlausibleAngleDeg]. On a headset it is; on the emulator the fixed head pose usually is not.
     */
    fun plausible(head: Pose3, panel: RenderedPanel): Boolean {
        val toPanel = panel.pose.position - head.position
        val distance = toPanel.length
        if (distance !in PlausibleDistanceM) return false
        return angleDeg(head.forward, toPanel) <= PlausibleAngleDeg
    }

    /** The angle between two directions, in degrees. */
    fun angleDeg(a: Vec3, b: Vec3): Float {
        val cos = (a.normalized().dot(b.normalized())).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(cos).toDouble()).toFloat()
    }
}
