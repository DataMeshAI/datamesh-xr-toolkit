// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.render.XrUiPlacement
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.math.Vec3
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pump views bundled for [GeneratedUiPanels] are the conformance fixtures, and each one fits from a level head. */
class GeneratedUiPanelsTest {
    @Test fun theBundledViewsAreTheFixtures() {
        for (name in PumpViews) {
            assertArrayEquals("assets/ui/$name.json: copy conformance/ui/$name.json over it",
                File("../conformance/ui/$name.json").readBytes(), File("src/main/assets/ui/$name.json").readBytes())
        }
    }

    @Test fun theViewsArePlacedInBudget() {
        val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.GenericAndroidXr).orThrow()
        for (name in PumpViews) {
            val doc = XrUiDoc.parse(File("src/main/assets/ui/$name.json").readText()).doc!!
            val p = XrUiPlacement.place(doc, limits, Pose3(Vec3(0f, 1.6f, 0f)))
            assertTrue("$name: $p", p.inBudget && p.clearOfKeepOut)
        }
    }
}
