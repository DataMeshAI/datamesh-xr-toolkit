// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import com.datamesh.xr.toolkit.render.MutableXrUiData
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.LimitsResult
import com.datamesh.xr.toolkit.spec.RuleProfile
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiDoc
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The example's views against the validator, with the app's own actions and data, under both built-in rule profiles
 * and every built-in device profile, with the industrial kit (the app) and without it (a host that shows the
 * fallbacks): the result for each view and pair is stated, so a change in a profile, the layout estimate, the kit's
 * sizes or a view shows up here.
 */
class ViewsValidationTest {
    private val actions = PumpActions.registry()
    private val data = MutableXrUiData().also { FakeDataSource().update(it, 0L) }

    private fun json(view: String) = File("src/main/assets/$view").readText()

    /**
     * The rule IDs of the errors expected for (view, rule profile, device profile); absent: the view is shown. Every
     * view of the example fits every built-in pair: the compact cards were made to fit the Aura's below band.
     */
    private val expectedErrors: Map<Triple<String, String, String>, List<String>> = emptyMap()

    @Test fun everyViewUnderEveryProfilePairWithTheKit() = everyPair(withKit = true)

    @Test fun everyViewUnderEveryProfilePairWithoutTheKit() = everyPair(withKit = false)

    private fun everyPair(withKit: Boolean) {
        val seen = mutableMapOf<Triple<String, String, String>, List<String>>()
        var checked = 0
        for (view in PumpViews.all) for (rule in listOf(RuleProfiles.IndustrialGlasses, RuleProfiles.ImmersiveVR)) {
            for (device in BuiltInDeviceProfiles.all) {
                checked++
                val errors = errors(view, rule, device.id, withKit)
                if (errors.isNotEmpty()) seen[Triple(view.substringAfterLast('/'), rule.id, device.id)] = errors
            }
        }
        assertEquals(5 * 2 * 5, checked)
        assertEquals("with the kit: $withKit", expectedErrors, seen)
    }

    @Test fun industrialGlassesOnTheAuraHasNoWarningsEither() {
        val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
        for (view in PumpViews.all) {
            val report = PumpViews.validator(limits, actions, data).validate(json(view))
            assertTrue("$view: $report", report.ok && report.warnings.isEmpty())
        }
    }

    @Test fun withoutTheKitEveryKitNodeIsAWarningOnly() {
        // A host without the kit shows the fallbacks: the views still pass, with a warning per kit node at most.
        val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
        for (view in PumpViews.all) {
            val report = PumpViews.validator(limits, actions, data, withKit = false).validate(json(view))
            assertTrue("$view: $report", report.ok)
        }
    }

    @Test fun withoutTheTrendDataTheDetailsAreRefused() {
        // The trend node falls back to text, but its binding is still checked: the app must supply the series.
        val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
        val partial = MutableXrUiData().apply { set(Pump.B.temp, "86.0") }
        val report = PumpViews.validator(limits, actions, partial, withKit = false).validate(json(PumpViews.Details))
        assertFalse(report.ok)
        assertEquals(listOf("V-DATA-001"), report.errors.map { it.rule })
    }

    @Test fun theViewsNameOnlyRegisteredActionsAndSuppliedData() {
        for (view in PumpViews.all) {
            val doc = XrUiDoc.parse(json(view)).orThrow()
            for (id in doc.actionIds()) assertTrue("$view: $id", actions.contains(id))
            for (id in doc.dataIds()) assertTrue("$view: $id", data.has(id))
        }
        // Every action the app registers is used by some view, and every navigation leads to a view of the example.
        val used = PumpViews.all.flatMap { XrUiDoc.parse(json(it)).orThrow().actionIds() }.toSet()
        assertEquals(actions.ids.toSet(), used)
        assertEquals(Pump.B.id, XrUiDoc.parse(json(PumpViews.Overview)).orThrow().anchors.single().entityId)   // "entity:pump-b"
    }

    /** The example's views are the conformance fixtures the other implementations test against. */
    @Test fun theViewsAreTheConformanceFixtures() {
        val dir = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "conformance/ui") }.firstOrNull { File(it, "pump-overview.json").isFile }
        assumeTrue("not inside the toolkit repository", dir != null)
        for (view in PumpViews.all) assertEquals(view, File(dir, view.substringAfterLast('/')).readText(), json(view))
    }

    private fun errors(view: String, rule: RuleProfile, deviceId: String, withKit: Boolean): List<String> {
        val device = BuiltInDeviceProfiles.byId(deviceId)!!
        return when (val r = LayoutLimits.of(rule, device)) {
            is LimitsResult.Incompatible -> listOf("incompatible")
            is LimitsResult.Ok -> PumpViews.validator(r.limits, actions, data, withKit).validate(json(view)).errors.map { it.rule }
        }
    }
}
