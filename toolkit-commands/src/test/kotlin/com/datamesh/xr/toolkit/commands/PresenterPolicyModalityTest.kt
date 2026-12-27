// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.commands

import com.datamesh.xr.toolkit.input.HandAvailability
import com.datamesh.xr.toolkit.input.InputModality
import org.junit.Assert.assertEquals
import org.junit.Test

/** The `modality` overload of [PresenterPolicy.decide]. */
class PresenterPolicyModalityTest {
    private val times = longArrayOf(0L, 5_000L)
    private val modalities = InputModality.entries + listOf<InputModality?>(null)

    @Test fun controllerOrMouseTurnTheHandMenuIntoTheDock() {
        for (m in listOf(InputModality.CONTROLLER, InputModality.MOUSE)) {
            assertEquals(PresenterPolicy.Decision(Presenter.DOCK),
                PresenterPolicy.decide(MenuMode.HAND, HandAvailability.RUNNING, true, 0L, false, false, m))
        }
    }

    @Test fun everythingElseIsTheFocusOnlyOverload() {
        for (mode in MenuMode.entries) for (a in HandAvailability.entries) for (seen in listOf(false, true))
            for (t in times) for (dock in listOf(false, true)) for (focus in listOf(false, true)) for (m in modalities) {
                val base = PresenterPolicy.decide(mode, a, seen, t, dock, focus)
                val got = PresenterPolicy.decide(mode, a, seen, t, dock, focus, m)
                val expected = if (base.presenter == Presenter.HAND_MENU && (m == InputModality.CONTROLLER || m == InputModality.MOUSE))
                    PresenterPolicy.Decision(Presenter.DOCK) else base
                assertEquals("$mode $a $seen $t $dock $focus $m", expected, got)
            }
    }

    @Test fun focusOnlyStillWinsAndFallbacksAreKept() {
        assertEquals(Presenter.FOCUS_LIST,
            PresenterPolicy.decide(MenuMode.HAND, HandAvailability.RUNNING, true, 0L, false, true, InputModality.MOUSE).presenter)
        assertEquals(PresenterPolicy.Decision(Presenter.DOCK, PresenterPolicy.Fallback.NO_TRACKING),
            PresenterPolicy.decide(MenuMode.HAND, HandAvailability.UNSUPPORTED, false, 0L, false, false, InputModality.CONTROLLER))
    }
}
