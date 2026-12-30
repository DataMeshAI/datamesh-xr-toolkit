// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiSlot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class XrUiPreDisplayCheckTest {
    private val rejected = mutableListOf<XrUiRejection>()
    private val reports = mutableListOf<XrUiPreDisplayReport>()

    private fun TestScope.host(limits: LayoutLimits?, check: XrUiCheck? = null) = XrUiHost(Pump.actions(), Pump.data(), this,
        limits = limits, check = check, onRejected = { rejected += it }, worker = StandardTestDispatcher(testScheduler))

    private val aura = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()

    @Test fun thePumpViewsPassOnEveryDeviceAndRuleProfile() = runTest {
        for (device in BuiltInDeviceProfiles.all) for (rule in RuleProfiles.all) {
            val limits = LayoutLimits.of(rule, device).orThrow()
            val h = host(limits, XrUiPreDisplayCheck(audit = true, onReport = { reports += it }))
            for (view in Pump.views) {
                h.submit(Pump.json(view)).join()
                assertTrue("$view on ${device.id} under ${rule.name}: $rejected", rejected.isEmpty())
                val r = reports.last()
                assertTrue(r.ok)
                assertNotNull(r.probe)
                // On every device the pump buttons are on panels the system's pointer drives: not probed.
                assertTrue(r.probe!!.targets.all { it.detail == "system-input target: not probed" })
                assertTrue(r.validateNanos > 0 && r.probeNanos > 0)
            }
        }
    }

    @Test fun onTheAuraEveryPumpViewIsShownAndTheTallOverviewRefused() = runTest {
        // The Aura's vertical field of view (derived, about 40.7 degrees) ends the below band at about 19.35 degrees.
        assertEquals(BuiltInDeviceProfiles.XrealAura.display.fovVDeg!!.value / 2 - LayoutLimits.FOV_EDGE_MARGIN_DEG, aura.belowBandDeg.endInclusive, 1e-9)
        val h = host(aura, XrUiPreDisplayCheck(audit = true, onReport = { reports += it }))
        for (view in Pump.views) {
            h.submit(Pump.json(view)).join()
            assertTrue("$view: $rejected", rejected.isEmpty())
            assertTrue("$view: ${reports.last()}", reports.last().ok && reports.last().probe!!.ok)
        }
        h.submit(Pump.json("pump-overview-tall")).join()
        assertEquals(listOf("V-LAYOUT-002"), rejected.single().errors.map { it.code })
    }

    @Test fun aHostWithLimitsChecksByDefault() = runTest {
        // Without an audit store, IndustrialGlasses refuses a view with a consequential action (V-ACT-003).
        val h = host(aura)
        h.submit(Pump.json("pump-record")).join()
        assertNull(h.doc)
        assertEquals(listOf("V-ACT-003"), rejected.single().errors.map { it.code })
        // An unregistered action is refused too, before anything is drawn.
        h.submit(Pump.json("pump-overview").replace("view.record", "view.unknown")).join()
        assertEquals("V-ACT-001", rejected.last().errors.single().code)
        h.submit(Pump.json("pump-overview")).join()
        assertEquals("pump-alarm.overview", h.doc?.id)
    }

    @Test fun noneTurnsTheChecksOff() = runTest {
        val h = host(aura, XrUiCheck.None)
        h.submit(Pump.json("pump-record")).join()
        assertEquals("pump-alarm.record", h.doc?.id)
        // Without limits there is no default check.
        val plain = host(null)
        plain.submit(Pump.json("pump-overview").replace("view.record", "view.unknown")).join()
        assertEquals("pump-alarm.overview", plain.doc?.id)
    }

    @Test fun theProbeRunsOnlyWhenTheValidatorPasses() = runTest {
        val check = XrUiPreDisplayCheck(onReport = { reports += it })
        host(aura, check).submit(Pump.json("pump-record")).join()
        val r = reports.single()
        assertTrue(!r.ok && r.probe == null && r.probeNanos == 0L)
        assertEquals(r, check.last)
    }

    @Test fun probeFindingsRefuseTheView() = runTest {
        // A hand menu of nine: the ninth is past the menu's last button.
        val buttons = (1..9).joinToString(", ") { """{"type": "button", "label": "Step $it", "action": "step.$it"}""" }
        val json = """{"schema": "datamesh-xr-ui/1.0", "id": "steps", "root": {"type": "column", "children": [
            {"type": "card", "slot": "hand", "children": [$buttons]}, {"type": "card", "children": [{"type": "text", "text": "Pick"}]}]}}"""
        val actions = XrActionRegistry().apply { for (i in 1..9) register(XrAction("step.$i", com.datamesh.xr.toolkit.spec.XrUiConfirm.NONE) {}) }
        val h = XrUiHost(actions, MutableXrUiData(), this, limits = aura, onRejected = { rejected += it },
            worker = StandardTestDispatcher(testScheduler))
        h.submit(json).join()
        assertNull(h.doc)
        val e = rejected.single().errors.single()
        assertEquals("probe.reach", e.code)
        assertEquals("root.children[0].children[8]", e.path)
        assertTrue(XrUiSlot.HAND !in h.slots)
    }

    @Test fun withoutLimitsTheCheckRefusesWithAReason() = runTest {
        host(null, XrUiPreDisplayCheck()).submit(Pump.json("pump-overview")).join()
        assertEquals("render.check", rejected.single().errors.single().code)
    }
}
