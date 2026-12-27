// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.coach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** [HandCoachPolicy] on a virtual clock. */
class HandCoachPolicyTest {
    private val config = HandCoachConfig(firstUseDelayMs = 1_000, idleMs = 10_000, maxDismissals = 2)

    @Test fun firstUseShowsAfterTheDelayEvenWithAHandUntilTheUserInteracts() {
        val p = HandCoachPolicy(config, startMs = 0)
        assertFalse(p.update(999, handTracked = false))
        assertTrue(p.update(1_000, handTracked = false))
        assertTrue("a hand alone is not the gesture", p.update(5_000, handTracked = true))
        p.onInteraction(6_000)
        assertFalse(p.visible)
        assertFalse(p.firstUse)
        assertFalse(p.update(6_001, handTracked = false))
    }

    @Test fun showsAgainAfterIdleWithNoHandAndNoInteraction() {
        val p = HandCoachPolicy(config, startMs = 0, firstUse = false)
        assertFalse(p.update(9_999, handTracked = false))
        assertTrue(p.update(10_000, handTracked = false))
        assertFalse("a tracked hand hides it", p.update(10_100, handTracked = true))
        assertFalse(p.update(20_099, handTracked = false))
        assertTrue(p.update(20_100, handTracked = false))
        p.onInteraction(20_200)
        assertFalse(p.update(30_199, handTracked = false))
        assertTrue(p.update(30_200, handTracked = false))
    }

    @Test fun aTrackedHandKeepsItHidden() {
        val p = HandCoachPolicy(config, startMs = 0, firstUse = false)
        for (t in 0L..60_000L step 500) assertFalse(p.update(t, handTracked = true))
    }

    @Test fun retiresAfterMaxDismissals() {
        val p = HandCoachPolicy(config, startMs = 0)
        assertTrue(p.update(1_000, false))
        p.dismiss(1_500)
        assertEquals(1, p.dismissals)
        assertFalse(p.update(11_499, false))
        assertTrue(p.update(11_500, false))
        p.dismiss(12_000)
        assertTrue(p.retired)
        assertFalse(p.update(1_000_000, false))
    }

    @Test fun rememberedDismissalsCarryOver() {
        assertFalse(HandCoachPolicy(config, startMs = 0, dismissals = 2).update(100_000, false))
        assertFalse(HandCoachPolicy(config.copy(maxDismissals = 0), startMs = 0).update(100_000, false))
    }
}
