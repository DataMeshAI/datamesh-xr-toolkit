// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.EntityHighlight
import com.datamesh.xr.toolkit.solvers.HighlightFrame
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A highlight's panel cut into the bands where it draws ([xrHighlightStrips]). */
class HighlightStripsTest {
    private val eye = Vec3(0f, 1.6f, 0f)

    private fun fix(distanceM: Float, extentM: Float, confidence: FixConfidence = FixConfidence.LOCKED) =
        EntityFix(Pose3(Vec3(0f, 1.0f, -distanceM)), Vec3(extentM, extentM * 0.66f, extentM * 0.6f), confidence, 0L)

    private fun bands(f: EntityFix, style: HighlightStyle = HighlightStyle.OUTLINE, open: HighlightEdge? = null): Pair<XrHighlightPanel, List<XrHighlightStrip>> {
        val h = EntityHighlight.of(style, f)
        val panel = xrHighlightPanel(HighlightFrame.of(eye, f)!!, h)
        return panel to xrHighlightStrips(panel, h, open = open)
    }

    @Test fun aPumpSizedOutlineIsFourBandsWithAHollowMiddle() {
        val (panel, strips) = bands(fix(5f, 1.3f))
        assertEquals(4, strips.size)
        // The bands tile the panel's edges: together they cover well under half of it, and none covers its centre.
        val area = strips.sumOf { (it.widthM * it.heightM).toDouble() }
        assertTrue("bands ${area / (panel.widthM * panel.heightM)} of the panel", area < 0.5 * panel.widthM * panel.heightM)
        for (s in strips) {
            val c = s.pose.position - panel.pose.position
            val inside = abs(c.x) < (panel.widthM - s.widthM) / 2 + 1e-4f || abs(c.y) < (panel.heightM - s.heightM) / 2 + 1e-4f
            assertTrue("$s is inside the panel", inside)
            assertTrue("$s within the panel", s.leftM >= -1e-5f && s.topM >= -1e-5f && s.leftM + s.widthM <= panel.widthM + 1e-5f && s.topM + s.heightM <= panel.heightM + 1e-5f)
        }
        // The first band is the top one, the full width.
        assertEquals(panel.widthM, strips[0].widthM, 1e-5f)
        assertEquals(0f, strips[0].topM, 1e-6f)
    }

    @Test fun theEdgeFacingTheCardsIsLeftOut() {
        val (panel, strips) = bands(fix(5f, 1.3f), open = HighlightEdge.BOTTOM)
        assertEquals(3, strips.size)
        assertTrue("no band at the bottom", strips.none { it.topM + it.heightM > panel.heightM - 1e-4f && it.widthM == panel.widthM })
        // A glow: the same.
        assertEquals(3, bands(fix(5f, 1.3f), HighlightStyle.GLOW, HighlightEdge.BOTTOM).second.size)
    }

    @Test fun aCaptionsBandIsKept() {
        // An approximate fix is captioned below: its bottom band stays even when asked to leave the bottom out.
        val (_, strips) = bands(fix(5f, 1.3f, FixConfidence.APPROXIMATE), open = HighlightEdge.BOTTOM)
        assertEquals(4, strips.size)
    }

    @Test fun aSmallPartStaysOnOnePanel() {
        val (panel, strips) = bands(fix(6f, 0.1f), open = HighlightEdge.BOTTOM)
        assertEquals(1, strips.size)
        assertEquals(panel.widthM, strips[0].widthM, 1e-6f)
        assertEquals(panel.heightM, strips[0].heightM, 1e-6f)
    }
}
