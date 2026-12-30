// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class BuiltInDeviceProfilesTest {
    private val all = BuiltInDeviceProfiles.all

    private fun sourced(p: DeviceProfile): Map<String, Sourced<*>> = p.sourcedValues().toMap()

    @Test
    fun fiveProfilesWithTheDocumentedIds() {
        assertEquals(
            listOf("xreal-aura", "galaxy-xr", "meta-quest-3", "generic-android-xr", "generic-openxr"),
            all.map { it.id },
        )
        for (p in all) assertSame(p, BuiltInDeviceProfiles.byId(p.id))
        assertNull(BuiltInDeviceProfiles.byId("pico-4-ultra"))
    }

    @Test
    fun everyValueNamesASource() {
        for (p in all) {
                        for ((name, v) in sourced(p)) assertTrue("${p.id} $name has a reference", v.ref.isNotBlank())
            assertEquals(sourced(p).filter { it.value.unverified }.keys, p.unverifiedValues().filter { it in sourced(p) }.toSet())
        }
    }

    @Test
    fun onlyTheAuraIsTestedAndOnlyWithTheKotlinLibraries() {
        for (p in all) for (stack in XrStack.entries) {
            val tested = p.id == BuiltInDeviceProfiles.XREAL_AURA_ID && stack == XrStack.JETPACK_XR
            assertEquals("${p.id} on $stack", tested, p.tier(stack) == SupportTier.TESTED)
        }
        assertEquals(SupportTier.NOT_SUPPORTED, BuiltInDeviceProfiles.MetaQuest3.tier(XrStack.JETPACK_XR))
        assertEquals(SupportTier.NOT_SUPPORTED, BuiltInDeviceProfiles.GenericOpenXr.tier(XrStack.JETPACK_XR))
        assertEquals(setOf(XrStack.OPENXR_GODOT), BuiltInDeviceProfiles.MetaQuest3.stack)
    }

    @Test
    fun theAurasFieldOfViewIsOnlyThePressDiagonal() {
        val d = BuiltInDeviceProfiles.XrealAura.display
        assertNull(d.fovHDeg)
        assertNull(d.fovVDeg)
        assertEquals(70.0, d.fovDiagDeg!!.value, 0.0)
        assertEquals(Source.PRESS, d.fovDiagDeg!!.source)
        assertTrue(d.fovDiagDeg!!.unverified)
    }

    @Test
    fun theAurasBudgetsAreOursNotMeasured() {
        val c = BuiltInDeviceProfiles.XrealAura.comfort
        assertEquals(55.0, c.viewBudgetHDeg!!.value, 0.0)
        assertEquals(Source.ASSUMED, c.viewBudgetHDeg!!.source)
        assertEquals(Source.ASSUMED, c.viewBudgetVDeg!!.source)
        assertEquals(Source.ASSUMED, c.minTargetDeg!!.source)
        assertEquals(Source.MEASURED, c.fontScale!!.source)
        assertEquals(Source.MEASURED, BuiltInDeviceProfiles.XrealAura.platform.fullSpaceScale!!.source)
    }

    @Test
    fun conflictingFiguresSaySo() {
        val quest = BuiltInDeviceProfiles.MetaQuest3.display.fovHDeg!!
        assertEquals(110.0, quest.value, 0.0)
        assertTrue("104" in quest.note.orEmpty())
        val galaxy = BuiltInDeviceProfiles.GalaxyXr.display.resolutionPerEye!!
        assertEquals(Source.PRESS, galaxy.source)
        assertTrue("27" in galaxy.note.orEmpty() && "29" in galaxy.note.orEmpty())
        for (v in sourced(BuiltInDeviceProfiles.GalaxyXr).values) {
            assertFalse("Galaxy XR has no measured value", v.source == Source.MEASURED || v.source == Source.MEASURED_RUNTIME)
        }
    }

    @Test
    fun theGenericProfilesAreConservative() {
        val known = listOf(BuiltInDeviceProfiles.XrealAura, BuiltInDeviceProfiles.GalaxyXr, BuiltInDeviceProfiles.MetaQuest3)
        for (g in listOf(BuiltInDeviceProfiles.GenericAndroidXr, BuiltInDeviceProfiles.GenericOpenXr)) {
            assertEquals(DisplayKind.OPTICAL_SEE_THROUGH, g.display.kind.value)
            assertEquals(Source.ASSUMED, g.display.kind.source)
            assertTrue(known.all { g.comfort.viewBudgetHDeg!!.value <= it.comfort.viewBudgetHDeg!!.value })
            assertTrue(known.all { g.comfort.minTargetDeg!!.value >= it.comfort.minTargetDeg!!.value })
        }
        assertEquals(40.0, BuiltInDeviceProfiles.GenericAndroidXr.comfort.viewBudgetHDeg!!.value, 0.0)
    }

    @Test
    fun everyGotchaIsAHeadingOfTheGotchasPage() {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "docs/android-xr-gotchas.md").isFile) dir = dir.parentFile
        val page = File(requireNotNull(dir) { "repository root not found" }, "docs/android-xr-gotchas.md").readText()
        val anchors = Regex("^#{2,4} (.+)$", RegexOption.MULTILINE).findAll(page).map { slug(it.groupValues[1]) }.toSet()
        for (p in all) {
            assertTrue("${p.id} lists gotchas", p.gotchas.isNotEmpty())
            for (g in p.gotchas) assertTrue("${p.id}: $g is a heading", g in anchors)
        }
        for (p in all) for ((name, v) in sourced(p)) {
            val anchor = Regex("android-xr-gotchas\\.md#([a-z0-9-]+)").find(v.ref)?.groupValues?.get(1) ?: continue
            assertTrue("${p.id} $name: #$anchor is a heading", anchor in anchors)
        }
    }

    @Test
    fun theModelTableMapsToBuiltInProfiles() {
        for (e in DeviceModelTable.entries) {
            assertNotNull(e.profileId, BuiltInDeviceProfiles.byId(e.profileId))
            assertEquals("no device string has been recorded yet", Source.ASSUMED, e.source)
        }
        assertEquals(BuiltInDeviceProfiles.XREAL_AURA_ID, DeviceModelTable.match("XREAL", "Aura")?.profileId)
        assertEquals(BuiltInDeviceProfiles.GALAXY_XR_ID, DeviceModelTable.match("samsung", "SM-X")?.profileId)
        assertNull(DeviceModelTable.match("Google", "Pixel"))
        assertNull(DeviceModelTable.match(null, null))
    }

    @Test
    fun unverifiedMeansPressOrOurs() {
        for (s in Source.entries) {
            val v = Sourced(1, s, "ref")
            assertEquals(s == Source.PRESS || s == Source.ASSUMED, v.unverified)
        }
    }

    // GitHub's and MkDocs' heading anchors: lower case, punctuation dropped, spaces to hyphens.
    private fun slug(heading: String): String =
        heading.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9 -]"), "").trim().replace(' ', '-')
}
