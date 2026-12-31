// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiSlot
import com.datamesh.xr.toolkit.testing.Allocations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test fun thePumpOverviewWithAHundredSceneEntities() {
        // The cover check against 100 entities, scattered on a grid ahead of the eye: its time grows with their number.
        val fixes = (0 until 100).associate { i ->
            "e-%03d".format(i) to EntityFix(Pose3(Vec3((i % 10 - 4.5f) * 1.2f, 0.4f + (i / 10 % 3) * 0.6f, -3f - i / 10 * 0.8f)),
                if (i % 4 == 0) null else Vec3(0.5f, 0.6f, 0.4f), if (i % 3 == 0) FixConfidence.APPROXIMATE else FixConfidence.LOCKED, 0L)
        }
        val scene = XrUiProbeScene(HeadPose.DEFAULT, fixes)
        val probe = XrUiProbe(limits, XrUiProbeConfig(scene = { scene }))
        val doc = XrUiDoc.parse(Pump.json("pump-overview")).orThrow()
        val actions = Pump.actions()
        val once = probe.probe(doc, actions)
        assertTrue("$once", once.issues.any { it.code == "probe.cover" })
        val m = Allocations.perFrame(listOf(doc), { probe }, warmupFrames = 500, measuredFrames = 500) { p, d -> sink = p.probe(d, actions) }
        Allocations.assertAtMost("XrUiProbe.probe, pump-overview, 100 scene entities (per view)", m, COVER_BYTES)
        // Far under one frame at 90 Hz (11 ms), though it runs once per view, off the frame loop.
        assertTrue("$m", m.nsPerFrame < 2_000_000.0)
    }

    private companion object {
        // The measured value plus 10 % (docs/performance.md).
        const val SIXTEEN_BYTES = 708_200.0
        const val SIXTEEN_FAR_BYTES = 403_800.0
        const val OVERVIEW_BYTES = 41_700.0
        // Measured 46,696 B on JDK 21 and 46,632 B on JDK 17 (CI's).
        const val COVER_BYTES = 51_400.0
    }
}
