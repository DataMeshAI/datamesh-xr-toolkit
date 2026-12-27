// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import androidx.xr.scenecore.InputEvent
import com.datamesh.xr.toolkit.input.InputModality

/**
 * The modality of a SceneCore input event's source, for [com.datamesh.xr.toolkit.input.InputModalityTracker]. It works
 * for `InputEvent.source` (an entity with an `InteractableComponent`) and for Compose for XR's
 * `SpatialInputEvent.source` (a `SpatialPanel`'s `interactionPolicy`): [InputEvent.Source.CONTROLLER] and
 * [InputEvent.Source.MOUSE] map to the modality of the same name, [InputEvent.Source.HANDS] to
 * [InputModality.HAND_RAYCAST], [InputEvent.Source.GAZE_AND_GESTURE] and [InputEvent.Source.HEAD] (head gaze) to
 * [InputModality.GAZE_PINCH], and [InputEvent.Source.UNKNOWN] (or any newer source) to null.
 */
public fun InputEvent.Source.toInputModality(): InputModality? = when (this) {
    InputEvent.Source.CONTROLLER -> InputModality.CONTROLLER
    InputEvent.Source.MOUSE -> InputModality.MOUSE
    InputEvent.Source.HANDS -> InputModality.HAND_RAYCAST
    InputEvent.Source.GAZE_AND_GESTURE, InputEvent.Source.HEAD -> InputModality.GAZE_PINCH
    else -> null
}
