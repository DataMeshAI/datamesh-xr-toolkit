// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUi
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiIssue
import com.datamesh.xr.toolkit.spec.XrUiSeverity
import com.datamesh.xr.toolkit.spec.XrUiSlot
import com.datamesh.xr.toolkit.voice.CommandMatcher
import com.datamesh.xr.toolkit.voice.SpeechAlternative
import com.datamesh.xr.toolkit.voice.SpeechResult
import com.datamesh.xr.toolkit.voice.VoiceCommands
import com.datamesh.xr.toolkit.voice.SpeechEngine
import com.datamesh.xr.toolkit.voice.SpeechError
import com.datamesh.xr.toolkit.voice.SpeechState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class XrUiHostTest {
    private val calls = mutableListOf<XrActionCall>()
    private val rejected = mutableListOf<XrUiRejection>()

    private fun TestScope.host(check: XrUiCheck? = null, actions: XrActionRegistry = Pump.actions(calls)) =
        XrUiHost(actions, Pump.data(), this, check = check, onRejected = { rejected += it }, worker = StandardTestDispatcher(testScheduler))

    @Test fun showsAViewThatPasses() = runTest {
        val host = host()
        assertNull(host.doc)
        host.submit(Pump.json("pump-overview")).join()
        assertEquals("pump-alarm.overview", host.doc?.id)
        assertEquals(setOf(XrUiSlot.BELOW), host.slots)
        assertTrue(rejected.isEmpty())
    }

    @Test fun aRefusedDescriptionKeepsTheCurrentView() = runTest {
        val host = host()
        host.submit(Pump.json("pump-overview")).join()
        host.submit("""{"schema": "datamesh-xr-ui/1.0", "id": "broken", "root": {"type": "card", "children": []}}""").join()
        assertEquals("pump-alarm.overview", host.doc?.id)
        val r = rejected.single()
        assertNull("not parsed", r.viewId)
        assertEquals(listOf("value.empty"), r.errors.map { it.code })
        host.submit("not json").join()
        assertEquals("pump-alarm.overview", host.doc?.id)
        assertNull(rejected.last().viewId)
        assertEquals("json.syntax", rejected.last().errors.first().code)
    }

    @Test fun aKitNodeWithoutFallbackRefusesTheWholeView() = runTest {
        val host = host()
        host.submit(Pump.json("pump-record")).join()
        val json = Pump.json("pump-details").replace(
            """,
           "fallback": {"type": "text", "role": "caption", "text": "Rising for 30 min"}""", "")
        assertTrue("the fixture changed", "fallback" !in json)
        host.submit(json).join()
        assertEquals("nothing of it is shown", "pump-alarm.record", host.doc?.id)
        val issue = rejected.single().errors.single()
        assertEquals("render.unsupported", issue.code)
        assertEquals("root.children[0].children[0].children[1].type", issue.path)
    }

    @Test fun aRootColumnsFallbackIsACardInTheDefaultSlot() = runTest {
        val host = host()
        host.submit(Pump.json("pump-sensor")).join()
        val cards = host.current!!.cards
        assertEquals(listOf(XrUiSlot.BELOW, XrUiSlot.BELOW), cards.map { it.slot })
        assertEquals("status", cards[0].children.single().type)
        assertEquals("a2", cards[1].anchorId)
        assertEquals(setOf(XrUiSlot.BELOW), host.slots)
    }

    @Test fun theDefaultSlotIsTheHosts() = runTest {
        val host = XrUiHost(Pump.actions(), Pump.data(), this, defaultSlot = XrUiSlot.WORLD, worker = StandardTestDispatcher(testScheduler))
        host.submit(XrUi.doc("v", XrUi.card(XrUi.text("Hello")))).join()
        assertEquals(setOf(XrUiSlot.WORLD), host.slots)
    }

    @Test fun limitsSetTheDefaultSlotAndTheLeastConfirmation() = runTest {
        val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, null).orThrow()
        val actions = Pump.actions(calls).register(XrAction("alarm.ack", XrUiConfirm.CONFIRM) { calls += it })
        var seen: LayoutLimits? = null
        val host = XrUiHost(actions, Pump.data(), this, limits = limits, check = { _, h -> seen = h.limits; emptyList() },
            worker = StandardTestDispatcher(testScheduler))
        assertEquals(limits.defaultSlot, host.defaultSlot)
        host.submit(XrUi.doc("v", XrUi.card(XrUi.button("Acknowledge", action = "alarm.ack"), XrUi.button("Back", action = "view.overview")))).join()
        assertEquals(limits, seen)
        val (ack, back) = buttons(host)
        assertEquals("raised to the profile's least confirmation", XrUiConfirm.HOLD, host.confirmationOf(ack))
        assertEquals(XrUiConfirm.NONE, host.confirmationOf(back))
        val plain = XrUiHost(actions, Pump.data(), this, worker = StandardTestDispatcher(testScheduler))
        plain.submit(host.doc!!).join()
        assertEquals(XrUiConfirm.CONFIRM, plain.confirmationOf(buttons(plain).first()))
    }

    @Test fun theCheckCanRefuse() = runTest {
        val seen = mutableListOf<String>()
        val host = host(check = { doc, h ->
            seen += doc.id
            assertTrue(doc.actionIds().all { it in h.actions })
            if (doc.id == "pump-alarm.record") listOf(XrUiIssue(XrUiSeverity.ERROR, "V-TEST-001", "root", "refused", 0, 0))
            else listOf(XrUiIssue(XrUiSeverity.WARNING, "V-TEST-002", "root", "noted", 0, 0))
        })
        host.submit(Pump.json("pump-overview")).join()
        assertEquals("a warning does not refuse", "pump-alarm.overview", host.doc?.id)
        host.submit(Pump.json("pump-record")).join()
        assertEquals("pump-alarm.overview", host.doc?.id)
        assertEquals(listOf("V-TEST-001"), rejected.single().errors.map { it.code })
        assertEquals(listOf("pump-alarm.overview", "pump-alarm.record"), seen)
    }

    @Test fun aCheckThatThrowsRefuses() = runTest {
        val host = host(check = { _, _ -> error("broken check") })
        host.submit(Pump.json("pump-overview")).join()
        assertNull(host.doc)
        assertEquals("render.check", rejected.single().errors.single().code)
    }

    @Test fun theLastSubmittedWins() = runTest {
        val host = host()
        host.submit(Pump.json("pump-overview"))
        host.submit(Pump.json("pump-sensor"))
        advanceUntilIdle()
        assertEquals("pump-alarm.sensor", host.doc?.id)
        host.clear()
        assertNull(host.doc)
        assertTrue(host.slots.isEmpty())
    }

    @Test fun tapRunsOnlyActionsWithoutAConfirmation() = runTest {
        val host = host()
        host.submit(Pump.json("pump-record")).join()
        val (submit, _, back) = buttons(host)
        assertEquals(XrUiConfirm.HOLD, host.confirmationOf(submit))
        assertFalse("a tap never submits", host.tap(submit))
        assertTrue(host.tap(back))
        assertTrue(host.held(submit))
        assertEquals(listOf("view.overview", "record.submit"), calls.map { it.actionId })
        assertEquals(listOf("pump-alarm.record", "pump-alarm.record"), calls.map { it.viewId })
        assertEquals(XrUiConfirm.HOLD, calls.last().confirmedBy)
    }

    @Test fun aHoldRunsOnlyAButtonOfTheShownView() = runTest {
        val host = host()
        host.submit(Pump.json("pump-record")).join()
        val submit = buttons(host).first()
        host.submit(XrUi.doc("v", XrUi.card(XrUi.button("Back", action = "view.overview")))).join()
        assertFalse("a button of a view no longer shown", host.held(submit))
        val parsed = com.datamesh.xr.toolkit.spec.XrUiDoc.parse(Pump.json("pump-record")).doc!!
        val notShown = generateSequence(listOf<com.datamesh.xr.toolkit.spec.XrUiNode>(parsed.root)) { level -> level.flatMap { it.children }.ifEmpty { null } }
            .flatten().filterIsInstance<com.datamesh.xr.toolkit.spec.XrUiButton>().first { it.actionId == "record.submit" }
        assertFalse("a button the app parsed itself", host.held(notShown))
        assertTrue(calls.isEmpty())
    }

    @Test fun aDescriptionCanOnlyStrengthenTheConfirmation() = runTest {
        val host = host()
        host.submit(XrUi.doc("v", XrUi.card(
            XrUi.button("Sensor location", action = "view.sensor", confirm = XrUiConfirm.HOLD),
            XrUi.button("Submit", action = "record.submit", confirm = XrUiConfirm.NONE),
        ))).join()
        val (strengthened, weakened) = buttons(host)
        assertEquals(XrUiConfirm.HOLD, host.confirmationOf(strengthened))
        assertEquals(XrUiConfirm.HOLD, host.confirmationOf(weakened))
        assertFalse(host.tap(strengthened))
        assertFalse(host.tap(weakened))
        assertTrue(calls.isEmpty())
        assertTrue("no command for either", host.voiceCommands.isEmpty())
    }

    @Test fun anUnregisteredActionNeverRuns() = runTest {
        val host = host()
        host.submit(XrUi.doc("v", XrUi.card(XrUi.button("Launch", action = "not.registered"), XrUi.toggle("Lights", action = "lights.set")))).join()
        val button = buttons(host).single()
        assertNull("drawn disabled", host.confirmationOf(button))
        assertFalse(host.tap(button))
        assertFalse(host.held(button))
        assertTrue(host.commands.isEmpty())
        assertTrue(calls.isEmpty())
    }

    @Test fun commandsAndVoicePhrases() = runTest {
        val actions = Pump.actions(calls).register(XrAction("alarm.silence", XrUiConfirm.NONE) { calls += it })
            .register(XrAction("lights.set", XrUiConfirm.NONE) { calls += it })
        val host = host(actions = actions)
        host.submit(XrUi.doc("v", XrUi.card(
            XrUi.button("Sensor location", action = "view.sensor", icon = "location"),
            XrUi.button("Submit", action = "record.submit"),
            XrUi.toggle("Lights", action = "lights.set"),
        ), voice = listOf(XrUi.voice("Silence", "alarm.silence"), XrUi.voice("Light switch", "lights.set"), XrUi.voice("Send it", "record.submit")))).join()
        assertEquals(listOf("Sensor location", "Lights"), host.commands.map { it.label })
        assertEquals(listOf("Sensor location", "Lights", "Silence", "Light switch"), host.voiceCommands.map { it.label })
        assertTrue(host.commands.first().icon != null)

        // The existing voice layer runs them: labels are phrases.
        val voice = VoiceCommands(SilentEngine)
        voice.handle(said("sensor location"), host.voiceCommands)
        voice.handle(said("silence"), host.voiceCommands)
        voice.handle(said("lights"), host.voiceCommands)
        voice.handle(said("light switch"), host.voiceCommands)
        assertTrue("a phrase never submits", voice.handle(said("send it"), host.voiceCommands) == null)
        assertEquals(listOf("view.sensor", "alarm.silence", "lights.set", "lights.set"), calls.map { it.actionId })
        assertEquals(listOf(null, null, true, false), calls.map { it.on })
        assertEquals("Light switch", voice.heard.value)
        assertTrue(CommandMatcher().phrases(host.voiceCommands).contains("silence"))
    }

    @Test fun aBoundToggleReadsItsState() = runTest {
        val data = MutableXrUiData().apply { set("lights", XrUiDatum.of(true)) }
        val host = XrUiHost(XrActionRegistry().register(XrAction("lights.set", XrUiConfirm.NONE) { calls += it }), data, this,
            worker = StandardTestDispatcher(testScheduler))
        host.submit(XrUi.doc("v", XrUi.card(XrUi.toggle("Lights", action = "lights.set", data = "lights")))).join()
        host.commands.single().onClick()
        assertEquals(false, calls.single().on)
    }

    @Test fun aToggleWhoseActionNeedsAConfirmationIsDisabled() = runTest {
        val host = host()
        host.submit(XrUi.doc("v", XrUi.card(XrUi.toggle("Submit mode", action = "record.submit")))).join()
        val toggle = host.current!!.cards.single().children.single() as com.datamesh.xr.toolkit.spec.XrUiToggle
        assertFalse(host.usable(toggle))
        assertFalse(host.setToggle(toggle, true))
        assertTrue(calls.isEmpty())
    }

    private fun buttons(host: XrUiHost): List<com.datamesh.xr.toolkit.spec.XrUiButton> {
        val out = mutableListOf<com.datamesh.xr.toolkit.spec.XrUiButton>()
        fun visit(n: com.datamesh.xr.toolkit.spec.XrUiNode) {
            if (n is com.datamesh.xr.toolkit.spec.XrUiButton) out += n
            n.children.forEach(::visit)
        }
        host.current!!.cards.forEach { c -> c.children.forEach(::visit) }
        return out
    }

    private fun said(text: String) = SpeechResult(listOf(SpeechAlternative(text, 1f)), isFinal = true)

    private object SilentEngine : SpeechEngine {
        override val state = MutableStateFlow(SpeechState.IDLE)
        override val error: SpeechError? = null
        override val results = MutableSharedFlow<SpeechResult>()
        override fun start() {}
        override fun stop() {}
        override fun close() {}
    }
}
