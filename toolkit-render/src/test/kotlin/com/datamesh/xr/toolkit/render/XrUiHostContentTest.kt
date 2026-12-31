// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.spec.XrUi
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiLevel
import com.datamesh.xr.toolkit.spec.XrUiSlot
import com.datamesh.xr.toolkit.spec.XrUiTextRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the renderer draws and what its controls do, in Compose (Robolectric). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class XrUiHostContentTest {
    @get:Rule val rule = createComposeRule()
    private val calls = mutableListOf<XrActionCall>()

    private fun show(doc: XrUiDoc, data: XrUiData = Pump.data(), actions: XrActionRegistry = Pump.actions(calls), slot: XrUiSlot? = null): XrUiHost {
        lateinit var host: XrUiHost
        rule.setContent {
            host = rememberTestHost(actions, data)
            if (slot == null) XrUiHostContent(host, Modifier.width(420.dp)) else XrUiHostContent(host, slot, Modifier.width(420.dp))
        }
        rule.runOnIdle { host.submit(doc) }
        rule.waitUntil(5_000) { host.doc != null }
        rule.waitForIdle()
        return host
    }

    private fun show(json: String) = show(XrUiDoc.parse(json).orThrow())

    @Test fun drawsTheOverview() {
        show(Pump.json("pump-overview"))
        rule.onNodeWithText("Pump B temperature high", substring = true).assertExists()
        rule.onNodeWithText("86.4", substring = true).assertExists()
        rule.onNodeWithText("Details").assertIsEnabled()
        rule.onNodeWithText("Fill in record").assertIsEnabled()
    }

    @Test fun drawsTheDetailsWithTheTrendsFallback() {
        show(Pump.json("pump-details"))
        rule.onNodeWithText("Outlet temperature", substring = true).assertExists()
        rule.onNodeWithText("Rising for 30 min").assertExists()
        rule.onNodeWithText("Sensor location").assertIsEnabled()
        rule.onNodeWithText("Back").assertIsEnabled()
    }

    @Test fun missingDataIsADashUntilItArrives() {
        val data = MutableXrUiData()
        show(XrUi.doc("v", XrUi.card(XrUi.value("Outlet temperature", "pump-b.temp", unit = "°C"), XrUi.text("At {data:pump-b.temp} now"))), data)
        rule.onNodeWithText("At — now").assertExists()
        rule.onNodeWithText("°C", substring = true).assertDoesNotExist()
        rule.runOnIdle { data.set("pump-b.temp", "71.0", XrUiLevel.WARNING) }
        rule.onNodeWithText("At 71.0 now").assertExists()
        rule.onNodeWithText("71.0", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("°C", useUnmergedTree = true).assertExists()
    }

    @Test fun textIsPlain() {
        val raw = "**Bold** <b>tag</b> [link](https://example.com) # not a heading"
        show(XrUi.doc("v", XrUi.card(XrUi.text(raw))))
        rule.onNodeWithText(raw).assertExists()
    }

    @Test fun aTitleIsAHeading() {
        show(XrUi.doc("v", XrUi.card(XrUi.text("Temperature sensor", XrUiTextRole.TITLE))))
        rule.onNodeWithText("Temperature sensor").assert(isHeading())
    }

    @Test fun anUnregisteredActionIsDisabled() {
        show(XrUi.doc("v", XrUi.card(XrUi.button("Launch", action = "not.registered"), XrUi.button("Back", action = "view.overview"))))
        rule.onNodeWithText("Launch").assertIsNotEnabled().performClick()
        rule.onNodeWithText("Back").assertIsEnabled().performClick()
        rule.runOnIdle { assertEquals(listOf("view.overview"), calls.map { it.actionId }) }
    }

    @Test fun submitNeedsAHold() {
        show(Pump.json("pump-record"))
        rule.onNodeWithText("Submit").performClick()
        rule.runOnIdle { assertTrue("a click never submits", calls.isEmpty()) }
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Submit").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(300)
        rule.runOnIdle { assertTrue("released too early", calls.isEmpty()) }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Submit").performTouchInput { up() }
        rule.mainClock.advanceTimeBy(100)
        rule.mainClock.autoAdvance = true
        rule.runOnIdle {
            assertEquals(listOf("record.submit"), calls.map { it.actionId })
            assertEquals(XrUiConfirm.HOLD, calls.single().confirmedBy)
        }
    }

    @Test fun aShortPressDoesNotSubmit() {
        show(Pump.json("pump-record"))
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Submit").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(200)
        rule.onNodeWithText("Submit").performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1_000)
        rule.mainClock.autoAdvance = true
        rule.runOnIdle { assertTrue(calls.isEmpty()) }
    }

    @Test fun draggingOffCancelsTheHold() {
        show(Pump.json("pump-record"))
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Submit").performTouchInput { down(center); moveBy(Offset(0f, height.toFloat())) }
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Submit").performTouchInput { moveTo(center) }
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Submit").performTouchInput { up() }
        rule.mainClock.advanceTimeBy(100)
        rule.mainClock.autoAdvance = true
        rule.runOnIdle { assertTrue("moved off: cancelled until lifted", calls.isEmpty()) }
    }

    @Test fun scrollingAListDoesNotSubmit() {
        show(XrUi.doc("v", XrUi.card(XrUi.list(XrUi.button("Submit", action = "record.submit"), XrUi.text("Note")))))
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Submit").performTouchInput { down(center); moveBy(Offset(0f, -40f)) }
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Submit").performTouchInput { up() }
        rule.mainClock.advanceTimeBy(100)
        rule.mainClock.autoAdvance = true
        rule.runOnIdle { assertTrue(calls.isEmpty()) }
    }

    @Test fun aToggleFlipsAndRunsItsAction() {
        val actions = XrActionRegistry().register(XrAction("lights.set", XrUiConfirm.NONE) { calls += it })
        show(XrUi.doc("v", XrUi.card(XrUi.toggle("Lights", action = "lights.set"))), actions = actions)
        rule.onNodeWithText("Lights").assertIsOff().performClick()
        rule.onNodeWithText("Lights").assertIsOn()
        rule.runOnIdle { assertEquals(listOf(true), calls.map { it.on }) }
    }

    @Test fun oneSlotAtATime() {
        show(Pump.json("gauge-beside"), slot = XrUiSlot.BESIDE_ANCHOR)
        rule.onNodeWithText("Line pressure", substring = true).assertExists()
        rule.onNode(hasText("Round 3", substring = true)).assertDoesNotExist()
    }

    private fun show(json: String, slot: XrUiSlot) = show(XrUiDoc.parse(json).orThrow(), slot = slot)
}
