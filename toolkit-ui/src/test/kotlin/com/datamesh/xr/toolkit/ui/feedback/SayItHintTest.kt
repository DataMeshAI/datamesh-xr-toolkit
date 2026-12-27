// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.feedback

import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.interaction.Interactor
import com.datamesh.xr.toolkit.interaction.InteractorKind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SayItHintTest {
    private fun hoveredBy(kind: InteractorKind) = InteractionState(hoveredBy = setOf(Interactor(kind, HandSide.RIGHT)))

    @Test fun pokeAndRayHoverShowTheHint() {
        assertTrue(hoveredBy(InteractorKind.POKE).showsSayItHint())
        assertTrue(hoveredBy(InteractorKind.FAR_RAY).showsSayItHint())
    }

    @Test fun otherInputsAndDisabledControlsDoNot() {
        assertFalse(InteractionState.IDLE.showsSayItHint())
        assertFalse(hoveredBy(InteractorKind.TOUCH).showsSayItHint())
        assertFalse(hoveredBy(InteractorKind.GAZE_DWELL).showsSayItHint())
        assertFalse(hoveredBy(InteractorKind.VOICE).showsSayItHint())
        assertFalse(hoveredBy(InteractorKind.POKE).copy(disabled = true).showsSayItHint())
    }
}
