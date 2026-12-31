// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RuleProfileTest {
    @Test fun builtInsHaveTheDesignedParameters() {
        val ind = RuleProfiles.IndustrialGlasses
        assertEquals("IndustrialGlasses@1", ind.name)
        assertEquals(2, ind.maxCards)
        assertEquals(10.0, ind.centralKeepOutDeg, 0.0)
        assertEquals(XrUiSlot.BELOW, ind.defaultSlot)
        assertEquals(XrUiConfirm.HOLD, ind.consequentialConfirm)
        assertTrue(!ind.allowFullscreen && !ind.allowOpaque && !ind.allowWorld)
        assertEquals(RuleLevel.ERROR, ind.levelOf(XrUiRules.ACT_003))
        assertEquals(RuleLevel.WARNING, ind.levelOf(XrUiRules.CLAIM_001))

        val vr = RuleProfiles.ImmersiveVR
        assertEquals(6, vr.maxCards)
        assertEquals(XrUiConfirm.CONFIRM, vr.consequentialConfirm)
        assertTrue(vr.allowFullscreen && vr.allowOpaque && vr.allowWorld)
        assertEquals(RuleLevel.OFF, vr.levelOf(XrUiRules.LAYOUT_002))
        assertEquals(RuleLevel.WARNING, vr.levelOf(XrUiRules.TGT_002))
        assertEquals(RuleLevel.WARNING, vr.levelOf(XrUiRules.ACT_003))
        for (r in XrUiRules.fixed) assertEquals(RuleLevel.ERROR, vr.levelOf(r))
        assertEquals(vr, RuleProfiles.byName("ImmersiveVR@1"))
        assertNull(RuleProfiles.byName("ImmersiveVR@2"))
    }

    @Test fun aCustomProfileExtendsABuiltInOne() {
        val p = RuleProfile.fromJson(
            """{"schema":"datamesh-xr-rules/1.0","id":"SiteGlasses","version":2,"extends":"IndustrialGlasses@1",
               "maxCards":1,"viewBudgetHDeg":50,"rules":{"V-TGT-002":"warning","V-CLAIM-001":"off"}}""",
        )
        assertEquals("SiteGlasses@2", p.name)
        assertEquals("IndustrialGlasses@1", p.extends)
        assertEquals(1, p.maxCards)
        assertEquals(50.0, p.viewBudgetHDeg, 0.0)
        assertEquals(35.0, p.viewBudgetVDeg, 0.0)
        assertEquals(RuleLevel.WARNING, p.levelOf(XrUiRules.TGT_002))
        assertEquals(RuleLevel.OFF, p.levelOf(XrUiRules.CLAIM_001))
        assertEquals(RuleLevel.ERROR, p.levelOf(XrUiRules.LAYOUT_002))
    }

    @Test fun jsonRoundTrips() {
        for (p in RuleProfiles.all) {
            val renamed = p.toJson().replace("\"id\":\"${p.id}\"", "\"id\":\"My${p.id}\"")
            val again = RuleProfile.fromJson(renamed)
            assertEquals(renamed, again.toJson())
        }
        val custom = RuleProfile.fromJson("""{"schema":"datamesh-xr-rules/1.0","id":"A","version":1,"extends":"ImmersiveVR@1"}""")
        assertEquals(custom, RuleProfile.fromJson(custom.toJson()))
        // A custom profile can extend another custom one when it is passed as a base.
        val b = RuleProfile.fromJson(
            """{"schema":"datamesh-xr-rules/1.0","id":"B","version":1,"extends":"A@1","maxCards":3}""",
            RuleProfiles.all + custom,
        )
        assertEquals(3, b.maxCards)
        assertTrue(b.allowWorld)
    }

    @Test fun badProfilesAreRefusedWithAReason() {
        val head = """"schema":"datamesh-xr-rules/1.0","version":1"""
        val cases = mapOf(
            """{$head,"id":"IndustrialGlasses","extends":"IndustrialGlasses@1"}""" to "built-in",
            """{$head,"id":"X","extends":"Nope@1"}""" to "no profile named",
            """{$head,"id":"X"}""" to "is required without",
            """{$head,"id":"X","extends":"IndustrialGlasses@1","rules":{"V-ACT-002":"off"}}""" to "always an error",
            """{$head,"id":"X","extends":"IndustrialGlasses@1","rules":{"V-NEW-001":"error"}}""" to "closed",
            """{$head,"id":"X","extends":"IndustrialGlasses@1","rules":{"V-CLAIM-001":"error"}}""" to "heuristic",
            """{$head,"id":"X","extends":"MixedRealityGame@1","rules":{"V-ANCHOR-001":"error"}}""" to "reminder",
            """{$head,"id":"X","extends":"IndustrialGlasses@1","maxCards":0}""" to "maxCards",
            """{$head,"id":"X","extends":"IndustrialGlasses@1","maxCards":1.5}""" to "whole number",
            """{$head,"id":"X","extends":"IndustrialGlasses@1","panelDistanceM":[2,1]}""" to "panelDistanceM",
            """{$head,"id":"X","extends":"IndustrialGlasses@1","consequentialConfirm":"none"}""" to "confirm or hold",
            """{$head,"id":"X","extends":"IndustrialGlasses@1","defaultSlot":"beside-anchor"}""" to "beside-anchor",
            """{$head,"id":"X","extends":"IndustrialGlasses@1","colour":"red"}""" to "unknown key",
            """{$head,"id":"X","extends":"IndustrialGlasses@1",}""" to "rule profile:",
            """{"schema":"datamesh-xr-ui/1.0","id":"X","version":1}""" to "schema",
        )
        for ((json, reason) in cases) {
            try {
                RuleProfile.fromJson(json)
                fail("accepted $json")
            } catch (e: IllegalArgumentException) {
                assertTrue("$json: ${e.message}", e.message!!.contains(reason))
            }
        }
    }

    @Test fun anchorRuleIsAWarningOrOff() {
        assertEquals(RuleLevel.WARNING, RuleProfiles.IndustrialGlasses.levelOf(XrUiRules.ANCHOR_001))
        assertEquals(RuleLevel.WARNING, RuleProfiles.ImmersiveVR.levelOf(XrUiRules.ANCHOR_001))
        assertEquals(RuleLevel.OFF, RuleProfiles.MixedRealityGame.levelOf(XrUiRules.ANCHOR_001))
        // A profile without "extends" written before the rule existed leaves it out: a warning.
        val full = RuleProfiles.IndustrialGlasses.toJson().replace("\"id\":\"IndustrialGlasses\"", "\"id\":\"Old\"")
            .replace(",\"V-ANCHOR-001\":\"warning\"", "")
        assertTrue(full, "V-ANCHOR-001" !in full)
        assertEquals(RuleLevel.WARNING, RuleProfile.fromJson(full).levelOf(XrUiRules.ANCHOR_001))
        val off = RuleProfile.fromJson("""{"schema":"datamesh-xr-rules/1.0","id":"Quiet","version":1,"extends":"IndustrialGlasses@1",""" +
            """"rules":{"V-ANCHOR-001":"off"}}""")
        assertEquals(RuleLevel.OFF, off.levelOf(XrUiRules.ANCHOR_001))
    }

    @Test fun rulesAreClosed() {
        assertEquals(21, XrUiRules.all.size)
        assertEquals(XrUiRules.all.toSet().size, XrUiRules.all.size)
        try {
            RuleProfiles.IndustrialGlasses.levelOf("V-NEW-001")
            fail()
        } catch (_: IllegalArgumentException) {
        }
    }
}
