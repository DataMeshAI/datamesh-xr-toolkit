// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiSlot
import com.datamesh.xr.toolkit.testing.Allocations
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What one geometry probe costs (docs/performance.md, "Pre-display checks"): it runs once per view, off the frame
 * loop, so its budget is per view, not per frame. The time is printed for the baseline; its on-device target (16
 * controls in 20 ms) waits for a measurement on a headset.
 */
class ProbeBudgetTest {
    private val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
    // Poked panels at 0.55 m, within any built-in profile's reach: an app that pokes places the panel within reach.
    private val poke = XrUiProbeConfig(inputs = mapOf(XrUiSlot.BELOW to XrUiInput.POKE), distanceM = 0.55)
    private val far = XrUiProbeConfig(inputs = mapOf(XrUiSlot.BELOW to XrUiInput.FAR))

    /** One card of 16 buttons, four rows of four: the size the on-device target is set for. */
    private val sixteen: XrUiDoc = run {
        val rows = (0 until 4).joinToString(", ") { r ->
            """{"type": "row", "children": [""" + (0 until 4).joinToString(", ") { c ->
                """{"type": "button", "label": "B${r * 4 + c}", "action": "b.${r * 4 + c}"}"""
            } + "]}"
        }
        XrUiDoc.parse("""{"schema": "datamesh-xr-ui/1.0", "id": "sixteen", "root": {"type": "card", "slot": "below", "children": [$rows]}}""").orThrow()
    }
    private val sixteenActions = XrActionRegistry().apply { for (i in 0 until 16) register(XrAction("b.$i", XrUiConfirm.NONE) {}) }

    private var sink: XrUiProbeReport? = null

    @Test fun sixteenPokedButtons() {
        val probe = XrUiProbe(limits, poke)
        val once = probe.probe(sixteen, sixteenActions)
        assertEquals("$once", 16, once.probed.count { it.outcome == XrUiProbeOutcome.ONCE })
        val m = Allocations.perFrame(listOf(sixteen), { probe }, warmupFrames = 200, measuredFrames = 200) { p, d -> sink = p.probe(d, sixteenActions) }
        Allocations.assertAtMost("XrUiProbe.probe, 16 poked buttons (per view)", m, SIXTEEN_BYTES)
    }

    @Test fun sixteenFarButtons() {
        val probe = XrUiProbe(limits, far)
        val once = probe.probe(sixteen, sixteenActions)
        assertEquals("$once", 16, once.probed.count { it.outcome == XrUiProbeOutcome.ONCE })
        val m = Allocations.perFrame(listOf(sixteen), { probe }, warmupFrames = 200, measuredFrames = 200) { p, d -> sink = p.probe(d, sixteenActions) }
        Allocations.assertAtMost("XrUiProbe.probe, 16 far buttons (per view)", m, SIXTEEN_FAR_BYTES)
    }

    @Test fun thePumpOverviewWithSystemInput() {
        val probe = XrUiProbe(limits)
        val doc = XrUiDoc.parse(Pump.json("pump-overview")).orThrow()
        val actions = Pump.actions()
        val m = Allocations.perFrame(listOf(doc), { probe }, warmupFrames = 500, measuredFrames = 500) { p, d -> sink = p.probe(d, actions) }
        Allocations.assertAtMost("XrUiProbe.probe, pump-overview, system input (per view)", m, OVERVIEW_BYTES)
    }

    private companion object {
        // The measured value plus 10 % (docs/performance.md).
        const val SIXTEEN_BYTES = 708_200.0
        const val SIXTEEN_FAR_BYTES = 403_800.0
        const val OVERVIEW_BYTES = 41_700.0
    }
}
