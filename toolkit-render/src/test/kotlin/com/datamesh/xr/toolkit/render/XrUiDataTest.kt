// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.spec.XrUiLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class XrUiDataTest {
    @Test fun setObserveRemove() {
        val data = MutableXrUiData()
        val flow = data.observe("pump-b.temp")
        assertNull(flow.value)
        assertFalse(data.has("pump-b.temp"))
        data.set("pump-b.temp", "86.4", XrUiLevel.ALARM)
        assertTrue(data.has("pump-b.temp"))
        assertEquals(XrUiDatum("86.4", XrUiLevel.ALARM), flow.value)
        assertSame("the same flow for the same ID", flow, data.observe("pump-b.temp"))
        data.set("pump-b.temp", null)
        assertTrue("cleared, still known", data.has("pump-b.temp"))
        data.remove("pump-b.temp")
        assertFalse(data.has("pump-b.temp"))
        assertNull(flow.value)
    }

    @Test fun onOffValues() {
        val d = XrUiDatum.of(true)
        assertEquals(true, d.on)
        assertEquals(XrUiLevel.NORMAL, d.level)
    }

    @Test fun placeholders() {
        val text = "Pump {data:p.id} at {data:p.temp} °C ({data:p.temp})"
        assertEquals(listOf("p.id", "p.temp"), XrUiPlaceholders.ids(text))
        assertEquals("Pump B at — °C (—)", XrUiPlaceholders.fill(text) { if (it == "p.id") "B" else null })
        assertEquals("a value is text, never a template", "Pump \$1 {x} at 1 °C (1)",
            XrUiPlaceholders.fill(text) { if (it == "p.id") "\$1 {x}" else "1" })
        assertEquals(emptyList<String>(), XrUiPlaceholders.ids("no placeholders"))
    }
}
