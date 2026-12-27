// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.anchors.WorldAnchors
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.exp
import kotlin.math.ln

/**
 * What every [PoseStep] of a [SolverChain] sees this frame.
 *
 * @property head the head pose (ActivitySpace); its position is the eye.
 * @property nowMs the caller's clock, milliseconds.
 */
public data class SolverFrame(val head: Pose3, val nowMs: Long)

/**
 * One placement rule in a [SolverChain]: takes the goal pose so far and returns a new one. A step is pure and does no
 * smoothing; the chain smooths once at its end.
 */
public fun interface PoseStep {
    /** The new goal pose for [goal] this [frame]. */
    public fun apply(goal: Pose3, frame: SolverFrame): Pose3
}

/** This step, then [next] on its result. */
public infix fun PoseStep.then(next: PoseStep): PoseStep {
    val first = this
    return PoseStep { goal, frame -> next.apply(first.apply(goal, frame), frame) }
}

/**
 * The built-in [PoseStep]s. For the lazy follow (stay put until the content drifts out of view) use [FollowSolver]
 * itself; [ConstantViewSize] returns a scale, not a pose, so it is called on its own.
 */
public object PoseSteps {
    /** The rest spot of [FollowSolver] for this head ([FollowSolver.target]); ignores the goal so far. */
    public fun followTarget(config: FollowConfig = FollowConfig()): PoseStep {
        val solver = FollowSolver(config)
        return PoseStep { _, frame -> solver.target(frame.head) }
    }

    /**
     * The goal moved along the line from the eye through it to [distanceM] from the eye (straight ahead of the head
     * when the goal is at the eye); its rotation is kept.
     */
    public fun fixedDistance(distanceM: Float): PoseStep = PoseStep { goal, frame ->
        val head = frame.head
        Pose3(PlacementGeometry.atDistance(head.position, goal.position, distanceM, head.forward), goal.rotation)
    }

    /**
     * The goal turned so its face (+Z) points at the eye, about +Y only when [yawOnly]; its position is kept, and so is
     * its rotation when it is at the eye.
     */
    public fun faceUser(yawOnly: Boolean = true): PoseStep = PoseStep { goal, frame ->
        val rotation = PlacementGeometry.faceToward(goal.position, frame.head.position, yawOnly, back = false)
        if (rotation == null) goal else Pose3(goal.position, rotation)
    }

    /**
     * The goal snapped onto the surface that a ray from the eye toward it meets (straight ahead of the head when the
     * goal is at the eye), posed by [SurfaceMagnetism.target] with [config]. With no surface within
     * [SurfaceMagnetismConfig.maxDistanceM] the goal passes through unchanged ([SurfaceMagnetismConfig.missDistanceM]
     * is not used); [SurfaceMagnetismConfig.halfLifeMs] is not used either, as the chain smooths at its end.
     */
    public fun surface(anchors: WorldAnchors, config: SurfaceMagnetismConfig = SurfaceMagnetismConfig()): PoseStep = PoseStep { goal, frame ->
        val eye = frame.head.position
        val toward = goal.position - eye
        val ray = Ray3.of(eye, if (toward.length < PlacementGeometry.MIN_M) frame.head.forward else toward)
        val hit = anchors.hitTest(ray)?.takeIf { it.distance <= config.maxDistanceM }
        if (hit == null) goal else SurfaceMagnetism.target(ray, hit, config) ?: goal
    }
}

/**
 * Placement rules run in order, then smoothed once: for example "the follow rest spot, at 1.2 m, snapped to a wall,
 * facing the user". Each [update] runs the steps from a start pose (the head by default) and eases the result toward
 * the new goal; smoothing only at the end avoids the lag that smoothing in every step would add up to.
 *
 * Pure maths on the caller's clock. The steps keep no state of their own beyond what they were built with.
 *
 * @param steps the steps, run first to last.
 * @property halfLifeMs smoothing: the gap to the goal halves every this many milliseconds; 0 snaps every frame.
 */
public class SolverChain(steps: List<PoseStep>, public var halfLifeMs: Float = 80f) {
    private val steps: List<PoseStep> = steps.toList()
    private var pose: Pose3? = null
    private var lastMs = 0L

    /**
     * Runs the steps from [start] with [frame] and returns the smoothed pose. The first call, and the first after
     * [reset], returns the goal as it is.
     */
    public fun update(frame: SolverFrame, start: Pose3 = frame.head): Pose3 {
        var goal = start
        for (i in steps.indices) goal = steps[i].apply(goal, frame)
        val current = pose
        val dt = (frame.nowMs - lastMs).coerceAtLeast(0L)
        lastMs = frame.nowMs
        if (current == null || halfLifeMs <= 0f) return goal.also { pose = it }
        val k = 1f - exp(-ln(2f) * dt / halfLifeMs)
        val p = current.position
        val g = goal.position
        val position = Vec3(p.x + (g.x - p.x) * k, p.y + (g.y - p.y) * k, p.z + (g.z - p.z) * k)
        return Pose3(position, SurfaceMagnetism.nlerp(current.rotation, goal.rotation, k)).also { pose = it }
    }

    /** Forgets the smoothed pose: the next [update] snaps to its goal. */
    public fun reset() {
        pose = null
    }
}
