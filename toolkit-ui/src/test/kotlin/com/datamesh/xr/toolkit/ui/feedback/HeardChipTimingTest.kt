// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.feedback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeardChipTimingTest {
    private val t = HeardChipTiming(fadeInMs = 100, holdMs = 1_000, fadeOutMs = 400)

    @Test fun fadesInHoldsAndFadesOut() {
        assertEquals(1_500L, t.totalMs)
        assertEquals(0f, t.alphaAt(-1), 0f)
        assertEquals(0f, t.alphaAt(0), 0f)
        assertEquals(0.5f, t.alphaAt(50), 1e-6f)
        assertEquals(1f, t.alphaAt(100), 0f)
        assertEquals(1f, t.alphaAt(1_099), 0f)
        assertEquals(0.5f, t.alphaAt(1_300), 1e-6f)
        assertEquals(0f, t.alphaAt(1_500), 0f)
    }

    @Test fun visibleOnlyInsideTheWindow() {
        assertFalse(t.isVisible(-1))
        assertTrue(t.isVisible(0))
        assertTrue(t.isVisible(1_499))
        assertFalse(t.isVisible(1_500))
    }

    @Test fun zeroFadesJumpStraightToFullAndOff() {
        val z = HeardChipTiming(fadeInMs = 0, holdMs = 200, fadeOutMs = 0)
        assertEquals(1f, z.alphaAt(0), 0f)
        assertEquals(1f, z.alphaAt(199), 0f)
        assertEquals(0f, z.alphaAt(200), 0f)
    }
}
