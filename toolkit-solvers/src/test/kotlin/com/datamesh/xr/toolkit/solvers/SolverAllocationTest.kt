// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandRay
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.manipulation.BoundsControl
import com.datamesh.xr.toolkit.solvers.manipulation.ConstraintContext
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationMath
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationPhase
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationSmoothing
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationTransform
import com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulator
import com.datamesh.xr.toolkit.solvers.manipulation.SystemRayAction
import com.datamesh.xr.toolkit.solvers.manipulation.SystemRayInput
import com.datamesh.xr.toolkit.solvers.manipulation.TransformConstraints
import com.datamesh.xr.toolkit.testing.Allocations.assertAtMost
import com.datamesh.xr.toolkit.testing.Allocations.perFrame
import com.datamesh.xr.toolkit.testing.Recordings
import org.junit.Test

/** Allocation budgets of the per-frame solvers (docs/performance.md): they return a new pose, so measured plus 10 %. */
class SolverAllocationTest {
    /** A head at 1.6 m turning 60 degrees to the left and back over three seconds, 30 Hz. */
    private val heads = List(90) { k ->
        val yaw = Math.toRadians(60.0 * (if (k < 45) k else 90 - k) / 45.0).toFloat()
        k * 33L to Pose3(Vec3(0f, 1.6f, 0f), Quat.axisAngle(Vec3.UP, yaw))
    }
    private val noHands = List(90) { HandsFrame(timeMs = it * 33L) }
    private var sink: Any? = null

    @Test fun followSolver() {
        assertAtMost("FollowSolver.update", perFrame(heads, { FollowSolver() }) { s, (t, h) -> sink = s.update(h, t) }, 618.0)
        assertAtMost("NearMenuPlacement.update", perFrame(heads, { NearMenuPlacement() }) { s, (t, h) -> sink = s.update(h, t) }, 618.0)
    }

    @Test fun handConstraintSolver() {
        val frames = Recordings.frames("palm-up")
        val inputs = frames.map { f -> f.left!!.get(HandJoint.PALM)!! to f.head!!.position }
        assertAtMost("HandConstraintSolver.solve", perFrame(inputs) { (palm, eye) -> sink = HandConstraintSolver.solve(palm, HandSide.LEFT, eye, 0.1f, 0.06f) }, 405.0)
    }

    @Test fun objectManipulator() {
        // Near: the stick recording's pinch-and-drag hand, the object where its fingers meet.
        val drag = Recordings.frames("stick-drag-right")
        val first = drag.first().right!!
        val pinchPoint = (first[HandJoint.THUMB_TIP]!!.position + first[HandJoint.INDEX_TIP]!!.position) * 0.5f
        val near = { ObjectManipulator(ManipulationTransform(Pose3(pinchPoint)), Vec3(0.03f, 0.03f, 0.03f)) }
        require(near().run { drag.map { f -> update(f).phase } }.contains(ManipulationPhase.NEAR)) { "the workload never grabs" }
        assertAtMost("ObjectManipulator.update, near grab", perFrame(drag, near) { m, f -> sink = m.update(f) }, 437.0)
        // Far: the far-pointer recording's hand ray, the object on its panel.
        val far = { ObjectManipulator(ManipulationTransform(Pose3(Vec3(0.1958f, 1.2614f, -1.5291f))), Vec3(0.1f, 0.1f, 0.02f)) }
        require(far().run { Recordings.frames("far-pointer").map { f -> update(f).phase } }.contains(ManipulationPhase.FAR)) { "the workload never grabs" }
        assertAtMost("ObjectManipulator.update, far grab", perFrame(Recordings.frames("far-pointer"), far) { m, f -> sink = m.update(f) }, 1211.0)
        assertAtMost("ObjectManipulator.update, no hand", perFrame(noHands, near) { m, f -> sink = m.update(f) }, 168.0)
        // The same with smoothing (and, for the far grab, ray padding) on, as recommended on a device.
        val nearSmoothed = { near().also { it.smoothing = ManipulationSmoothing() } }
        assertAtMost("ObjectManipulator.update, near grab, smoothed", perFrame(drag, nearSmoothed) { m, f -> sink = m.update(f) }, 511.0)
        val farSmoothed = { far().also { it.smoothing = ManipulationSmoothing(); it.rayPaddingDeg = 1.5f } }
        assertAtMost("ObjectManipulator.update, far grab, smoothed and padded", perFrame(Recordings.frames("far-pointer"), farSmoothed) { m, f -> sink = m.update(f) }, 1314.0)
        // The far-grab grace test an arbitration recipe runs every frame: the drift recording's rays against its box.
        val driftRays = Recordings.frames("manip-far-drift").mapNotNull { f -> HandRay.compute(f.right, f.head)?.let { f.timeMs to it } }
        val drifted = { ObjectManipulator(ManipulationTransform(Pose3(Vec3(0.2658f, 1.2614f, -1.5291f))), Vec3(0.05f, 0.05f, 0.05f)).also { m ->
            m.rayPaddingDeg = 1.5f
            Recordings.frames("manip-far-drift").take(10).forEach { m.update(it) } // the ray on the box: in the grace from here
        } }
        assertAtMost("ObjectManipulator.farGrabGrace", perFrame(driftRays, drifted) { m, (t, r) -> sink = m.farGrabGrace(HandSide.RIGHT, r, t) }, 610.0)
    }

    @Test fun systemRayFarGrab() {
        // The system's pointer drags the object: one event (a press, then moves) and one update per frame, no hand.
        val centre = Vec3(0f, 1.4f, -1.5f)
        val origin = Vec3(0.2f, 1.3f, -0.3f)
        val steps = List(90) { k ->
            val at = centre + Vec3(0.3f * kotlin.math.sin(k / 15f), 0f, 0f)
            Triple(k * 16L, if (k == 0) SystemRayAction.DOWN else SystemRayAction.MOVE, (at - origin).normalized())
        }
        val head = HandsFrame(head = Pose3(Vec3(0f, 1.6f, 0f)))
        val frames = steps.map { (t, a, d) -> Triple(head.copy(timeMs = t), a, d) }
        val held = {
            ObjectManipulator(ManipulationTransform(Pose3(centre)), Vec3(0.085f, 0.06f, 0.045f)).also { m ->
                m.systemRay = SystemRayInput(); m.smoothing = ManipulationSmoothing(); m.rayPaddingDeg = 1.5f
            }
        }
        require(held().run { frames.map { (f, a, d) -> systemRay!!.onEvent(HandSide.RIGHT, a, origin, d, f.timeMs); update(f).phase } }
            .all { it == ManipulationPhase.FAR }) { "the workload never holds" }
        assertAtMost("SystemRayInput.onEvent + ObjectManipulator.update, system far grab, smoothed and padded",
            perFrame(frames, held) { m, (f, a, d) -> m.systemRay!!.onEvent(HandSide.RIGHT, a, origin, d, f.timeMs); sink = m.update(f) }, 690.0)
    }

    @Test fun boundsHandleAngularReach() {
        // Adjust mode: the system's pointer hovers near a corner handle of the vice 1.5 m away, the handles reached
        // within 2.5 degrees; one event and one update per frame.
        val centre = Vec3(0f, 1.4f, -1.5f)
        val half = Vec3(0.085f, 0.06f, 0.045f)
        val origin = Vec3(0f, 1.4f, 0f)
        val corner = centre + half
        val frames = List(90) { k ->
            val at = corner + Vec3(0.01f * kotlin.math.sin(k / 10f), 0.01f * kotlin.math.cos(k / 10f), 0f)
            HandsFrame(head = Pose3(Vec3(0f, 1.6f, 0f)), timeMs = k * 16L) to (at - origin).normalized()
        }
        val adjusting = {
            ObjectManipulator(ManipulationTransform(Pose3(centre)), half).also { m ->
                m.systemRay = SystemRayInput().also { it.activate() }
                m.bounds = BoundsControl().also { it.visible = true; it.farRadiusDeg = 2.5f }
            }
        }
        require(adjusting().run { frames.map { (f, d) -> systemRay!!.onEvent(HandSide.RIGHT, SystemRayAction.HOVER_MOVE, origin, d, f.timeMs); update(f).hoveredHandle } }
            .all { it != null }) { "the workload never hovers a handle" }
        assertAtMost("ObjectManipulator.update, a handle hovered by the system's pointer, angular reach",
            perFrame(frames, adjusting) { m, (f, d) -> m.systemRay!!.onEvent(HandSide.RIGHT, SystemRayAction.HOVER_MOVE, origin, d, f.timeMs); sink = m.update(f) }, 6398.0)
    }

    @Test fun solverChain() {
        val frames = heads.map { (t, h) -> SolverFrame(h, t) }
        val chain = { SolverChain(listOf(PoseSteps.followTarget(), PoseSteps.fixedDistance(1.2f), PoseSteps.faceUser())) }
        assertAtMost("SolverChain.update, follow + fixed distance + face user", perFrame(frames, chain) { c, f -> sink = c.update(f) }, 712.0)
    }

    @Test fun transformConstraints() {
        // The stick recording's hand drags an object; four constraints limit each proposed transform.
        val head = Pose3(Vec3(0f, 1.6f, 0f))
        val proposals = Recordings.frames("stick-drag-right").map { f -> ManipulationTransform(f.right!!.get(HandJoint.PALM)!!) }
        val context = ConstraintContext(head, ManipulationPhase.NEAR)
        val constraints = {
            listOf(
                TransformConstraints.moveAxes(x = true, y = false, z = true), TransformConstraints.rotationAxes(x = false, y = true, z = false),
                TransformConstraints.fixedDistance(), TransformConstraints.faceUser(),
            ).onEach { it.start(proposals[0], context) }
        }
        assertAtMost("ManipulationMath.applyConstraints, 4 constraints", perFrame(proposals, constraints) { c, t -> sink = ManipulationMath.applyConstraints(t, c, context) }, 792.0)
    }

    @Test fun renderedPanel() {
        // The probe's child entity, read each frame while the head turns: its ActivitySpace pose and the system's scale.
        val reads = heads.map { (_, h) -> Pose3(h.position + Vec3(0f, 0f, -1.5f), h.rotation) }
        assertAtMost("RenderedPanel.of", perFrame(reads) { p -> sink = RenderedPanel.of(p, 1.75f, 1.2f, 0.8f) }, 35.0)
        val panel = RenderedPanel(Pose3(Vec3(0f, 1.6f, -1.5f)), 2.1f, 1.4f, 1.75f)
        var width = 0f
        assertAtMost("RenderedPanel.toSize", perFrame(reads) { _ -> width = panel.toSize(1.2f) + panel.toDrawn(0.4f) }, 0.0)
        sink = width
    }
}
