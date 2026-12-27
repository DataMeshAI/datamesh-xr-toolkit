// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.commands

import com.datamesh.xr.toolkit.input.HandAvailability
import org.junit.Assert.assertEquals
import org.junit.Test

/** The `focusOnly` overload of [PresenterPolicy.decide]. */
class PresenterPolicyFocusTest {
    private val times = longArrayOf(0L, 4_999L, 5_000L, 60_000L)

    @Test fun focusOnlyGivesTheFocusListWhateverTheRest() {
        for (mode in MenuMode.entries) for (a in HandAvailability.entries) for (seen in listOf(false, true))
            for (t in times) for (dock in listOf(false, true)) {
                assertEquals(PresenterPolicy.Decision(Presenter.FOCUS_LIST),
                    PresenterPolicy.decide(mode, a, seen, t, dock, focusOnly = true))
            }
    }

    @Test fun notFocusOnlyIsExactlyTheOriginal() {
        for (mode in MenuMode.entries) for (a in HandAvailability.entries) for (seen in listOf(false, true))
            for (t in times) for (dock in listOf(false, true)) for (noHand in longArrayOf(1_000L, PresenterPolicy.NoHandMs)) {
                assertEquals(PresenterPolicy.decide(mode, a, seen, t, dock, noHand),
                    PresenterPolicy.decide(mode, a, seen, t, dock, focusOnly = false, noHandMs = noHand))
            }
        assertEquals(PresenterPolicy.decide(MenuMode.HAND, HandAvailability.RUNNING, false, 5_000L, false),
            PresenterPolicy.decide(MenuMode.HAND, HandAvailability.RUNNING, false, 5_000L, false, false))
    }

    @Test fun focusListIsTheLastPresenter() {
        assertEquals(Presenter.FOCUS_LIST, Presenter.entries.last())
        assertEquals(listOf("DOCK", "HAND_MENU", "VOICE_ONLY", "FOCUS_LIST"), Presenter.entries.map { it.name })
    }
}
