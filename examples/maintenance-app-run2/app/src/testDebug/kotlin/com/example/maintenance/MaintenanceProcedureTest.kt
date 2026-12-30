// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Next, Back and Confirm on a procedure, without hands or a composition. */
class MaintenanceProcedureTest {
    private val procedure = MaintenanceProcedure(List(3) { MaintenanceStep("Step $it", "Do $it") })

    @Test fun nextAndBackStopAtTheEnds() {
        assertFalse(procedure.back())
        assertTrue(procedure.next())
        assertTrue(procedure.next())
        assertFalse(procedure.next())
        assertEquals(2, procedure.current)
        assertTrue(procedure.back())
        assertEquals(1, procedure.current)
    }

    @Test fun confirmMarksTheStepAndMovesOn() {
        assertTrue(procedure.confirm())
        assertEquals(setOf(0), procedure.confirmed)
        assertEquals(1, procedure.current)
        assertFalse(procedure.complete)
    }

    @Test fun confirmTwiceOnOneStepCountsOnce() {
        procedure.next()
        procedure.next()
        assertTrue(procedure.confirm())
        assertEquals("the last step stays shown", 2, procedure.current)
        assertFalse(procedure.canConfirm)
        assertFalse(procedure.confirm())
        assertEquals(setOf(2), procedure.confirmed)
    }

    @Test fun confirmingEveryStepCompletesIt() {
        repeat(3) { assertTrue(procedure.confirm()) }
        assertTrue(procedure.complete)
    }
}
