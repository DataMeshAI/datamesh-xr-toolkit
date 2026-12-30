// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import com.datamesh.xr.toolkit.spec.XrUiConfirm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PumpActionsTest {
    private val registry = PumpActions.registry()

    @Test fun navigationRunsWithoutAConfirmationAndSubmitIsHeld() {
        assertEquals((PumpActions.views.keys + PumpActions.RecordSubmit).sorted(), registry.ids.sorted())
        for (id in PumpActions.views.keys) assertEquals(id, XrUiConfirm.NONE, registry.consequenceOf(id))
        assertEquals(XrUiConfirm.HOLD, registry.consequenceOf(PumpActions.RecordSubmit))
    }

    @Test fun eachNavigationShowsAViewOfTheExample() {
        assertEquals(PumpViews.all.toSet(), PumpActions.views.values.toSet())
    }

    @Test fun anEmptyRecordIsNotSubmitted() {
        assertTrue(PumpActions.submitMessage(emptyMap()).startsWith("Not submitted"))
        assertTrue(PumpActions.submitMessage(mapOf("gaugeReading" to " ")).startsWith("Not submitted"))
        assertEquals("Record submitted: reading", PumpActions.submitMessage(mapOf("gaugeReading" to "86")))
        assertEquals("Record submitted: reading and note",
            PumpActions.submitMessage(mapOf("gaugeReading" to "86.4", "observation" to "Bearing noise")))
        assertEquals("Record submitted: note", PumpActions.submitMessage(mapOf("observation" to "Bearing noise", "gaugeReading" to "")))
    }
}
