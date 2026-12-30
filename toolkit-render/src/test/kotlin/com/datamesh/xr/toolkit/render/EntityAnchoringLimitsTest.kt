// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.solvers.DirectionalIndicatorConfig
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.DeviceProfile
import com.datamesh.xr.toolkit.spec.DisplayKind
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.Source
import com.datamesh.xr.toolkit.spec.Sourced
import org.junit.Assert.assertEquals
import org.junit.Test

/** The layout limits' numbers for the entity arrow and the beside-anchor card. */
class EntityAnchoringLimitsTest {
    private fun assumed(v: Double) = Sourced(v, Source.ASSUMED)
    private val glasses = DeviceProfile.Builder("glasses-stub")
        .displayKind(Sourced(DisplayKind.OPTICAL_SEE_THROUGH, Source.PLATFORM_DOC))
        .viewBudgetHDeg(assumed(55.0)).viewBudgetVDeg(assumed(30.0))
        .indicatorHalfFovHDeg(assumed(25.0)).indicatorHalfFovVDeg(assumed(15.0))
        .build()
    private val headset = DeviceProfile.Builder("headset-stub")
        .displayKind(Sourced(DisplayKind.VIDEO_PASSTHROUGH, Source.PLATFORM_DOC))
        .build()

    @Test fun theArrowUsesTheDeviceHalfAngles() {
        val c = LayoutLimits.of(RuleProfiles.IndustrialGlasses, glasses).orThrow().directionalIndicatorConfig()
        assertEquals(25f, c.halfFovHorizontalDeg, 0f)
        assertEquals(15f, c.halfFovVerticalDeg, 0f)
        assertEquals(DirectionalIndicatorConfig().hysteresisDeg, c.hysteresisDeg, 0f)
    }

    @Test fun theBuiltInGlassesProfileGivesItsHalfAngles() {
        val c = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow().directionalIndicatorConfig()
        assertEquals(25f, c.halfFovHorizontalDeg, 0f)
        assertEquals(15f, c.halfFovVerticalDeg, 0f)
    }

    @Test fun withoutDeviceValuesTheDefaultsStay() {
        val base = DirectionalIndicatorConfig(edgeInset = 0.2f)
        assertEquals(base, LayoutLimits.of(RuleProfiles.IndustrialGlasses, headset).orThrow().directionalIndicatorConfig(base))
        assertEquals(DirectionalIndicatorConfig(), LayoutLimits.of(RuleProfiles.IndustrialGlasses, null).orThrow().directionalIndicatorConfig())
    }

    @Test fun theCardStaysWithinThePanelDistancesAndHalfTheViewBudget() {
        val l = LayoutLimits.of(RuleProfiles.IndustrialGlasses, glasses).orThrow()
        val c = l.besideAnchorConfig(gapDeg = 3f)
        assertEquals(l.panelDistanceM.start.toFloat(), c.minDistanceM, 0f)
        assertEquals(l.panelDistanceM.endInclusive.toFloat(), c.maxDistanceM, 0f)
        assertEquals(27.5f, c.maxYawFromGazeDeg, 0f)
        assertEquals(3f, c.gapDeg, 0f)
    }
}
