// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Smoothing of a grabbed object's motion ([ObjectManipulator.smoothing]): a One-Euro filter (Casiez, Roussel and
 * Vogel, CHI 2012) on the object's position, rotation and scale. While the hands move slowly the cut-off frequency is
 * low and tracking jitter is filtered out; as they move faster it rises, so a quick move lags little. Each channel's
 * cut-off is `minCutoffHz + beta * speed`, with the speed itself low-passed at [derivativeCutoffHz]. The filter runs
 * on the frames' timestamps, so it behaves the same at any frame rate.
 *
 * It also bridges short gaps in hand tracking: a holding hand that loses tracking for at most [trackingGraceMs] keeps
 * holding (its last grip is used), instead of letting go and having to be pinched again.
 *
 * The defaults are starting points to tune on a device: [ObjectManipulator.smoothing] is null (no smoothing) unless
 * you set it.
 *
 * @property positionMinCutoffHz the position's cut-off at rest, hertz. Lower is steadier and lags more.
 * @property positionBeta how much the position's cut-off rises per metre per second of speed.
 * @property rotationMinCutoffHz the rotation's cut-off at rest, hertz.
 * @property rotationBeta how much the rotation's cut-off rises per radian per second.
 * @property scaleMinCutoffHz the scale's cut-off at rest, hertz.
 * @property scaleBeta how much the scale's cut-off rises per unit of relative scale change per second.
 * @property derivativeCutoffHz the cut-off of the speed estimates, hertz.
 * @property trackingGraceMs how long a holding hand may lose tracking and still hold, milliseconds; 0 lets go at once.
 */
public data class ManipulationSmoothing(
    val positionMinCutoffHz: Float = 1.0f,
    val positionBeta: Float = 10f,
    val rotationMinCutoffHz: Float = 1.0f,
    val rotationBeta: Float = 1.5f,
    val scaleMinCutoffHz: Float = 1.0f,
    val scaleBeta: Float = 3f,
    val derivativeCutoffHz: Float = 1.0f,
    val trackingGraceMs: Long = 150L,
)

/**
 * The One-Euro filter of [ManipulationSmoothing] on a [ManipulationTransform]. Primitive state only, so a frame
 * allocates nothing but its result.
 */
internal class TransformFilter {
    private var primed = false
    private var lastMs = 0L
    private var px = 0f; private var py = 0f; private var pz = 0f
    private var vx = 0f; private var vy = 0f; private var vz = 0f
    private var qx = 0f; private var qy = 0f; private var qz = 0f; private var qw = 1f
    private var angularSpeed = 0f
    private var s = 1f
    private var scaleSpeed = 0f

    /** Starts again from [t] at [timeMs]: the next [filter] eases from there. */
    fun reset(t: ManipulationTransform, timeMs: Long) {
        val p = t.pose.position; val q = t.pose.rotation
        px = p.x; py = p.y; pz = p.z
        qx = q.x; qy = q.y; qz = q.z; qw = q.w
        s = t.scale
        vx = 0f; vy = 0f; vz = 0f; angularSpeed = 0f; scaleSpeed = 0f
        lastMs = timeMs
        primed = true
    }

    /** Forgets the state: the next [filter] returns its input. */
    fun clear() { primed = false }

    /** The filtered transform for [raw] at [timeMs]. */
    fun filter(raw: ManipulationTransform, timeMs: Long, c: ManipulationSmoothing): ManipulationTransform {
        val dtMs = timeMs - lastMs
        // Not started, or a gap long enough that easing would only drag the object behind: take the input.
        if (!primed || dtMs > MaxGapMs) { reset(raw, timeMs); return raw }
        if (dtMs <= 0L) return current()
        val dt = dtMs / 1000f
        lastMs = timeMs
        val ad = alpha(dt, c.derivativeCutoffHz)
        // Position: the velocity low-passed, then the cut-off from its magnitude.
        val p = raw.pose.position
        vx += ad * ((p.x - px) / dt - vx); vy += ad * ((p.y - py) / dt - vy); vz += ad * ((p.z - pz) / dt - vz)
        val ap = alpha(dt, c.positionMinCutoffHz + c.positionBeta * sqrt(vx * vx + vy * vy + vz * vz))
        px += ap * (p.x - px); py += ap * (p.y - py); pz += ap * (p.z - pz)
        // Rotation: the angle to the input over the time, low-passed; then a normalised blend along the shorter arc.
        val q = raw.pose.rotation
        var dot = qx * q.x + qy * q.y + qz * q.z + qw * q.w
        val sign = if (dot < 0f) -1f else 1f
        dot = min(abs(dot), 1f)
        angularSpeed += ad * (2f * acos(dot) / dt - angularSpeed)
        val ar = alpha(dt, c.rotationMinCutoffHz + c.rotationBeta * angularSpeed)
        val nx = qx + (q.x * sign - qx) * ar; val ny = qy + (q.y * sign - qy) * ar
        val nz = qz + (q.z * sign - qz) * ar; val nw = qw + (q.w * sign - qw) * ar
        val n = sqrt(nx * nx + ny * ny + nz * nz + nw * nw)
        if (n > 1e-6f) { qx = nx / n; qy = ny / n; qz = nz / n; qw = nw / n } else { qx = q.x; qy = q.y; qz = q.z; qw = q.w }
        // Scale: the speed relative to the size, so a large object and a small one are smoothed alike.
        val rs = raw.scale
        scaleSpeed += ad * (abs(rs - s) / (dt * maxOf(s, 1e-4f)) - scaleSpeed)
        val asc = alpha(dt, c.scaleMinCutoffHz + c.scaleBeta * scaleSpeed)
        s += asc * (rs - s)
        return current()
    }

    private fun current() = ManipulationTransform(Pose3(Vec3(px, py, pz), Quat(qx, qy, qz, qw)), s)

    private companion object {
        /** A gap between frames longer than this restarts the filter, milliseconds. */
        const val MaxGapMs = 250L

        /** The blend factor of a first-order low-pass at [cutoffHz] over [dt] seconds. */
        fun alpha(dt: Float, cutoffHz: Float): Float {
            if (cutoffHz <= 0f) return 0f
            val tau = 1f / (2f * PI.toFloat() * cutoffHz)
            return 1f / (1f + tau / dt)
        }
    }
}
