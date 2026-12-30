// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XrUiBuilderTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "conformance/ui").isDirectory }

    private fun fixture(name: String) = XrUiDoc.parse(File(root, "conformance/ui/$name.json").readBytes()).orThrow()

    /** The builder writes the same description as the JSON of the first pump view. */
    @Test fun buildsThePumpOverview() {
        val built = XrUi.doc(
            id = "pump-alarm.overview",
            anchors = listOf(XrUi.anchor("a1", entity = "pump-b", highlight = XrUiHighlight.OUTLINE, offscreen = XrUiOffscreen.ARROW)),
            root = XrUi.card(
                XrUi.row(
                    XrUi.status(XrUiLevel.ALARM, "Pump B temperature high: {data:pump-b.temp} °C"),
                    XrUi.button("Details", action = "view.details"),
                    XrUi.button("Fill in record", action = "view.record"),
                ),
                slot = XrUiSlot.BELOW, anchor = "a1",
            ),
        )
        val parsed = fixture("pump-overview")
        assertEquals(parsed, built)
        assertEquals(parsed.toJson(), built.toJson())
    }

    /** The same for the earlier, taller overview, which has a kit node with a fallback and a hint. */
    @Test fun buildsTheTallPumpOverview() {
        val built = XrUi.doc(
            id = "pump-alarm.overview",
            kits = listOf(XrUi.kit("industrial", 1, 0)),
            anchors = listOf(XrUi.anchor("a1", entity = "pump-b", highlight = XrUiHighlight.OUTLINE, offscreen = XrUiOffscreen.ARROW)),
            root = XrUi.card(
                XrUi.status(XrUiLevel.ALARM, "Pump B temperature high"),
                XrUi.value("Outlet temperature", data = "pump-b.temp", unit = "°C"),
                XrUi.kitNode(
                    "industrial.trend",
                    mapOf("bind" to "data:pump-b.temp.series", "window" to "PT30M"),
                    fallback = XrUi.text("Rising for the last 30 minutes", XrUiTextRole.CAPTION),
                ),
                XrUi.row(
                    XrUi.button("Sensor location", action = "view.sensor"),
                    XrUi.button("Fill in record", action = "view.record"),
                ),
                XrUi.hint("Say \"Sensor location\""),
                slot = XrUiSlot.BELOW, anchor = "a1",
            ),
        )
        val parsed = fixture("pump-overview-tall")
        assertEquals(parsed, built)
        assertEquals(parsed.toJson(), built.toJson())
        assertEquals(parsed.hashCode(), built.hashCode())
    }

    @Test fun buildsEveryCoreNode() {
        val d = XrUi.doc(
            id = "all",
            voice = listOf(XrUi.voice("Silence", "alarm.ack")),
            root = XrUi.column(
                XrUi.card(
                    XrUi.text("Title", XrUiTextRole.TITLE),
                    XrUi.row(XrUi.icon("warning", label = "Warning"), XrUi.status(XrUiLevel.WARNING, "Filter at {data:filter}")),
                    XrUi.column(XrUi.value("Flow", data = "flow", unit = "m³/h")),
                    XrUi.divider(),
                    XrUi.toggle("Lights", action = "lights.set", data = "lights.on"),
                    XrUi.list(XrUi.text("Step"), XrUi.button("Open", action = "step.open")),
                    XrUi.button("Acknowledge", action = "alarm.ack", confirm = XrUiConfirm.CONFIRM, icon = "check"),
                    XrUi.hint("Say \"Acknowledge\""),
                    slot = XrUiSlot.DOCK,
                ),
            ),
        )
        assertEquals(listOf("alarm.ack", "lights.set", "step.open"), d.actionIds().sorted())
        assertEquals(listOf("filter", "flow", "lights.on"), d.dataIds())
        assertEquals(d, XrUiDoc.parse(d.toJson()).orThrow())
    }

    @Test fun refusesWhatTheParserRefuses() {
        val e = runCatching { XrUi.doc("x", XrUi.card(XrUi.card(XrUi.text("x".repeat(201))))) }.exceptionOrNull() as XrUiException
        assertEquals(listOf("limit.text root.children[0].children[0].text", "node.placement root.children[0].type"), e.issues.map { "${it.code} ${it.path}" })
        val anchor = runCatching { XrUi.doc("x", XrUi.card(XrUi.divider(), slot = XrUiSlot.BESIDE_ANCHOR, anchor = "missing")) }.exceptionOrNull()
        assertTrue((anchor as XrUiException).issues.any { it.code == "ref.anchor" })
        assertTrue(runCatching { XrUi.kitNode("demo.x", mapOf("type" to "y"), null) }.isFailure)
    }

    @Test fun kitPropertyNumbersRoundTripWithoutADecimalPoint() {
        val d = XrUi.doc(
            "k", XrUi.card(XrUi.kitNode("demo.n", mapOf("max" to 120, "step" to 0.5, "list" to listOf(1, 2L)), XrUi.divider())),
            kits = listOf(XrUi.kit("demo", 1, 0)),
        )
        assertTrue(d.toJson(), d.toJson().contains("\"list\":[1,2],\"max\":120,\"step\":0.5"))
    }

    @Test fun equalityFollowsTheCanonicalForm() {
        val a = XrUiDoc.parse("""{"schema":"datamesh-xr-ui/1.0","id":"t","root":{"children":[{"text":"x","role":"body","type":"text"}],"type":"card"}}""").orThrow()
        val b = XrUi.doc("t", XrUi.card(XrUi.text("x")))
        assertEquals(a, b)
        assertNotEquals(a, XrUi.doc("t", XrUi.card(XrUi.text("y"))))
        assertEquals(XrUiVersion(1, 0), XrUiVersion(1, 0))
        assertEquals("1.0", XrUiVersion(1, 0).toString())
        assertEquals("demo/1.2", XrUi.kit("demo", 1, 2).toString())
    }
}
