// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.device

import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.DisplayKind
import com.datamesh.xr.toolkit.spec.Source
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceProfilesTest {
    @After
    fun clearOverride() {
        DeviceProfiles.override = null
    }

    private fun signals(block: DeviceSignals.Builder.() -> Unit): DeviceSignals =
        DeviceSignals.Builder().apply { hasSpatialFeature = true }.apply(block).build()

    private fun rad(deg: Double) = Math.toRadians(deg).toFloat()

    @Test
    fun theOverrideWinsOverEverything() {
        val s = signals { manufacturer = "XREAL"; blendMode = "ALPHA_BLEND" }
        val d = DeviceProfiles.resolve(s, BuiltInDeviceProfiles.MetaQuest3)
        assertEquals(DeviceMatch.OVERRIDE, d.matchedBy)
        assertSame(BuiltInDeviceProfiles.MetaQuest3, d.profile)
    }

    @Test
    fun theGlobalOverrideIsUsedByDetect() {
        DeviceProfiles.override = BuiltInDeviceProfiles.GalaxyXr
        val d = DeviceProfiles.detect { signals { manufacturer = "XREAL" } }
        assertEquals(DeviceMatch.OVERRIDE, d.matchedBy)
        assertSame(BuiltInDeviceProfiles.GalaxyXr, d.profile)
    }

    @Test
    fun withoutTheSpatialFeatureThereIsNoProfile() {
        val d = DeviceProfiles.resolve(DeviceSignals.Builder().apply { manufacturer = "Google"; model = "Pixel" }.build())
        assertEquals(DeviceMatch.NOT_ANDROID_XR, d.matchedBy)
        assertNull(d.profile)
        assertTrue(d.evidence.any { DeviceProfiles.SPATIAL_FEATURE in it })
    }

    @Test
    fun theModelTableMatchesIgnoringCase() {
        val d = DeviceProfiles.resolve(signals { manufacturer = "Xreal"; model = "something" })
        assertEquals(DeviceMatch.MODEL_TABLE, d.matchedBy)
        assertSame(BuiltInDeviceProfiles.XrealAura, d.profile)
        assertTrue(d.evidence.any { it.startsWith("model table: xreal-aura (ASSUMED") })
    }

    @Test
    fun anUnknownDeviceFallsBackToGenericAndroidXr() {
        val d = DeviceProfiles.resolve(signals { manufacturer = "Acme"; model = "Visor" })
        assertEquals(DeviceMatch.FALLBACK, d.matchedBy)
        assertSame(BuiltInDeviceProfiles.GenericAndroidXr, d.profile)
        assertEquals(DisplayKind.OPTICAL_SEE_THROUGH, d.profile!!.display.kind.value)
    }

    @Test
    fun theRuntimeDisplayAppliesToAnUnknownDevice() {
        val d = DeviceProfiles.resolve(
            signals {
                manufacturer = "Acme"
                blendMode = "ALPHA_BLEND"
                fieldOfView = RuntimeFieldOfView(rad(-50.0), rad(45.0), rad(48.0), rad(-52.0))
            },
        )
        assertEquals(DeviceMatch.RUNTIME, d.matchedBy)
        val p = d.profile!!
        assertEquals(BuiltInDeviceProfiles.GENERIC_ANDROID_XR_ID, p.id)
        assertEquals(DisplayKind.VIDEO_PASSTHROUGH, p.display.kind.value)
        assertEquals(Source.MEASURED_RUNTIME, p.display.kind.source)
        assertEquals(false, p.display.additiveBlack!!.value)
        assertEquals(95.0, p.display.fovHDeg!!.value, 0.01)
        assertEquals(100.0, p.display.fovVDeg!!.value, 0.01)
        assertEquals(Source.MEASURED_RUNTIME, p.display.fovHDeg!!.source)
        // The comfort values stay the generic, conservative ones.
        assertEquals(BuiltInDeviceProfiles.GenericAndroidXr.comfort.viewBudgetHDeg, p.comfort.viewBudgetHDeg)
        assertEquals(BuiltInDeviceProfiles.GenericAndroidXr.comfort.minTargetDeg, p.comfort.minTargetDeg)
    }

    @Test
    fun theRuntimeReplacesTheModelTablesDisplayButKeepsItsComfort() {
        val d = DeviceProfiles.resolve(signals { manufacturer = "XREAL"; blendMode = "ALPHA_BLEND" })
        assertEquals(DeviceMatch.MODEL_TABLE, d.matchedBy)
        val p = d.profile!!
        assertEquals(BuiltInDeviceProfiles.XREAL_AURA_ID, p.id)
        assertEquals(DisplayKind.VIDEO_PASSTHROUGH, p.display.kind.value)
        assertEquals(BuiltInDeviceProfiles.XrealAura.comfort.viewBudgetHDeg, p.comfort.viewBudgetHDeg)
        assertEquals(BuiltInDeviceProfiles.XrealAura.platform.fullSpaceScale, p.platform.fullSpaceScale)
        assertEquals(BuiltInDeviceProfiles.XrealAura.input.headsetRegistersAsGamepad, p.input.headsetRegistersAsGamepad)
        assertEquals(BuiltInDeviceProfiles.XrealAura.gotchas, p.gotchas)
        assertEquals(BuiltInDeviceProfiles.XrealAura.display.fovDiagDeg, p.display.fovDiagDeg)
        assertTrue(d.evidence.any { "differs from xreal-aura" in it })
    }

    @Test
    fun anAdditiveRuntimeConfirmsTheAura() {
        val d = DeviceProfiles.resolve(signals { manufacturer = "XREAL"; blendMode = "ADDITIVE" })
        val kind = d.profile!!.display.kind
        assertEquals(DisplayKind.OPTICAL_SEE_THROUGH, kind.value)
        assertEquals(Source.MEASURED_RUNTIME, kind.source)
        assertFalse(d.evidence.any { "differs" in it })
    }

    @Test
    fun noDisplayAndUnreadValuesAreIgnored() {
        val d = DeviceProfiles.resolve(signals { manufacturer = "XREAL"; blendMode = "NO_DISPLAY" })
        assertSame(BuiltInDeviceProfiles.XrealAura, d.profile)
        assertTrue(d.evidence.contains("runtime blend mode: NO_DISPLAY (ignored)"))
        assertTrue(d.evidence.contains("runtime field of view: not read"))
    }

    @Test
    fun theDefaultFieldOfViewCountsAsNotRead() {
        val third = (Math.PI / 3).toFloat()
        val d = DeviceProfiles.resolve(signals { fieldOfView = RuntimeFieldOfView(-third, third, third, -third) })
        assertEquals(DeviceMatch.FALLBACK, d.matchedBy)
        assertSame(BuiltInDeviceProfiles.GenericAndroidXr, d.profile)
        assertTrue(d.evidence.any { "not plausible" in it })
    }

    @Test
    fun theFieldOfViewWorksWithEitherSignConvention() {
        val signed = RuntimeFieldOfView(rad(-30.0), rad(25.0), rad(20.0), rad(-22.0))
        val magnitudes = RuntimeFieldOfView(rad(30.0), rad(25.0), rad(20.0), rad(22.0))
        assertEquals(55f, signed.horizontalDeg, 0.01f)
        assertEquals(42f, signed.verticalDeg, 0.01f)
        assertEquals(signed.horizontalDeg, magnitudes.horizontalDeg, 0.001f)
        assertEquals(signed.verticalDeg, magnitudes.verticalDeg, 0.001f)
        assertTrue(signed.isPlausible)
        assertFalse(RuntimeFieldOfView(Float.NaN, 0.5f, 0.5f, 0.5f).isPlausible)
        assertFalse(RuntimeFieldOfView(0f, 0f, 0f, 0f).isPlausible)
    }

    @Test
    fun capabilitiesAndNotesAreEvidenceOnly() {
        val d = DeviceProfiles.resolve(
            signals {
                manufacturer = "Acme"
                spatialCapabilities = setOf("SPATIAL_UI", "PASSTHROUGH_CONTROL")
                handTrackingSupported = true
                notes += "render viewpoint: IllegalStateException"
            },
        )
        assertEquals(DeviceMatch.FALLBACK, d.matchedBy)
        assertSame(BuiltInDeviceProfiles.GenericAndroidXr, d.profile)
        assertTrue(d.evidence.contains("spatial capabilities: PASSTHROUGH_CONTROL, SPATIAL_UI"))
        assertTrue(d.evidence.contains("hand tracking supported: true"))
        assertTrue(d.evidence.contains("render viewpoint: IllegalStateException"))
        assertEquals("generic-android-xr (FALLBACK)", d.summary())
    }
}
