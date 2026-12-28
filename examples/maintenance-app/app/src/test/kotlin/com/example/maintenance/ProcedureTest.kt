// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcedureTest {
    @Test fun nextAndBackStopAtTheEnds() {
        val first = Procedure(3)
        assertFalse(first.canGoBack)
        assertEquals(first, first.back())
        val last = first.next().next()
        assertEquals(2, last.index)
        assertFalse(last.canGoNext)
        assertEquals(last, last.next())
        assertEquals(1, last.back().index)
    }

    @Test fun confirmMarksTheStepDoneAndMovesOn() {
        val p = Procedure(3).confirm()
        assertEquals(setOf(0), p.done)
        assertEquals(1, p.index)
        assertFalse(p.currentDone)
        assertTrue(p.back().currentDone)
    }

    @Test fun confirmingEveryStepFinishesOnTheLastStep() {
        val p = Procedure(3).confirm().confirm().confirm()
        assertTrue(p.finished)
        assertEquals(2, p.index)
        assertTrue(p.currentDone)
    }
}
