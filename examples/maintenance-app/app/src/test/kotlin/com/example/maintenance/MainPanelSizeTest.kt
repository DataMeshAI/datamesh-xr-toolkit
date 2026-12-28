// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import org.junit.Assert.assertEquals
import org.junit.Test

class MainPanelSizeTest {
    // A panel of 1000 px per metre, at 2 px per dp: 1 dp is 2 mm.
    private val pxPerM = 1000f
    private val density = 2f

    @Test fun aLandscapeCardGetsItsOwnSize() {
        val size = mainPanelSizeFor(600f, 400f, density, pxPerM)
        assertEquals(1.2f, size.width, 1e-5f)
        assertEquals(0.8f, size.height, 1e-5f)
    }

    @Test fun aTallCardIsMadeWideEnoughToStayLandscape() {
        val size = mainPanelSizeFor(400f, 500f, density, pxPerM)
        assertEquals(1.0f, size.height, 1e-5f)
        assertEquals(1.0f * MinAspect, size.width, 1e-5f)
    }
}
