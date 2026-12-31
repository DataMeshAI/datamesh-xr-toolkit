// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The layout estimate of an installed kit's nodes ([XrUiKitSizes]). */
class XrUiKitSizesTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile && File(it, "conformance").isDirectory }
    private fun doc(name: String) = XrUiDoc.parse(File(root, "conformance/ui/$name.json").readText()).orThrow()
    private val aura = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
    private val actions = mapOf("record.submit" to XrUiConfirm.HOLD, "view.note" to XrUiConfirm.NONE, "view.overview" to XrUiConfirm.NONE,
        "view.record" to XrUiConfirm.NONE, "view.sensor" to XrUiConfirm.NONE, "view.details" to XrUiConfirm.NONE)
    private val names = mapOf("record.submit" to "Submit record")
    private val small = XrUiKitSizes { n, _ -> if (n.type == "industrial.numberConfirm") XrUiSizeDp(300.0, 64.0) else null }

    private fun validator(sizes: XrUiKitSizes?, kits: List<String> = listOf("industrial/1.0")) =
        XrUiValidator(aura, actions, names, { true }, audit = true, kits = kits, kitSizes = sizes)

    @Test fun aKitNodeIsItsKitsSizeOrTheNominalOne() {
        val node = (doc("pump-record").root as XrUiCard).children[0]
        assertEquals(XrUiSizeDp(320.0, 160.0), XrUiLayout.sizeDp(node, 1.0, setOf("industrial")))
        assertEquals(XrUiSizeDp(300.0, 64.0), XrUiLayout.sizeDp(node, 1.0, setOf("industrial"), small))
        // Not installed: the fallback's size, whatever the kit says.
        assertEquals(XrUiLayout.sizeDp(node.fallback!!, 1.0), XrUiLayout.sizeDp(node, 1.0, emptySet(), small))
    }

    @Test fun theValidatorUsesTheKitsSizes() {
        // The nominal 160 dp is too tall for the Aura's band; the kit's own 64 dp fits.
        assertFalse(validator(null).validate(doc("pump-record")).ok)
        assertTrue(validator(small).validate(doc("pump-record")).ok)
    }

    @Test fun theSizesAreAnInputOfTheHashButNotWithoutThem() {
        val d = doc("pump-record")
        assertEquals(XrUiValidator(aura, actions, names, { true }, true, listOf("industrial/1.0")).validate(d).hash, validator(null).validate(d).hash)
        assertNotEquals(validator(null).validate(d).hash, validator(small).validate(d).hash)
        // Without the kit installed the sizes are not used at all.
        assertEquals(validator(null, emptyList()).validate(d).hash, validator(small, emptyList()).validate(d).hash)
    }
}
