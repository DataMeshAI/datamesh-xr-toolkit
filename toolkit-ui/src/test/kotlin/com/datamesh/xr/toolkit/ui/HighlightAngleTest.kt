// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.HighlightFrame
import kotlin.math.atan2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The angle-sized highlight: its line is the same angle at any distance, whatever the overlay's pixel size. */
class HighlightAngleTest {
    private val eye = Vec3(0f, 1.6f, 0f)

    private fun frame(distanceM: Float, extentM: Float = 1f): HighlightFrame =
        HighlightFrame.of(eye, EntityFix(Pose3(Vec3(0f, 1.6f, -distanceM - extentM / 2)), Vec3(extentM, extentM, extentM), FixConfidence.LOCKED, 0))!!

    /** The angle, as seen from the eye, of [px] pixels on an overlay [widthPx] wide that fills [f]. */
    private fun degOf(f: HighlightFrame, px: Float, widthPx: Float): Double =
        Math.toDegrees(atan2(px / pixelsPerMetre(f, widthPx), f.distanceM).toDouble())

    @Test fun theStrokeIsTheSameAngleAtAnyDistance() {
        for (d in listOf(0.8f, 2f, 3.6f, 8f)) for (widthPx in listOf(300f, 1200f)) {
            val f = frame(d)
            val px = anglePx(f, DefaultStrokeDeg, widthPx)
            assertEquals("at $d m, $widthPx px", DefaultStrokeDeg.toDouble(), degOf(f, px, widthPx), 1e-4)
        }
        // A bigger entity at the same distance: a wider frame, the same angle.
        val big = frame(3f, extentM = 2f)
        assertEquals(DefaultStrokeDeg.toDouble(), degOf(big, anglePx(big, DefaultStrokeDeg, 800f), 800f), 1e-4)
    }

    @Test fun farEntitiesGetMorePixelsThanAFixedDpLine() {
        // A 1.1 m pump at 3.6 m on an overlay of 1000 px: 0.2 degrees is several times thicker than at 1 m.
        val near = anglePx(frame(1f, 1.1f), DefaultStrokeDeg, 1000f)
        val far = anglePx(frame(3.6f, 1.1f), DefaultStrokeDeg, 1000f)
        assertTrue("$near, $far", far > 3f * near)
    }

    @Test fun defaults() {
        assertEquals(0.2f, DefaultStrokeDeg)
        assertTrue(DefaultCaptionDeg >= 0.5f)   // 30 arcminutes, the industrial-glasses text minimum
    }
}
