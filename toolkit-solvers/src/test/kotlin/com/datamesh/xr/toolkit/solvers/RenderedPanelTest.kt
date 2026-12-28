// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** A panel the system draws larger than it reports: the probe child's scale gives its size as drawn. */
class RenderedPanelTest {
    // What the Android XR emulator reports for its main panel in Full Space: 1.28 x 0.8 m, drawn 1.7467 times as large.
    private val centre = Pose3(Vec3(-0.28f, 0f, 0.023f), Quat.axisAngle(Vec3.UP, 0.16f))
    private val panel = RenderedPanel.of(centre, 1.7466704f, 1.28f, 0.8f)

    @Test fun ofScalesTheReportedSize() {
        assertSame(centre, panel.pose)
        assertEquals(1.28f * 1.7466704f, panel.widthM, 1e-6f)
        assertEquals(0.8f * 1.7466704f, panel.heightM, 1e-6f)
        assertEquals(1.7466704f, panel.scale, 0f)
    }

    @Test fun toSizeAndToDrawnAreInverse() {
        assertEquals(1.28f, panel.toSize(panel.widthM), 1e-5f)
        assertEquals(panel.widthM, panel.toDrawn(1.28f), 1e-5f)
        for (m in floatArrayOf(0f, 0.25f, 1f, 2.6f)) assertEquals(m, panel.toDrawn(panel.toSize(m)), 1e-5f)
    }

    @Test fun unscaledPanelIsDrawnAsReported() {
        val flat = RenderedPanel.of(Pose3(), 1f, 0.53f, 0.33f)
        assertEquals(RenderedPanel(Pose3(), 0.53f, 0.33f), flat)
        assertEquals(0.4f, flat.toSize(0.4f), 0f)
    }

    @Test fun zeroScaleLeavesSizesAlone() {
        val none = RenderedPanel(Pose3(), 0f, 0f, 0f)
        assertEquals(0.5f, none.toSize(0.5f), 0f)
        assertEquals(0f, none.toDrawn(0.5f), 0f)
    }
}
