// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class XrSliderMathTest {
    private val eps = 1e-5f

    @Test fun fractionAlongTheTravel() {
        assertEquals(0f, XrSliderMath.fractionAt(10f, 10f, 110f), eps)
        assertEquals(0.25f, XrSliderMath.fractionAt(35f, 10f, 110f), eps)
        assertEquals(1f, XrSliderMath.fractionAt(110f, 10f, 110f), eps)
    }

    @Test fun pointsBeyondTheEndsClamp() {
        assertEquals(0f, XrSliderMath.fractionAt(-50f, 10f, 110f), eps)
        assertEquals(1f, XrSliderMath.fractionAt(500f, 10f, 110f), eps)
        assertEquals(-1f, XrSliderMath.valueAt(-50f, 0f, 100f, -1f..1f), eps)
        assertEquals(1f, XrSliderMath.valueAt(500f, 0f, 100f, -1f..1f), eps)
    }

    @Test fun aZeroWidthTrackGivesTheMinimum() {
        assertEquals(0f, XrSliderMath.fractionAt(5f, 10f, 10f), eps)
        assertEquals(3f, XrSliderMath.valueAt(5f, 10f, 10f, 3f..9f), eps)
        assertEquals(3f, XrSliderMath.valueAt(5f, 10f, 4f, 3f..9f), eps)
    }

    @Test fun anEmptyRangeGivesItsStart() {
        assertEquals(2f, XrSliderMath.snap(7f, 2f..2f, 3), eps)
        assertEquals(0f, XrSliderMath.fractionOf(2f, 2f..2f), eps)
    }

    @Test fun worksInMetres() {
        // A 0.1 m track from x = -0.05 to 0.05 in the panel's local frame; a ray hit at 0.025 m.
        assertEquals(75f, XrSliderMath.valueAt(0.025f, -0.05f, 0.05f, 0f..100f), 1e-3f)
    }

    @Test fun stepsSnapToTheNearestStop() {
        // 4 stops between the ends of 0..10: 0, 2, 4, 6, 8, 10.
        assertEquals(4f, XrSliderMath.snap(4.9f, 0f..10f, 4), eps)
        assertEquals(6f, XrSliderMath.snap(5.1f, 0f..10f, 4), eps)
        assertEquals(10f, XrSliderMath.snap(9.2f, 0f..10f, 4), eps)
        assertEquals(0f, XrSliderMath.snap(0.9f, 0f..10f, 4), eps)
        assertEquals(6f, XrSliderMath.valueAt(61f, 0f, 100f, 0f..10f, 4), eps)
    }

    @Test fun snappedEndsAreExact() {
        // 0.1 steps over 0..1 (9 stops) would drift with repeated addition; the ends are exact.
        assertEquals(1f, XrSliderMath.snap(0.97f, 0f..1f, 9), 0f)
        assertEquals(0f, XrSliderMath.snap(0.02f, 0f..1f, 9), 0f)
        var v = 0f
        repeat(10) { v = XrSliderMath.stepBy(v, 1, 0f..1f, 9) }
        assertEquals(1f, v, 0f)
        assertEquals(0.3f, XrSliderMath.snap(0.31f, 0f..1f, 9), eps)
    }

    @Test fun continuousValuesOnlyClamp() {
        assertEquals(0.337f, XrSliderMath.snap(0.337f, 0f..1f), eps)
        assertEquals(1f, XrSliderMath.snap(1.2f, 0f..1f), eps)
    }

    @Test fun stepByMovesOneStopOrATenth() {
        assertEquals(6f, XrSliderMath.stepBy(4f, 1, 0f..10f, 4), eps)
        assertEquals(2f, XrSliderMath.stepBy(4f, -1, 0f..10f, 4), eps)
        assertEquals(0f, XrSliderMath.stepBy(1f, -1, 0f..10f, 4), eps)
        assertEquals(60f, XrSliderMath.stepBy(50f, 1, 0f..100f), eps)
        assertEquals(100f, XrSliderMath.stepBy(97f, 1, 0f..100f), eps)
        assertEquals(75f, XrSliderMath.stepBy(50f, 1, 0f..100f, continuousFraction = 0.25f), eps)
    }
}
