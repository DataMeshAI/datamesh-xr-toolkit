// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackingGraceTest {
    @Test fun shortLossesCountAsTracked() {
        val g = TrackingGrace()
        assertEquals(false, g.update(false, 0))
        assertEquals(true, g.update(true, 100))
        assertEquals(true, g.update(false, 300))
        assertEquals(true, g.update(false, 400))
        assertEquals(false, g.update(false, 401))
        assertEquals(true, g.update(true, 500))
        g.reset()
        assertEquals(false, g.update(false, 510))
        g.graceMs = 0
        g.update(true, 600)
        assertEquals(false, g.update(false, 601))
    }
}
