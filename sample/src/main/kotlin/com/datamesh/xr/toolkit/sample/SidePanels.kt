// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The main panel as drawn: its centre pose in ActivitySpace (+Z toward the viewer) and its size, metres. */
internal data class MainPanel(val pose: Pose3, val widthM: Float, val heightM: Float) {
    /**
     * Whether this differs from [other] (or [other] is null) by more than 2 cm in place or size or about 1 degree in
     * turn: panels placed beside the main panel are placed again, as when the system finishes resizing or moving it.
     */
    fun movedFrom(other: MainPanel?): Boolean {
        if (other == null) return true
        val r = pose.rotation; val o = other.pose.rotation
        val dot = abs(r.x * o.x + r.y * o.y + r.z * o.z + r.w * o.w)
        return pose.position.distanceTo(other.pose.position) > 0.02f || abs(widthM - other.widthM) > 0.02f ||
            abs(heightM - other.heightM) > 0.02f || dot < 0.99996f
    }
}

/** Which side of the main panel a secondary panel goes on. */
internal enum class Side { LEFT, RIGHT }

/**
 * Where the device pages put their secondary panels: beside the main panel, never in front of it. A panel hangs off the
 * main panel's left or right edge, [GapM] out, turned [TurnDeg] toward the viewer like the leaf of a folding screen,
 * its top [belowTopM] under the main panel's top edge. Everything is in the main panel's upright frame (its heading,
 * ignoring tilt), so the slots follow the main panel wherever the system or the wearer puts it, and a viewer in front of
 * the main panel sees every slot outside its edges: a slot lies wholly beyond the edge and no farther than the main
 * panel, so it projects beyond the edge.
 *
 * Slots are in the main panel's frame only, not the head's: a head pose that is off (an emulator's, or one taken while
 * the wearer looked elsewhere) cannot put a panel in front of the main panel. Panels made for arm's reach are drawn at
 * a scale for the slot's distance instead.
 *
 * Pure geometry: the unit tests check the no-overlap rule.
 */
internal object SidePanels {
    /** Space between the main panel's edge and a side panel, metres. */
    const val GapM = 0.08f

    /** How far a side panel is turned toward the viewer, degrees. */
    const val TurnDeg = 25f

    /** Vertical space between two panels stacked in one slot, metres. */
    const val StackGapM = 0.04f

    /** [main]'s upright frame: its centre, turned to its heading (its +Z flattened onto the floor). */
    fun upright(main: Pose3): Pose3 {
        val n = main.rotation.rotate(Vec3(0f, 0f, 1f))
        val flat = Vec3(n.x, 0f, n.z).normalized().let { if (it == Vec3.ZERO) Vec3(0f, 0f, 1f) else it }
        // lookRotation points -Z along its argument, so pass the direction away from the viewer.
        return Pose3(main.position, Quat.lookRotation(-flat))
    }

    /**
     * The pose of a [widthM] x [heightM] panel on [side] of [main], its top edge [belowTopM] below the main panel's top
     * edge.
     */
    fun pose(main: MainPanel, side: Side, widthM: Float, heightM: Float, belowTopM: Float = 0f): Pose3 {
        val frame = upright(main.pose)
        val s = if (side == Side.RIGHT) 1f else -1f
        val t = (TurnDeg * PI / 180.0).toFloat()
        val hinge = main.widthM / 2 + GapM
        // The panel's centre, half its width along its own turned x axis from the hinge line.
        val local = Vec3(s * (hinge + widthM / 2 * cos(t)), main.heightM / 2 - belowTopM - heightM / 2, widthM / 2 * sin(t))
        // Right side: turned about +Y by -t, so its face (+Z) leans toward the main panel's centre line.
        val turn = Quat.axisAngle(Vec3.UP, -s * t)
        return Pose3(frame.transformPoint(local), frame.rotation * turn)
    }

    /** The pose for a panel stacked under one of height [aboveM] placed with [aboveBelowTopM] on the same side. */
    fun below(main: MainPanel, side: Side, widthM: Float, heightM: Float, aboveM: Float, aboveBelowTopM: Float = 0f): Pose3 =
        pose(main, side, widthM, heightM, aboveBelowTopM + aboveM + StackGapM)

    /**
     * A panel made for arm's reach ([widthM] x [heightM], seen from [distanceM]) beside [main] as the eye at [eye] sees
     * it: laid out in the slot at its size scaled to the slot's distance, then pulled along the line of sight to
     * [distanceM] and turned to face the eye. It covers the slot's place in view, so it stays clear of the main panel,
     * and can be poked or grabbed directly. Null when [eye] is not in front of the main panel (0.3 m to 4 m out along
     * its face), as with an emulator's head: then use [pose].
     */
    fun near(main: MainPanel, eye: Vec3?, side: Side, widthM: Float, heightM: Float, distanceM: Float, belowTopM: Float = 0f): Pose3? {
        if (eye == null || upright(main.pose).inverseTransformPoint(eye).z !in 0.3f..4f) return null
        // The slot's distance depends on its size; a few steps settle it. 15 % extra covers the panel facing the eye
        // where the slot is turned.
        var k = eye.distanceTo(main.pose.position) / distanceM * 1.15f
        var slot = pose(main, side, widthM * k, heightM * k, belowTopM)
        repeat(3) {
            k = eye.distanceTo(slot.position) / distanceM * 1.15f
            slot = pose(main, side, widthM * k, heightM * k, belowTopM)
        }
        val ray = (slot.position - eye).normalized()
        val flat = Vec3(ray.x, 0f, ray.z).normalized().let { if (it == Vec3.ZERO) Vec3.FORWARD else it }
        return Pose3(eye + ray * distanceM, Quat.lookRotation(flat))
    }

    /**
     * Where [point] (ActivitySpace) falls on the plane of [main], as seen from [eye]: the main panel's local x and y in
     * metres, or null when the point is not between the eye and the panel's plane or beyond it.
     */
    fun projectOnto(main: MainPanel, eye: Vec3, point: Vec3): Pair<Float, Float>? {
        val frame = main.pose
        val e = frame.inverseTransformPoint(eye)
        val p = frame.inverseTransformPoint(point)
        val dz = p.z - e.z
        if (e.z <= 0f || dz >= 0f) return null
        val k = -e.z / dz
        return (e.x + (p.x - e.x) * k) to (e.y + (p.y - e.y) * k)
    }
}
