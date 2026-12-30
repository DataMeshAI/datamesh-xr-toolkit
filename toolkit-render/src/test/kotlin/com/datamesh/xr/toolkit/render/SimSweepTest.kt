// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.sim.SimSweepOutcome
import com.datamesh.xr.toolkit.sim.SimTarget
import com.datamesh.xr.toolkit.sim.SimTargetKind
import com.datamesh.xr.toolkit.sim.SimTargetSweep
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The full check (CI and debug only: toolkit-sim is a test dependency here): simulated hands press every control the
 * toolkit's engines handle, in the same engines the geometry probe uses, wired the way docs/render.md shows.
 */
class SimSweepTest {
    private fun sweep(doc: XrUiDoc, actions: XrActionRegistry, limits: LayoutLimits, config: XrUiProbeConfig) =
        XrUiProbe(limits, config).place(doc, actions).let { targets ->
            val engines = XrUiTargetEngines(targets, config)
            val simTargets = targets.filter { it.enabled && it.input != XrUiInput.SYSTEM }.map { t ->
                val kind = when (t.input) {
                    XrUiInput.FAR -> SimTargetKind.FAR
                    XrUiInput.HAND_MENU -> SimTargetKind.HAND_MENU
                    else -> SimTargetKind.POKE
                }
                SimTarget(t.path, kind) {
                    if (t.input == XrUiInput.HAND_MENU) engines.menuButtonPose(t.menuIndex)
                    else t.centre?.let { Pose3(it, t.panel!!.rotation) }
                }
            }
            SimTargetSweep(config.head).run(simTargets) { frame -> engines.update(frame)?.path }
        }

    @Test fun simulatedHandsPressEveryPumpButtonOnceOnEveryDevice() {
        for (device in BuiltInDeviceProfiles.all) for (input in listOf(XrUiInput.POKE, XrUiInput.FAR)) {
            val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, device).orThrow()
            val config = XrUiProbeConfig(inputs = mapOf(XrUiSlot.BELOW to input, XrUiSlot.BESIDE_ANCHOR to input))
            for (view in Pump.views) {
                val results = sweep(XrUiDoc.parse(Pump.json(view)).orThrow(), Pump.actions(), limits, config)
                assertTrue(results.isNotEmpty())
                for (r in results) assertEquals("$view on ${device.id} with $input: $r", SimSweepOutcome.ONCE, r.outcome)
            }
        }
    }

    @Test fun simulatedHandsOpenTheHandMenuAndPressEachButton() {
        val buttons = (1..4).joinToString(", ") { """{"type": "button", "label": "Step $it", "action": "step.$it"}""" }
        val doc = XrUiDoc.parse("""{"schema": "datamesh-xr-ui/1.0", "id": "steps", "root": {"type": "column", "children": [
            {"type": "card", "slot": "hand", "children": [$buttons]}, {"type": "card", "children": [{"type": "text", "text": "Pick"}]}]}}""").orThrow()
        val actions = XrActionRegistry().apply { for (i in 1..4) register(XrAction("step.$i", XrUiConfirm.NONE) {}) }
        val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
        val results = sweep(doc, actions, limits, XrUiProbeConfig())
        assertEquals(4, results.size)
        for (r in results) assertEquals("$r", SimSweepOutcome.ONCE, r.outcome)
    }
}
