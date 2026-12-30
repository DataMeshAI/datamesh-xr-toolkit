// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutLimitsTest {
    private fun assumed(v: Double) = Sourced(v, Source.ASSUMED)

    /** Stand-ins with the comfort starting points the design gives an optical see-through glasses and a headset. */
    private val glasses = DeviceProfile.Builder("glasses-stub")
        .displayKind(Sourced(DisplayKind.OPTICAL_SEE_THROUGH, Source.PLATFORM_DOC))
        .viewBudgetHDeg(assumed(55.0)).viewBudgetVDeg(assumed(30.0)).minTargetDeg(assumed(2.0))
        .fontScale(Sourced(1.3, Source.MEASURED)).fullSpaceScale(Sourced(1.75, Source.MEASURED))
        .indicatorHalfFovHDeg(assumed(25.0)).indicatorHalfFovVDeg(assumed(15.0))
        .build()

    private val headset = DeviceProfile.Builder("headset-stub")
        .displayKind(Sourced(DisplayKind.VIDEO_PASSTHROUGH, Source.PLATFORM_DOC))
        .viewBudgetHDeg(assumed(80.0)).minTargetDeg(assumed(1.5))
        .build()

    @Test fun upperLimitsTakeTheSmallerValue() {
        val l = LayoutLimits.of(RuleProfiles.IndustrialGlasses, glasses).orThrow()
        assertEquals(55.0, l.viewBudgetHDeg, 0.0)
        assertEquals(30.0, l.viewBudgetVDeg, 0.0)
        assertEquals(60.0, LayoutLimits.of(RuleProfiles.IndustrialGlasses, headset).orThrow().viewBudgetHDeg, 0.0)
        assertEquals(2, l.maxCards)
    }

    @Test fun lowerLimitsTakeTheLargerValue() {
        assertEquals(2.0, LayoutLimits.of(RuleProfiles.IndustrialGlasses, headset).orThrow().minTargetDeg, 0.0)
        assertEquals(2.0, LayoutLimits.of(RuleProfiles.ImmersiveVR, glasses).orThrow().minTargetDeg, 0.0)
        assertEquals(1.5, LayoutLimits.of(RuleProfiles.ImmersiveVR, headset).orThrow().minTargetDeg, 0.0)
    }

    @Test fun aValueOnlyOneSideGivesIsUsed() {
        val l = LayoutLimits.of(RuleProfiles.ImmersiveVR, headset).orThrow()
        assertEquals(80.0, l.viewBudgetVDeg, 0.0)
        assertEquals(1.0, l.fontScale, 0.0)
        assertNull(l.indicatorHalfFovHDeg)
        val g = LayoutLimits.of(RuleProfiles.ImmersiveVR, glasses).orThrow()
        assertEquals(25.0, g.indicatorHalfFovHDeg!!, 0.0)
        assertEquals(1.75, g.fullSpaceScale, 0.0)
    }

    @Test fun rangesIntersect() {
        val d = DeviceProfile.Builder("d").panelDistanceM(Sourced(1.0..4.0, Source.VENDOR_SPEC)).build()
        val l = LayoutLimits.of(RuleProfiles.IndustrialGlasses, d).orThrow()
        assertEquals(1.0, l.panelDistanceM.start, 0.0)
        assertEquals(2.5, l.panelDistanceM.endInclusive, 0.0)
    }

    @Test fun disjointRangesAreIncompatible() {
        val d = DeviceProfile.Builder("far").panelDistanceM(Sourced(3.0..5.0, Source.VENDOR_SPEC)).build()
        val r = LayoutLimits.of(RuleProfiles.IndustrialGlasses, d)
        assertTrue(r is LimitsResult.Incompatible)
        assertTrue((r as LimitsResult.Incompatible).reasons.single().startsWith("panelDistanceM:"))
    }

    @Test fun aBudgetSmallerThanTheSmallestViewIsIncompatible() {
        val d = DeviceProfile.Builder("tiny").viewBudgetHDeg(assumed(3.0)).viewBudgetVDeg(assumed(3.0)).build()
        val r = LayoutLimits.of(RuleProfiles.IndustrialGlasses, d) as LimitsResult.Incompatible
        assertEquals(listOf("viewBudgetHDeg", "viewBudgetVDeg"), r.reasons.map { it.substringBefore(':') })
    }

    @Test fun switchesNeedBothSides() {
        val vr = LayoutLimits.of(RuleProfiles.ImmersiveVR, headset).orThrow()
        assertTrue(vr.allowFullscreen && vr.allowOpaque && vr.allowWorld)
        val ind = LayoutLimits.of(RuleProfiles.IndustrialGlasses, headset).orThrow()
        assertFalse(ind.allowFullscreen || ind.allowOpaque || ind.allowWorld)
    }

    @Test fun immersiveOnSeeThroughIsADowngradeNotAnEmptySet() {
        val r = LayoutLimits.of(RuleProfiles.ImmersiveVR, glasses) as LimitsResult.Ok
        assertFalse(r.limits.allowFullscreen)
        assertFalse(r.limits.allowOpaque)
        assertTrue(r.limits.allowWorld)
        assertEquals(2, r.notes.size)
        assertTrue(r.notes[0].startsWith("fullscreen not possible on optical see-through"))
        assertTrue((LayoutLimits.of(RuleProfiles.IndustrialGlasses, glasses) as LimitsResult.Ok).notes.isEmpty())
    }

    @Test fun ruleOnlyValuesAreCopied() {
        val l = LayoutLimits.of(RuleProfiles.IndustrialGlasses, glasses).orThrow()
        assertEquals(10.0, l.centralKeepOutDeg, 0.0)
        assertEquals(XrUiSlot.BELOW, l.defaultSlot)
        assertEquals(RuleLevel.ERROR, l.levelOf(XrUiRules.ACT_003))
        assertEquals(RuleLevel.WARNING, LayoutLimits.of(RuleProfiles.ImmersiveVR, glasses).orThrow().levelOf(XrUiRules.ACT_003))
        assertTrue(l.seeThrough)
    }

    @Test fun withoutADeviceTheRuleProfileApplies() {
        val l = LayoutLimits.of(RuleProfiles.ImmersiveVR, null).orThrow()
        assertEquals(100.0, l.viewBudgetHDeg, 0.0)
        assertTrue(l.allowFullscreen)
        assertNull(l.displayKind)
        assertFalse(l.seeThrough)
    }

    @Test fun unverifiedDeviceValuesAreFlagged() {
        val l = LayoutLimits.of(RuleProfiles.IndustrialGlasses, glasses).orThrow()
        assertEquals(listOf("viewBudgetHDeg", "viewBudgetVDeg"), l.unverified)
        // The device's 2.0 degrees equals the rule's: the rule's value binds, nothing to flag.
        assertFalse("minTargetDeg" in l.unverified)
        val measured = DeviceProfile.Builder("m").viewBudgetHDeg(Sourced(50.0, Source.MEASURED)).build()
        assertTrue(LayoutLimits.of(RuleProfiles.IndustrialGlasses, measured).orThrow().unverified.isEmpty())
    }

    @Test fun consequentialActionsAreRaisedToTheProfilesLevel() {
        val ind = LayoutLimits.of(RuleProfiles.IndustrialGlasses, null).orThrow()
        val vr = LayoutLimits.of(RuleProfiles.ImmersiveVR, null).orThrow()
        assertEquals(XrUiConfirm.HOLD, ind.confirmationFor(XrUiConfirm.CONFIRM, null))
        assertEquals(XrUiConfirm.NONE, ind.confirmationFor(XrUiConfirm.NONE, null))
        assertEquals(XrUiConfirm.CONFIRM, ind.confirmationFor(XrUiConfirm.NONE, XrUiConfirm.CONFIRM))
        assertEquals(XrUiConfirm.CONFIRM, vr.confirmationFor(XrUiConfirm.CONFIRM, null))
        assertEquals(XrUiConfirm.HOLD, vr.confirmationFor(XrUiConfirm.CONFIRM, XrUiConfirm.HOLD))
        // A weaker described level never lowers the registered one (V-ACT-002 refuses it besides).
        assertEquals(XrUiConfirm.HOLD, vr.confirmationFor(XrUiConfirm.HOLD, XrUiConfirm.NONE))
    }

    @Test fun builderRefusesBadValues() {
        for (bad in listOf<() -> Unit>(
            { DeviceProfile.Builder(" ") },
            { DeviceProfile.Builder("x").viewBudgetHDeg(assumed(0.0)) },
            { DeviceProfile.Builder("x").minTargetGapDeg(assumed(-1.0)) },
            { DeviceProfile.Builder("x").panelDistanceM(Sourced(2.0..1.0, Source.ASSUMED)) },
        )) {
            try { bad(); throw AssertionError("accepted") } catch (_: IllegalArgumentException) {}
        }
    }

    @Test fun sourcedKeepsItsEvidence() {
        val s = Sourced(70.0, Source.PRESS, "A4", "diagonal; horizontal not verified")
        assertTrue(s.unverified)
        assertEquals("diagonal; horizontal not verified", s.note)
        assertEquals(Sourced(70.0, Source.PRESS, "A4", "diagonal; horizontal not verified"), s)
        assertFalse(Sourced(1, Source.MEASURED_RUNTIME).unverified)
        val d = DeviceProfile.Builder("x").fovDiagDeg(s).resolutionPerEye(Sourced(PixelSize(1920, 1200), Source.PRESS)).build()
        assertEquals(PixelSize(1920, 1200), d.display.resolutionPerEye!!.value)
        assertNull(d.display.fovHDeg)
        assertTrue(d.display.seeThrough)
        assertEquals(Source.ASSUMED, d.display.kind.source)
    }
}
