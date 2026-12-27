// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers

import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.atan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Constant view size: scale from distance, clamps, smoothing. */
class ConstantViewSizeTest {
    private val eye = Vec3(0f, 1.6f, 0f)
    private fun at(d: Float) = Vec3(0f, 1.6f, -d)

    @Test fun scaleGrowsWithDistance() {
        val c = ConstantViewSizeConfig(referenceDistanceM = 1f, minScale = 0.1f, maxScale = 10f)
        assertEquals(1f, ConstantViewSize.targetScale(1f, c), 1e-5f)
        assertEquals(2.5f, ConstantViewSize.targetScale(2.5f, c), 1e-5f)
        assertEquals(0.5f, ConstantViewSize.targetScale(0.5f, c), 1e-5f)
    }

    @Test fun angularSizeStaysTheSame() {
        val size = 0.2f
        val c = ConstantViewSizeConfig(referenceDistanceM = 1f, minScale = 0.01f, maxScale = 100f)
        fun angle(d: Float) = 2f * atan(size * ConstantViewSize.targetScale(d, c) / 2f / d)
        assertEquals(angle(1f), angle(3f), 1e-5f)
        assertEquals(angle(1f), angle(0.6f), 1e-5f)
    }

    @Test fun scaleIsClamped() {
        val c = ConstantViewSizeConfig(referenceDistanceM = 1f, minScale = 0.5f, maxScale = 3f)
        assertEquals(0.5f, ConstantViewSize.targetScale(0.1f, c), 1e-5f)
        assertEquals(0.5f, ConstantViewSize.targetScale(0f, c), 1e-5f)
        assertEquals(3f, ConstantViewSize.targetScale(20f, c), 1e-5f)
    }

    @Test fun referenceDistanceFromAnAngle() {
        // 0.2 m at 1 m subtends 2 atan(0.1) = 11.42 degrees.
        val deg = CardPlacement.deg(2f * atan(0.1f))
        assertEquals(1f, ConstantViewSize.referenceDistance(0.2f, deg), 1e-4f)
    }

    @Test fun firstUpdateJumpsThenSmooths() {
        val s = ConstantViewSize(ConstantViewSizeConfig(referenceDistanceM = 1f, halfLifeMs = 100f))
        assertEquals(2f, s.update(eye, at(2f), 0), 1e-5f)
        // Target 4; after one half-life the gap halves: 2 + (4 - 2) / 2 = 3.
        assertEquals(3f, s.update(eye, at(4f), 100), 1e-3f)
        var v = 0f
        for (t in 200L..2_000L step 16) v = s.update(eye, at(4f), t)
        assertEquals(4f, v, 1e-3f)
    }

    @Test fun zeroHalfLifeFollowsAtOnce() {
        val s = ConstantViewSize(ConstantViewSizeConfig(halfLifeMs = 0f))
        s.update(eye, at(1f), 0)
        assertEquals(3f, s.update(eye, at(3f), 16), 1e-5f)
    }

    @Test fun resetJumpsAgain() {
        val s = ConstantViewSize()
        s.update(eye, at(1f), 0)
        s.reset()
        assertEquals(1f, s.scale, 0f)
        assertEquals(2f, s.update(eye, at(2f), 10), 1e-5f)
        assertTrue(s.update(eye, at(2f), 5) == 2f) // time going backwards does not overshoot
    }
}
