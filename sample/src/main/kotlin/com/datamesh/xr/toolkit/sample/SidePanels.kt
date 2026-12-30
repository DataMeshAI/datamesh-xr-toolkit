// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.RenderedPanel
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Whether this main panel as drawn ([DeviceXr.mainPanel]) differs from [other] (or [other] is null) by more than 2 cm
 * in place or size or about 1 degree in turn: panels placed beside the main panel are placed again, as when the system
 * finishes resizing or moving it.
 */
internal fun RenderedPanel.movedFrom(other: RenderedPanel?): Boolean {
    if (other == null) return true
    val r = pose.rotation; val o = other.pose.rotation
    val dot = abs(r.x * o.x + r.y * o.y + r.z * o.z + r.w * o.w)
    return pose.position.distanceTo(other.pose.position) > 0.02f || abs(widthM - other.widthM) > 0.02f ||
        abs(heightM - other.heightM) > 0.02f || dot < 0.99996f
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
    fun pose(main: RenderedPanel, side: Side, widthM: Float, heightM: Float, belowTopM: Float = 0f): Pose3 {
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
    fun below(main: RenderedPanel, side: Side, widthM: Float, heightM: Float, aboveM: Float, aboveBelowTopM: Float = 0f): Pose3 =
        pose(main, side, widthM, heightM, aboveBelowTopM + aboveM + StackGapM)

    /**
     * A panel made for arm's reach ([widthM] x [heightM], seen from [distanceM]) beside [main] as the eye at [eye] sees
     * it: laid out in the slot at its size scaled to the slot's distance, then pulled along the line of sight to
     * [distanceM] and turned to face the eye. It covers the slot's place in view, so it stays clear of the main panel,
     * and can be poked or grabbed directly. Null when [eye] is not in front of the main panel (0.3 m to 4 m out along
     * its face), as with an emulator's head: then use [pose].
     */
    fun near(main: RenderedPanel, eye: Vec3?, side: Side, widthM: Float, heightM: Float, distanceM: Float, belowTopM: Float = 0f): Pose3? {
        if (eye == null) return null
        val k = nearScale(main, eye, side, widthM, heightM, distanceM, belowTopM) ?: return null
        val slot = pose(main, side, widthM * k, heightM * k, belowTopM)
        val ray = (slot.position - eye).normalized()
        val flat = Vec3(ray.x, 0f, ray.z).normalized().let { if (it == Vec3.ZERO) Vec3.FORWARD else it }
        return Pose3(eye + ray * distanceM, Quat.lookRotation(flat))
    }

    /**
     * How many times larger than [widthM] x [heightM] the slot of a [near] panel is (its size at the slot's distance),
     * or null when [eye] is not in front of the main panel.
     */
    fun nearScale(main: RenderedPanel, eye: Vec3, side: Side, widthM: Float, heightM: Float, distanceM: Float, belowTopM: Float = 0f): Float? {
        if (upright(main.pose).inverseTransformPoint(eye).z !in 0.3f..4f) return null
        // The slot's distance depends on its size; a few steps settle it. 15 % extra covers the panel facing the eye
        // where the slot is turned.
        var k = eye.distanceTo(main.pose.position) / distanceM * 1.15f
        var slot = pose(main, side, widthM * k, heightM * k, belowTopM)
        repeat(3) {
            k = eye.distanceTo(slot.position) / distanceM * 1.15f
            slot = pose(main, side, widthM * k, heightM * k, belowTopM)
        }
        return k
    }

    /**
     * The horizontal view budget of glasses, degrees: a tab's main panel and the column of panels beside it span at
     * most this much from the eye, so all of them are in view without turning the head. It is the XREAL Aura
     * profile's `viewBudgetHDeg`, our layout budget (not the field of view, which the press gives as about 70 degrees,
     * probably diagonally).
     */
    val ViewBudgetDeg: Float = BuiltInDeviceProfiles.XrealAura.comfort.viewBudgetHDeg!!.value.toFloat()

    /** The eye's distance in front of the main panel when the head pose is not in front of it, metres. */
    const val DefaultEyeM = 1.75f

    /** The narrowest the main panel is made to fit the columns beside it, metres as drawn. */
    const val MinMainWidthM = 0.6f

    /**
     * Where the eye is for laying out: [head] when it is in front of [main] (0.3 m to 4 m out along its face), else
     * [DefaultEyeM] straight out from the main panel's centre.
     */
    fun eye(main: RenderedPanel, head: Vec3?): Vec3 {
        val frame = upright(main.pose)
        return head?.takeIf { frame.inverseTransformPoint(it).z in 0.3f..4f } ?: frame.transformPoint(Vec3(0f, 0f, DefaultEyeM))
    }

    /** The heading of [p] seen from [eye], radians to the right of the heading of [ref] (the floor plane only). */
    fun yaw(eye: Vec3, ref: Vec3, p: Vec3): Float {
        val a = atan2((ref.x - eye.x).toDouble(), -(ref.z - eye.z).toDouble())
        val b = atan2((p.x - eye.x).toDouble(), -(p.z - eye.z).toDouble())
        var d = b - a
        while (d > PI) d -= 2 * PI
        while (d < -PI) d += 2 * PI
        return d.toFloat()
    }

    /**
     * The headings (radians, to the right of the main panel's centre, seen from [eye]) of the leftmost and rightmost
     * points of [main] and of the panels at [poses] with [sizes] (width, height).
     */
    fun span(main: RenderedPanel, eye: Vec3, poses: List<Pose3>, sizes: List<Pair<Float, Float>>): Pair<Float, Float> {
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
        val c = main.pose.position
        fun add(p: Pose3, w: Float, h: Float) {
            for (u in listOf(-1f, 1f)) for (v in listOf(-1f, 1f)) {
                val y = yaw(eye, c, p.transformPoint(Vec3(u * w / 2, v * h / 2, 0f)))
                if (y < lo) lo = y; if (y > hi) hi = y
            }
        }
        add(main.pose, main.widthM, main.heightM)
        for (i in poses.indices) add(poses[i], sizes[i].first, sizes[i].second)
        return lo to hi
    }

    /**
     * A column of panels on the right of [main], top-aligned with it and stacked [StackGapM] apart: their poses, for
     * [sizes] (width, height, metres as placed in the slot).
     */
    fun column(main: RenderedPanel, sizes: List<Pair<Float, Float>>): List<Pose3> {
        var below = 0f
        return sizes.map { (w, h) -> pose(main, Side.RIGHT, w, h, below).also { below += h + StackGapM } }
    }

    /**
     * The main panel's one layout for a whole Device session: [home] made narrower and turned about [eye] so that it and
     * every tab's column of panels on its right ([columns], evaluated against the narrowed main panel, as some slots
     * depend on it) span at most [budgetDeg] from the eye. The widest column sets the width; the turn centres the span
     * of all the columns together on where [home]'s centre was (the wearer's view at the start). Every tab then shows
     * the same main panel, and a tab with a narrower column, or none, leaves part of the reserved place empty.
     *
     * Its height and its distance from the eye stay. Never narrower than [minWidthM] (as drawn: pass the least
     * landscape width) or [MinMainWidthM]; when even that does not fit, the narrowest is used. With no columns,
     * [home] unchanged.
     */
    fun sessionLayout(
        home: RenderedPanel, eye: Vec3, minWidthM: Float = MinMainWidthM, budgetDeg: Float = ViewBudgetDeg,
        columns: (RenderedPanel) -> List<List<Pair<Float, Float>>>,
    ): RenderedPanel {
        if (columns(home).all { it.isEmpty() }) return home
        val budget = (budgetDeg * PI / 180.0).toFloat()
        fun spanOf(w: Float): Pair<Float, Float> {
            val m = home.copy(widthM = w)
            var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
            for (sizes in columns(m)) {
                val (a, b) = span(m, eye, column(m, sizes), sizes)
                if (a < lo) lo = a; if (b > hi) hi = b
            }
            return lo to hi
        }
        fun width(w: Float) = spanOf(w).let { it.second - it.first }
        val least = maxOf(MinMainWidthM, minWidthM).coerceAtMost(home.widthM)
        var w = home.widthM
        if (width(w) > budget) {
            var lo = least; var hi = home.widthM
            repeat(24) { val mid = (lo + hi) / 2; if (width(mid) > budget) hi = mid else lo = mid }
            w = lo
        }
        val (a, b) = spanOf(w)
        // Turn about the eye's vertical so the middle of the span is where the main panel's centre was. A turn about
        // +Y by a positive angle moves a point ahead (-Z) toward the left (-X): turning by the middle's heading does it.
        val turn = Quat.axisAngle(Vec3.UP, (a + b) / 2)
        val offset = turn.rotate(home.pose.position - eye)
        return home.copy(pose = Pose3(eye + offset, turn * home.pose.rotation), widthM = w)
    }

    /**
     * Where [point] (ActivitySpace) falls on the plane of [main], as seen from [eye]: the main panel's local x and y in
     * metres, or null when the point is not between the eye and the panel's plane or beyond it.
     */
    fun projectOnto(main: RenderedPanel, eye: Vec3, point: Vec3): Pair<Float, Float>? {
        val frame = main.pose
        val e = frame.inverseTransformPoint(eye)
        val p = frame.inverseTransformPoint(point)
        val dz = p.z - e.z
        if (e.z <= 0f || dz >= 0f) return null
        val k = -e.z / dz
        return (e.x + (p.x - e.x) * k) to (e.y + (p.y - e.y) * k)
    }
}

/**
 * Each Device tab's column of panels right of [main] (width, height, metres as placed in the slot, top first), as the
 * pages lay them out, for [SidePanels.sessionLayout]: the main panel is laid out once for all of them, so it stays the
 * same size and in the same place when the tab changes. [eye] is where the card at arm's reach is seen from. A tab not
 * listed has no column. Keep in step with the pages.
 */
internal fun deviceTabColumns(main: RenderedPanel, eye: Vec3): Map<String, List<Pair<Float, Float>>> = mapOf(
    "hand menu" to listOf(HudSize),
    "placement" to listOf(nearSlotSize(6), HudSize),
    "placement with the surface panel" to listOf(nearSlotSize(6), HudSize, SurfacePanelSize),
    "far pinch" to listOf(FarPanel.WidthDp * FarPanel.MetresPerDp to FarPanel.HeightDp * FarPanel.MetresPerDp, HudSize),
    "manipulation" to listOf(modelSlot(main, SampleModel.Bounds.halfExtents), HudSize),
    "manipulation with the card" to listOf(cardSlot(main, eye), HudSize),
    "solvers" to listOf(DwellSize),
)
