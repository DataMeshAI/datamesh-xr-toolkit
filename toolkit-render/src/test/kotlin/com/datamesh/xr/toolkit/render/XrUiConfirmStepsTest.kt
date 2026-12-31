// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.spec.XrUi
import com.datamesh.xr.toolkit.spec.XrUiButton
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiNode
import com.datamesh.xr.toolkit.voice.SpeechAlternative
import com.datamesh.xr.toolkit.voice.SpeechEngine
import com.datamesh.xr.toolkit.voice.SpeechError
import com.datamesh.xr.toolkit.voice.SpeechResult
import com.datamesh.xr.toolkit.voice.SpeechState
import com.datamesh.xr.toolkit.voice.VoiceCommands
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Two-step confirmation by voice and by TalkBack's actions, on the host (plain JVM, a virtual clock). Every case that
 * is not the button's phrase followed by the confirm word on its own, in time, in the same view, runs nothing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class XrUiConfirmStepsTest {
    private val calls = mutableListOf<XrActionCall>()
    private val voiceWords = XrUiVoiceConfirm(listOf("Confirm"), prompt = { "Say \"Confirm\" to $it" })
    private val talkBackWords = XrUiAccessibilityConfirm(arm = { "$it, needs confirmation" }, confirm = { "Confirm $it" },
        cancel = "Cancel", prompt = { "Choose Confirm $it to finish" })

    private fun TestScope.host(voice: Boolean = true, talkBack: Boolean = true, actions: XrActionRegistry = Pump.actions(calls)) =
        XrUiHost(actions, Pump.data(), this, worker = StandardTestDispatcher(testScheduler)).also { h ->
            h.clockMs = { testScheduler.currentTime }
            if (voice) h.voiceConfirm = voiceWords
            if (talkBack) h.accessibilityConfirm = talkBackWords
        }

    /** What `voice.run(commands = { host.voiceCommands }, onUnmatched = { host.onUnmatchedSpeech(it.text) })` does. */
    private fun XrUiHost.say(voice: VoiceCommands, text: String) {
        val r = SpeechResult(listOf(SpeechAlternative(text, 1f)), isFinal = true)
        if (voice.handle(r, voiceCommands) == null) onUnmatchedSpeech(r.text)
    }

    private val voice = VoiceCommands(SilentEngine)

    @Test fun withoutTheWordsNothingChanges() = runTest {
        val host = host(voice = false, talkBack = false)
        host.submit(Pump.json("pump-record")).join()
        assertEquals(listOf("Add note", "Back"), host.voiceCommands.map { it.label })
        assertFalse(host.arm(button(host, "Submit"), XrConfirmInput.VOICE))
        assertFalse(host.arm(button(host, "Submit"), XrConfirmInput.ACCESSIBILITY))
        host.say(voice, "submit")
        host.say(voice, "confirm")
        assertTrue(calls.isEmpty())
    }

    @Test fun thePhraseThenTheConfirmWordRunsIt() = runTest {
        val host = host()
        host.submit(Pump.json("pump-record")).join()
        assertEquals("the focus list never gets it", listOf("Add note", "Back"), host.commands.map { it.label })
        assertEquals(listOf("Submit", "Add note", "Back"), host.voiceCommands.map { it.label })
        host.say(voice, "submit")
        assertTrue("the phrase alone only arms", calls.isEmpty())
        assertEquals("Submit record", host.awaitingConfirmation)
        assertEquals("Say \"Confirm\" to Submit record", host.pending?.prompt)
        advanceTimeBy(4_000)
        host.say(voice, "Confirm.")
        val call = calls.single()
        assertEquals("record.submit", call.actionId)
        assertEquals(XrUiConfirm.HOLD, call.confirmedBy)
        assertEquals(XrConfirmInput.VOICE, call.confirmedWith)
        assertNull(host.awaitingConfirmation)
        host.say(voice, "confirm")
        assertEquals("once per arming", 1, calls.size)
    }

    @Test fun theConfirmWordAloneDoesNothing() = runTest {
        val host = host()
        host.submit(Pump.json("pump-record")).join()
        host.say(voice, "confirm")
        assertTrue(calls.isEmpty())
        assertNull(host.awaitingConfirmation)
    }

    @Test fun theTimeoutDisarms() = runTest {
        val host = host()
        host.submit(Pump.json("pump-record")).join()
        host.say(voice, "submit")
        advanceTimeBy(5_001)
        assertNull("the prompt goes", host.awaitingConfirmation)
        host.say(voice, "confirm")
        assertTrue(calls.isEmpty())
    }

    @Test fun aLateConfirmationIsRefusedEvenBeforeTheTimerRuns() = runTest {
        val host = host()
        var now = 0L
        host.clockMs = { now }
        host.submit(Pump.json("pump-record")).join()
        host.say(voice, "submit")
        now = 5_000
        assertEquals("the timer has not run yet", "Submit record", host.awaitingConfirmation)
        host.say(voice, "confirm")
        assertTrue(calls.isEmpty())
        assertNull(host.awaitingConfirmation)
    }

    @Test fun aDifferentPhraseDisarms() = runTest {
        for (other in listOf("hello", "do not confirm", "confirm it", "confirmed", "no")) {
            val host = host()
            host.submit(Pump.json("pump-record")).join()
            host.say(voice, "submit")
            host.say(voice, other)
            assertNull(other, host.awaitingConfirmation)
            host.say(voice, "confirm")
            assertTrue(other, calls.isEmpty())
        }
    }

    @Test fun thePhraseAndTheWordInOneUtteranceOnlyArm() = runTest {
        val host = host()
        host.submit(Pump.json("pump-record")).join()
        host.say(voice, "submit confirm")
        assertTrue(calls.isEmpty())
        assertEquals("Submit record", host.awaitingConfirmation)
    }

    @Test fun anotherCommandDisarms() = runTest {
        val host = host()
        host.submit(Pump.json("pump-record")).join()
        host.say(voice, "submit")
        host.say(voice, "back")
        assertEquals(listOf("view.overview"), calls.map { it.actionId })
        host.say(voice, "confirm")
        assertEquals(listOf("view.overview"), calls.map { it.actionId })
    }

    @Test fun aButtonLabelledWithTheConfirmWordRunsItselfAndDisarms() = runTest {
        val host = host()
        host.submit(XrUi.doc("v", XrUi.card(XrUi.button("Submit", action = "record.submit"), XrUi.button("Confirm", action = "view.sensor")))).join()
        host.say(voice, "submit")
        host.say(voice, "confirm")
        assertEquals(listOf("view.sensor"), calls.map { it.actionId })
        assertNull(host.awaitingConfirmation)
    }

    @Test fun aNewViewDisarmsAndOldCommandsCannotArm() = runTest {
        val host = host()
        host.submit(Pump.json("pump-record")).join()
        val stale = host.voiceCommands
        host.say(voice, "submit")
        host.submit(Pump.json("pump-record")).join()
        assertNull("a new view disarms", host.awaitingConfirmation)
        host.say(voice, "confirm")
        voice.handle(SpeechResult(listOf(SpeechAlternative("submit")), isFinal = true), stale)
        assertNull("a command of the old view cannot arm the new one", host.awaitingConfirmation)
        host.onUnmatchedSpeech("confirm")
        host.clear()
        assertTrue(calls.isEmpty())
    }

    @Test fun armingAnotherButtonReplacesTheFirst() = runTest {
        val actions = Pump.actions(calls).register(XrAction("alarm.ack", XrUiConfirm.CONFIRM) { calls += it })
        val host = host(actions = actions)
        host.submit(XrUi.doc("v", XrUi.card(XrUi.button("Submit", action = "record.submit"), XrUi.button("Acknowledge", action = "alarm.ack")))).join()
        host.say(voice, "submit")
        host.say(voice, "acknowledge")
        assertEquals("the prompt names the armed button", "Say \"Confirm\" to Acknowledge", host.pending?.prompt)
        host.say(voice, "confirm")
        assertEquals(listOf("alarm.ack"), calls.map { it.actionId })
    }

    @Test fun aVoicePhraseOfTheActionArmsItsButton() = runTest {
        val host = host()
        host.submit(XrUi.doc("v", XrUi.card(XrUi.button("Submit", action = "record.submit")), voice = listOf(XrUi.voice("Send it", "record.submit")))).join()
        host.say(voice, "send it")
        assertTrue(calls.isEmpty())
        assertEquals("Submit record", host.awaitingConfirmation)
        host.say(voice, "confirm")
        assertEquals(listOf("record.submit"), calls.map { it.actionId })
    }

    @Test fun theVoiceLayerRunsIt() = runTest {
        val engine = EmittingEngine()
        val host = host()
        host.submit(Pump.json("pump-record")).join()
        val listening = launch { VoiceCommands(engine).run(commands = { host.voiceCommands }, onUnmatched = { host.onUnmatchedSpeech(it.text) }) }
        runCurrent()
        engine.say("submit")
        runCurrent()
        assertTrue(calls.isEmpty())
        engine.say("confirm")
        runCurrent()
        assertEquals(listOf(XrConfirmInput.VOICE), calls.map { it.confirmedWith })
        listening.cancel()
    }

    @Test fun talkBackArmsThenConfirms() = runTest {
        val host = host()
        host.submit(Pump.json("pump-record")).join()
        val submit = button(host, "Submit")
        assertTrue(host.arm(submit, XrConfirmInput.ACCESSIBILITY))
        assertTrue(calls.isEmpty())
        assertEquals("Choose Confirm Submit record to finish", host.pending?.prompt)
        val token = host.pending!!.token
        assertFalse("voice cannot finish what TalkBack armed", host.onUnmatchedSpeech("confirm"))
        assertFalse("nor a stale action", host.confirmPending(XrConfirmInput.ACCESSIBILITY, token - 1))
        assertTrue(host.confirmPending(XrConfirmInput.ACCESSIBILITY, token))
        assertEquals(listOf(XrConfirmInput.ACCESSIBILITY), calls.map { it.confirmedWith })
        assertFalse("once per arming", host.confirmPending(XrConfirmInput.ACCESSIBILITY, token))
    }

    @Test fun talkBackTimesOutAndCancels() = runTest {
        val host = host()
        host.submit(Pump.json("pump-record")).join()
        val submit = button(host, "Submit")
        host.arm(submit, XrConfirmInput.ACCESSIBILITY)
        var token = host.pending!!.token
        advanceTimeBy(10_001)
        assertNull(host.awaitingConfirmation)
        assertFalse(host.confirmPending(XrConfirmInput.ACCESSIBILITY, token))
        host.arm(submit, XrConfirmInput.ACCESSIBILITY)
        token = host.pending!!.token
        host.cancelConfirmation()
        assertFalse(host.confirmPending(XrConfirmInput.ACCESSIBILITY, token))
        host.arm(submit, XrConfirmInput.ACCESSIBILITY)
        token = host.pending!!.token
        host.tap(button(host, "Back"))
        assertFalse("another control disarms", host.confirmPending(XrConfirmInput.ACCESSIBILITY, token))
        assertEquals(listOf("view.overview"), calls.map { it.actionId })
    }

    @Test fun onlyButtonsThatNeedAConfirmationArm() = runTest {
        val host = host()
        host.submit(Pump.json("pump-record")).join()
        assertFalse(host.arm(button(host, "Back"), XrConfirmInput.ACCESSIBILITY))
        assertFalse(host.arm(button(host, "Submit"), XrConfirmInput.KEY_HOLD))
        val unregistered = XrUi.button("Launch", action = "not.registered")
        assertFalse(host.arm(unregistered, XrConfirmInput.VOICE))
    }

    /**
     * A prompt-injected model labels the held submit "View". Every confirmation prompt names what the app registered,
     * "Submit record", never the model's label, so the wearer confirms knowing what runs.
     */
    @Test fun aMislabelledHeldButtonIsConfirmedByItsRegisteredName() = runTest {
        val host = host()
        host.submit(XrUi.doc("v", XrUi.card(XrUi.button("View", action = "record.submit")))).join()
        val view = button(host, "View")
        assertEquals("Submit record", host.nameOf(view))
        // Voice: the label still arms it (it is the phrase), and the prompt names the registered action.
        host.say(voice, "view")
        assertEquals("Submit record", host.awaitingConfirmation)
        assertEquals("Say \"Confirm\" to Submit record", host.pending?.prompt)
        assertFalse("View" in host.pending!!.prompt)
        host.cancelConfirmation()
        // TalkBack: the prompt as well.
        assertTrue(host.arm(view, XrConfirmInput.ACCESSIBILITY))
        assertEquals("Choose Confirm Submit record to finish", host.pending?.prompt)
        assertEquals("Submit record", host.awaitingConfirmation)
        assertTrue(host.confirmPending(XrConfirmInput.ACCESSIBILITY, host.pending!!.token))
        assertEquals(listOf("record.submit"), calls.map { it.actionId })
    }

    /** Without a registered name (a rule profile that lets it through), the prompts fall back to the label. */
    @Test fun withoutANameThePromptsUseTheLabel() = runTest {
        val actions = XrActionRegistry().register(XrAction("record.submit", XrUiConfirm.HOLD) { calls += it })
        val host = host(actions = actions)
        host.submit(XrUi.doc("v", XrUi.card(XrUi.button("Send", action = "record.submit")))).join()
        assertNull(host.nameOf(button(host, "Send")))
        host.say(voice, "send")
        assertEquals("Send", host.awaitingConfirmation)
        assertEquals("Say \"Confirm\" to Send", host.pending?.prompt)
    }

    /**
     * `confirmedBy` is the strength of the confirmation; `confirmedWith` says how the wearer gave it, on every path: a
     * pointer hold, a key hold, TalkBack and voice. A tap has none.
     */
    @Test fun everyPathReportsHowItWasConfirmed() = runTest {
        val host = host()
        host.submit(Pump.json("pump-record")).join()
        host.held(button(host, "Submit"), XrConfirmInput.POINTER_HOLD)
        host.held(button(host, "Submit"), XrConfirmInput.KEY_HOLD)
        host.arm(button(host, "Submit"), XrConfirmInput.ACCESSIBILITY)
        host.confirmPending(XrConfirmInput.ACCESSIBILITY, host.pending!!.token)
        host.say(voice, "submit")
        host.say(voice, "confirm")
        host.tap(button(host, "Back"))
        assertEquals(listOf(XrConfirmInput.POINTER_HOLD, XrConfirmInput.KEY_HOLD, XrConfirmInput.ACCESSIBILITY, XrConfirmInput.VOICE, null),
            calls.map { it.confirmedWith })
        assertEquals(listOf(XrUiConfirm.HOLD, XrUiConfirm.HOLD, XrUiConfirm.HOLD, XrUiConfirm.HOLD, XrUiConfirm.NONE),
            calls.map { it.confirmedBy })
    }

    private fun button(host: XrUiHost, label: String): XrUiButton {
        val out = ArrayList<XrUiButton>()
        fun visit(n: XrUiNode) {
            if (n is XrUiButton) out += n
            if (n is com.datamesh.xr.toolkit.spec.XrUiKitNode) n.fallback?.let(::visit) else n.children.forEach(::visit)
        }
        host.current!!.cards.forEach { c -> c.children.forEach(::visit) }
        return out.first { it.label == label }
    }

    private object SilentEngine : SpeechEngine {
        override val state = MutableStateFlow(SpeechState.IDLE)
        override val error: SpeechError? = null
        override val results = MutableSharedFlow<SpeechResult>()
        override fun start() {}
        override fun stop() {}
        override fun close() {}
    }

    private class EmittingEngine : SpeechEngine {
        override val state = MutableStateFlow(SpeechState.LISTENING)
        override val error: SpeechError? = null
        override val results = MutableSharedFlow<SpeechResult>(extraBufferCapacity = 8)
        fun say(text: String) { results.tryEmit(SpeechResult(listOf(SpeechAlternative(text)), isFinal = true)) }
        override fun start() {}
        override fun stop() {}
        override fun close() {}
    }
}
