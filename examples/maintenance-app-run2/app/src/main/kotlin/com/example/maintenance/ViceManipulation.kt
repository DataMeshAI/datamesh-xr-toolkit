// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationConstraints
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationSmoothing
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationState
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationTransform
import com.datamesh.xr.toolkit.solvers.manipulation.ModelBounds
import com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulator
import com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulatorConfig
import com.datamesh.xr.toolkit.solvers.manipulation.OrientedBox
import com.datamesh.xr.toolkit.solvers.manipulation.SystemRayInput
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Grab, move and two-hand scale for the bench vice: an [ObjectManipulator] fed with every hand frame. A pinch on the
 * vice (near, or far along the hand ray) moves it; pinching it with both hands and spreading them scales it. It stays
 * upright and between [MinScale] and [MaxScale] of its real size.
 *
 * It knows nothing of SceneCore: [transform] is where the vice should be (the centre of its bounds), and the caller
 * applies it to the entity. Tests drive it with simulated hands.
 */
class ViceManipulation {
    private var manipulator: ObjectManipulator? = null
    private val _transform = MutableStateFlow<ManipulationTransform?>(null)

    /** Where the vice should be, once [place]d; null before. */
    val transform: StateFlow<ManipulationTransform?> = _transform

    /** The latest state (phase, hands grabbing, hover), or null before [place]. */
    var state: ManipulationState? = null
        private set

    /** The vice's box in ActivitySpace as it is now, or null before [place]. */
    val box: OrientedBox? get() = manipulator?.box

    /**
     * Starts manipulating the vice at [start], with [bounds] its model-space box. On real hands pass the model's
     * [systemRay]: the system's cursor then grabs it from afar, and the held vice is smoothed against tracking jitter.
     * Simulated hands use the toolkit's own ray and no smoothing, so tests are exact.
     */
    fun place(start: ManipulationTransform, bounds: ModelBounds, systemRay: SystemRayInput? = null) {
        manipulator = ObjectManipulator(start, bounds.halfExtents, ObjectManipulatorConfig(constraints = Constraints)).also {
            if (systemRay != null) {
                it.systemRay = systemRay
                it.smoothing = ManipulationSmoothing()
                it.rayPaddingDeg = RealHandRayPaddingDeg
            }
        }
        state = null
        _transform.value = start
    }

    /** Feeds one hand frame; returns the new state, or null before [place]. */
    fun update(frame: HandsFrame): ManipulationState? {
        val m = manipulator ?: return null
        val s = m.update(frame)
        state = s
        _transform.value = s.transform
        return s
    }

    companion object {
        const val MinScale = 0.5f
        const val MaxScale = 3f
        val Constraints = ManipulationConstraints(keepUpright = true, minScale = MinScale, maxScale = MaxScale)

        /** Slack round the vice for a jittery real hand ray (SKILL.md, "On a real device"). */
        const val RealHandRayPaddingDeg = 1.5f
    }
}
