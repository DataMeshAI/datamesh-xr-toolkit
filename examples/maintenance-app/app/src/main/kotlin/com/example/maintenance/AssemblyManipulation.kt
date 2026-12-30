// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationConstraints
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationPhase
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationSmoothing
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationState
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationTransform
import com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulator
import com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulatorConfig
import com.datamesh.xr.toolkit.solvers.manipulation.SystemRayInput

/**
 * Grab, move and two-hand scale for the assembly: the toolkit's [ObjectManipulator] on a box of [halfExtents] (the
 * model's own bounds, unscaled), starting at [start] (the centre of the bounds, and the scale it is drawn at).
 *
 * Pinch the model with one hand (near, or far along the hand ray) to move it; pinch it with both hands to move and
 * scale it, between [MinScaleFactor] and [MaxScaleFactor] times its start scale. It stays upright: a bench vice
 * lying on its side helps no one. No SceneCore here, so tests drive it with simulated hands; the app applies
 * [ManipulationState.transform] to the model entity.
 */
class AssemblyManipulation(halfExtents: Vec3, start: ManipulationTransform, realHands: Boolean = false) {
    /** Where the model starts, and goes back to on [reset]. */
    var start: ManipulationTransform = start
        private set

    private val manipulator = ObjectManipulator(start, halfExtents, ObjectManipulatorConfig(constraints = constraints(start.scale)))
        .also {
            // Upgraded to toolkit 0.10.1 by hand (not from the agent): real hand tracking jitters, so real hands get
            // the toolkit's smoothing and a little padding on the ray. Simulated hands stay exact for the tests.
            if (realHands) { it.smoothing = ManipulationSmoothing(); it.rayPaddingDeg = 1.5f }
        }

    /**
     * The system's pointer on the model (its `InteractableComponent`), which grabs it from afar instead of the
     * toolkit's own ray, so the wearer sees one cursor. Null with simulated hands.
     */
    var systemRay: SystemRayInput?
        get() = manipulator.systemRay
        set(value) { manipulator.systemRay = value }

    /** The latest state, or null before the first [update]. */
    var state: ManipulationState? = null
        private set

    /** Where the model is now. */
    val transform: ManipulationTransform get() = manipulator.transform

    /** True while a hand holds the model. */
    val held: Boolean get() = state?.phase?.let { it != ManipulationPhase.IDLE } == true

    /** Moves the model by one frame of [frame]'s hands. */
    fun update(frame: HandsFrame): ManipulationState = manipulator.update(frame).also { state = it }

    /**
     * Puts the model at [to] and makes it the new start, unless a hand holds it or it was moved since it was last
     * placed (so the app can follow the main panel until the wearer takes the model). Returns whether it moved.
     */
    fun place(to: ManipulationTransform): Boolean {
        if (to == start || held || manipulator.transform != start) return false
        start = to
        manipulator.config = manipulator.config.copy(constraints = constraints(to.scale))
        manipulator.transform = to
        return true
    }

    /** Lets go of the model and puts it back at [start]. */
    fun reset() {
        manipulator.release()
        manipulator.transform = start
    }

    companion object {
        /** The smallest and largest scale, as factors of the start scale. */
        const val MinScaleFactor: Float = 0.5f
        const val MaxScaleFactor: Float = 3f

        private fun constraints(startScale: Float) = ManipulationConstraints(
            keepUpright = true,
            minScale = startScale * MinScaleFactor,
            maxScale = startScale * MaxScaleFactor,
        )
    }
}
