// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.interaction

import com.datamesh.xr.toolkit.input.HandSide

/** The kind of input that hovers or selects a control. */
public enum class InteractorKind {
    /** A fingertip pushing on the control's face. */
    POKE,

    /** A hand ray, selecting with a pinch. */
    FAR_RAY,

    /** The head's gaze resting on the control; selection when a dwell time completes. */
    GAZE_DWELL,

    /** A spoken command for the control. */
    VOICE,

    /** A touch or click on a flat screen, or the system's own pointer on a system panel. */
    TOUCH,

    /**
     * Keyboard, D-pad or touchpad focus: the control has input focus and Enter, the D-pad centre or a touchpad tap
     * activates it. It hovers the control while it is focused.
     */
    FOCUS,
}

/**
 * One input that interacts with controls, for example the right hand's ray.
 *
 * @property kind what kind of input it is.
 * @property side which hand, for hand-based kinds; null when it does not apply or is unknown.
 */
public data class Interactor(val kind: InteractorKind, val side: HandSide? = null)
