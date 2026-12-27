// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.interaction

import org.junit.Assert.assertEquals
import org.junit.Test

class HoldToConfirmTest {
    @Test fun firesOncePerPressAfterHoldMs() {
        val h = HoldToConfirm()
        assertEquals(HoldState(0f, false), h.update(true, 1000))
        assertEquals(HoldState(0.5f, false), h.update(true, 1300))
        assertEquals(HoldState(1f, true), h.update(true, 1600))
        assertEquals(HoldState(1f, false), h.update(true, 1700))
        assertEquals(HoldState(1f, false), h.update(true, 5000))
        assertEquals(HoldState(0f, false), h.update(false, 5016))
        assertEquals(HoldState(0f, false), h.update(true, 5032))
    }

    @Test fun releasingEarlyCancels() {
        val h = HoldToConfirm(HoldConfig(holdMs = 400))
        h.update(true, 0)
        assertEquals(0.75f, h.update(true, 300).progress, 1e-6f)
        h.update(false, 316)
        assertEquals(HoldState(0f, false), h.update(true, 400))
        h.reset()
        assertEquals(HoldState(0f, false), h.update(true, 500))
        assertEquals(true, h.update(true, 900).fired)
    }

    @Test fun zeroHoldFiresOnTheFirstPressedFrame() {
        val h = HoldToConfirm(HoldConfig(holdMs = 0))
        assertEquals(HoldState(1f, true), h.update(true, 10))
        assertEquals(HoldState(1f, false), h.update(true, 20))
    }
}
