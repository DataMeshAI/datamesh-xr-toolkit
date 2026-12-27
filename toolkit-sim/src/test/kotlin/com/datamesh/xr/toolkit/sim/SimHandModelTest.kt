// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sim

import com.datamesh.xr.toolkit.input.HandShape
import com.datamesh.xr.toolkit.input.HandShapeModel
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Test

/** The simulator's hand is the core [HandShapeModel]: same joints for the same curls. */
class SimHandModelTest {
    private val presets = listOf(
        FingerCurls.OPEN to HandShape.OPEN, FingerCurls.POINTING to HandShape.POINTING,
        FingerCurls.AIMING to HandShape.AIMING, FingerCurls.PINCHING to HandShape.PINCHING,
        FingerCurls(0.2f, 0.4f, 0.6f, 0.8f, 1f, 0.3f) to HandShape(0.2f, 0.4f, 0.6f, 0.8f, 1f, 0.3f),
    )

    @Test fun simDelegatesToTheCoreModel() {
        val palm = Pose3(Vec3(0.1f, 1.2f, -0.4f), Quat.axisAngle(Vec3.UP, 0.7f))
        for (side in HandSide.entries) for ((curls, shape) in presets) {
            assertEquals(HandShapeModel.local(side, shape), SimHandModel.local(side, curls))
            assertEquals(HandShapeModel.joints(side, palm, shape), SimHandModel.joints(side, palm, curls))
        }
    }
}
