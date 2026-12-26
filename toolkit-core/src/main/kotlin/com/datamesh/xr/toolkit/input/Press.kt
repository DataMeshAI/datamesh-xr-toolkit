// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0
// Portions adapted from MRTK3 (MixedRealityToolkit-Unity), BSD-3-Clause. See NOTICE.

package com.datamesh.xr.toolkit.input

/*
 * What a pressable button shows: idle, a fingertip near it (glow), or pressed (the face sinks). Produced by the poke
 * state machine from the fingertip's depth, or by touch / gaze and pinch; drawn by PressableButton in toolkit-ui.
 * The states follow MRTK3's PressableButton; see NOTICE.
 */

/** The phase of a pressable button. */
public enum class PressPhase {
    /** Nothing near the button. */
    IDLE,

    /** A fingertip hovers in front of the button's face. */
    NEAR,

    /** The button is latched down. */
    PRESSED,
}

/**
 * What a pressable button should draw.
 *
 * @property phase idle, near or pressed.
 * @property proximity 0..1, how close the fingertip is to the button's face (1 = touching), for the glow.
 * @property depth 0..1, how far the face is pushed in, as a fraction of the full press travel.
 */
public data class PressVisual(val phase: PressPhase = PressPhase.IDLE, val proximity: Float = 0f, val depth: Float = 0f) {
    /** Constants. */
    public companion object {
        /** Idle, no glow, not pushed in. */
        public val IDLE: PressVisual = PressVisual()
    }
}
