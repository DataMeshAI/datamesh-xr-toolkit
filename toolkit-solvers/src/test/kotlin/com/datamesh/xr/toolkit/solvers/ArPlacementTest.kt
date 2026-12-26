// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import org.junit.Assert.assertEquals
import org.junit.Test

/** Panel placement (Android XR): the card's centre about 5° below eye level at 1.75 m. */
class ArPlacementTest {
    @Test fun aDpIsAboutOnePointFiveMillimetresAtThePanelsDistance() {
        assertEquals(1.519f, ArPlacement.mmPerDp(1.75f), 0.001f)
        assertEquals(0.868f, ArPlacement.mmPerDp(1f), 0.0001f)
    }

    @Test fun fiveDegreesIsAboutOneHundredDp() {
        // 1750 mm × tan 5° ≈ 153 mm; ÷ 1.519 mm/dp ≈ 100.8 dp.
        assertEquals(100.8f, ArPlacement.dpBelow(5f), 0.1f)
        assertEquals(5f, ArPlacement.degreesBelow(ArPlacement.dpBelow(5f)), 0.001f)
    }

    @Test fun thePanelOffsetPutsTheNominalCardCentreFiveDegreesDown() {
        val clearance = ArPlacement.barClearance(orbiterOffset = 20f, gap = 20f)
        assertEquals(40f, clearance, 0.001f)
        val offset = ArPlacement.panelOffset(panelHeight = 480f, clearance = clearance)
        assertEquals(19.2f, offset, 0.1f)
        val centre = ArPlacement.cardCentre(offset, 480f, clearance)
        assertEquals(-ArPlacement.dpBelow(5f), centre, 0.001f)
        assertEquals(5f, ArPlacement.degreesBelow(-centre), 0.01f)
    }

    @Test fun theOldLayoutWasAboutNineDegreesDown() {
        // -40 dp offset, 440 dp panel, 40 dp clearance, a 90 dp card: its centre about 9 degrees below eye level.
        val centre = ArPlacement.cardCentre(-40f, 440f, 40f, cardHeight = 90f)
        assertEquals(-175f, centre, 0.001f)
        assertEquals(8.7f, ArPlacement.degreesBelow(-centre), 0.1f)
    }
}
