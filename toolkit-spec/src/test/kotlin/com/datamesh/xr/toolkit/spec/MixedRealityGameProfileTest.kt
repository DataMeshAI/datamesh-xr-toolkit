// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** `MixedRealityGame@1`: its parameters, its JSON (the C# ProfilesTest checks the same string) and its intersections. */
class MixedRealityGameProfileTest {
    private val mr = RuleProfiles.MixedRealityGame

    @Test fun hasTheDesignedParameters() {
        assertEquals("MixedRealityGame@1", mr.name)
        assertEquals(mr, RuleProfiles.byName("MixedRealityGame@1"))
        assertEquals(4, mr.maxCards)
        assertEquals(10.0, mr.centralKeepOutDeg, 0.0)
        assertTrue(!mr.allowFullscreen && mr.allowOpaque && mr.allowWorld)
        assertEquals(XrUiConfirm.CONFIRM, mr.consequentialConfirm)
        assertEquals(RuleLevel.ERROR, mr.levelOf(XrUiRules.LAYOUT_002))
        assertEquals(RuleLevel.ERROR, mr.levelOf(XrUiRules.LAYOUT_003))
        assertEquals(RuleLevel.WARNING, mr.levelOf(XrUiRules.ACT_003))
        assertEquals(RuleLevel.WARNING, mr.levelOf(XrUiRules.TGT_002))
        assertEquals(RuleLevel.WARNING, mr.levelOf(XrUiRules.CLAIM_001))
        assertEquals(RuleLevel.WARNING, mr.levelOf(XrUiRules.ACT_004))
        for (r in XrUiRules.fixed) assertEquals(RuleLevel.ERROR, mr.levelOf(r))
    }

    @Test fun jsonIsTheSameInBothLanguages() {
        assertEquals(JSON, mr.toJson())
        val renamed = JSON.replace("\"id\":\"MixedRealityGame\"", "\"id\":\"MyGame\"")
        assertEquals(renamed, RuleProfile.fromJson(renamed).toJson())
    }

    @Test fun consequentialActionsAreAtLeastConfirmed() {
        val limits = LayoutLimits.of(mr, null).orThrow()
        assertEquals(XrUiConfirm.NONE, limits.confirmationFor(XrUiConfirm.NONE, null))
        assertEquals(XrUiConfirm.CONFIRM, limits.confirmationFor(XrUiConfirm.CONFIRM, null))
        assertEquals(XrUiConfirm.HOLD, limits.confirmationFor(XrUiConfirm.CONFIRM, XrUiConfirm.HOLD))
        assertEquals(XrUiConfirm.HOLD, limits.confirmationFor(XrUiConfirm.HOLD, null))
    }

    @Test fun onOpticalSeeThroughOpaqueBackgroundsGoOff() {
        val glasses = DeviceProfile.Builder("glasses-stub")
            .displayKind(Sourced(DisplayKind.OPTICAL_SEE_THROUGH, Source.PLATFORM_DOC)).build()
        val r = LayoutLimits.of(mr, glasses) as LimitsResult.Ok
        assertTrue(!r.limits.allowOpaque && !r.limits.allowFullscreen && r.limits.allowWorld)
        assertTrue(r.notes.toString(), r.notes.any { it.startsWith("opaque backgrounds not possible") })
    }

    companion object {
        /** As both languages write it. */
        const val JSON: String = "{\"schema\":\"datamesh-xr-rules/1.0\",\"id\":\"MixedRealityGame\",\"version\":1,\"viewBudgetHDeg\":100," +
            "\"viewBudgetVDeg\":80,\"maxCards\":4,\"minTargetDeg\":1.5,\"minTargetGapDeg\":0.25,\"minTextArcmin\":24,\"minStrokeArcmin\":1.5," +
            "\"panelDistanceM\":[0.5,3],\"nearReachM\":0.7,\"centralKeepOutDeg\":10,\"belowBandDeg\":[10,30],\"largePanelFraction\":0.5," +
            "\"defaultSlot\":\"below\",\"allowFullscreen\":false,\"allowOpaque\":true,\"allowWorld\":true,\"consequentialConfirm\":\"confirm\"," +
            "\"rules\":{\"V-ACT-003\":\"warning\",\"V-VOICE-001\":\"error\",\"V-LAYOUT-001\":\"error\",\"V-LAYOUT-002\":\"error\"," +
            "\"V-LAYOUT-003\":\"error\",\"V-LAYOUT-004\":\"error\",\"V-TEXT-001\":\"error\",\"V-TGT-001\":\"error\",\"V-TGT-002\":\"warning\"," +
            "\"V-SEE-001\":\"error\",\"V-CLAIM-001\":\"warning\",\"V-ACT-004\":\"warning\",\"V-ANCHOR-001\":\"off\"}}"
    }
}
