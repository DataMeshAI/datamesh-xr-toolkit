// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import androidx.xr.scenecore.InputEvent
import com.datamesh.xr.toolkit.input.InputModality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** SceneCore input sources to modalities. */
class InputSourceModalityTest {
    @Test fun everySource() {
        assertEquals(InputModality.CONTROLLER, InputEvent.Source.CONTROLLER.toInputModality())
        assertEquals(InputModality.MOUSE, InputEvent.Source.MOUSE.toInputModality())
        assertEquals(InputModality.HAND_RAYCAST, InputEvent.Source.HANDS.toInputModality())
        assertEquals(InputModality.GAZE_PINCH, InputEvent.Source.GAZE_AND_GESTURE.toInputModality())
        assertEquals(InputModality.GAZE_PINCH, InputEvent.Source.HEAD.toInputModality())
        assertNull(InputEvent.Source.UNKNOWN.toInputModality())
    }
}
