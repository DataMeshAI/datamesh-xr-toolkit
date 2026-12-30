// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.industrial

import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrNodeCatalog
import com.datamesh.xr.toolkit.spec.XrToolAction
import com.datamesh.xr.toolkit.spec.XrToolSchema
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiKitNode
import com.datamesh.xr.toolkit.spec.XrUiNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The kit's entry in the agent tools' node catalog ([IndustrialToolKit]). */
class IndustrialToolKitTest {
    private val kit = IndustrialKit()

    @Test fun itDescribesEveryNodeOfTheKitAtItsVersion() {
        assertEquals("${kit.name}/${kit.version}", IndustrialToolKit.kit.kit)
        assertEquals(IndustrialKit.TYPES, IndustrialToolKit.kit.nodes.map { it.type }.toSet())
    }

    @Test fun theExportListsTheKitsNodes() {
        val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
        val actions = listOf(XrToolAction("record.submit", XrUiConfirm.HOLD, "Submits the record"))
        val export = XrToolSchema.export(actions, XrNodeCatalog.core.plus(IndustrialToolKit.kit), limits)
        for (type in IndustrialKit.TYPES) {
            assertTrue(type, "\"kit:$type\"" in export)
        }
        assertTrue("\"industrial/1.0\"" in export)
    }

    @Test fun thePumpViewsHaveEveryPropertyTheSchemasRequire() {
        val required = IndustrialToolKit.kit.nodes.associate { n ->
            n.type to (Regex("\"required\":\\s*\\[([^]]*)]").find(n.schema)?.groupValues?.get(1)
                ?.split(',')?.map { it.trim().trim('"') }?.filter { it.isNotEmpty() } ?: emptyList())
        }
        var seen = 0
        for (name in Pump.views) {
            val doc = XrUiDoc.parse(Pump.json(name)).orThrow()
            for (n in kitNodes(doc.root)) {
                seen++
                for (key in required.getValue(n.type)) assertTrue("$name ${n.type} lacks $key", key in n.properties)
            }
        }
        assertEquals("the four pump views with kit nodes", 4, seen)
        // The schema does not repeat the kit's own check: a node it describes is still checked before it is shown.
        assertTrue(IndustrialToolKit.kit.nodes.none { "additionalProperties" in it.schema })
    }

    private fun kitNodes(n: XrUiNode): List<XrUiKitNode> =
        if (n is XrUiKitNode) listOf(n) else n.children.flatMap(::kitNodes)
}
