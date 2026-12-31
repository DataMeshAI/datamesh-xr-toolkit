// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import android.view.KeyEvent as NativeKeyEvent
import android.view.View
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDoc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A button that needs a confirmation, driven without a pointer (Robolectric): the confirm key held on the focused
 * button, TalkBack's custom actions and the voice prompt. Short presses, other keys, focus moving away, a key that was
 * already down, a double tap and the timeout run nothing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class XrUiConfirmStepsContentTest {
    @get:Rule val rule = createComposeRule()
    private val calls = mutableListOf<XrActionCall>()
    private lateinit var view: View
    private val elsewhere = FocusRequester()
    private var windowFocused by mutableStateOf(true)
    private val window = object : WindowInfo {
        override val isWindowFocused: Boolean get() = windowFocused
    }

    private fun show(talkBack: Boolean = false, voice: Boolean = false, json: String = Pump.json("pump-record")): XrUiHost {
        lateinit var host: XrUiHost
        rule.setContent {
            view = LocalView.current
            host = rememberTestHost(Pump.actions(calls), Pump.data())
            host.clockMs = { rule.mainClock.currentTime }
            val talkBackWords = remember { XrUiAccessibilityConfirm(arm = { "$it, needs confirmation" },
                confirm = { "Confirm $it" }, cancel = "Cancel confirmation", prompt = { "Choose Confirm $it to finish" }) }
            val voiceWords = remember { XrUiVoiceConfirm(listOf("Confirm"), prompt = { "Say \"Confirm\" to $it" }) }
            SideEffect {
                if (talkBack) host.accessibilityConfirm = talkBackWords
                if (voice) host.voiceConfirm = voiceWords
            }
            Column {
                CompositionLocalProvider(LocalWindowInfo provides window) { XrUiHostContent(host, Modifier.width(420.dp)) }
                // Something else to move focus to.
                androidx.compose.foundation.layout.Box(Modifier.size(48.dp).focusRequester(elsewhere).focusable())
            }
        }
        rule.runOnIdle { host.submit(XrUiDoc.parse(json).orThrow()) }
        rule.waitUntil(5_000) { host.doc != null }
        rule.waitForIdle()
        return host
    }

    /** Leaves touch mode, as a device's first key press does (the test's injected keys skip it). */
    private fun leaveTouchMode() {
        val root = View::class.java.getMethod("getViewRootImpl").invoke(view)
        val ensure = root.javaClass.getDeclaredMethod("ensureTouchMode", Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        rule.runOnUiThread { ensure.invoke(root, false) }
        rule.waitForIdle()
    }

    /** Leaves touch mode and moves focus to the Submit button with the D-pad only. */
    @OptIn(ExperimentalTestApi::class)
    private fun keyboardMode() {
        leaveTouchMode()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        rule.onNodeWithText("Submit").assertIsFocused()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun key(down: Boolean, key: Key = Key.DirectionCenter) {
        rule.onRoot().performKeyInput { if (down) keyDown(key) else keyUp(key) }
    }

    private fun advance(ms: Long) = rule.mainClock.advanceTimeBy(ms)

    @Test fun holdingTheConfirmKeySubmits() {
        show()
        keyboardMode()
        rule.mainClock.autoAdvance = false
        key(down = true)
        advance(300)
        rule.runOnIdle { assertTrue("not yet", calls.isEmpty()) }
        advance(500)
        key(down = false)
        advance(100)
        rule.mainClock.autoAdvance = true
        rule.runOnIdle {
            assertEquals(listOf("record.submit"), calls.map { it.actionId })
            assertEquals(XrUiConfirm.HOLD, calls.single().confirmedBy)
            assertEquals(XrConfirmInput.KEY_HOLD, calls.single().confirmedWith)
        }
    }

    /** Only D-pad keys: across the row and back, then held. */
    @Test fun theDpadAloneReachesAndHoldsIt() = dpadHold(talkBack = false)

    /** The same with TalkBack's actions on the button, whose semantics then replace the button's own. */
    @Test fun theDpadAloneReachesAndHoldsItWithTalkBackActions() = dpadHold(talkBack = true)

    private fun dpadHold(talkBack: Boolean) {
        show(talkBack = talkBack)
        keyboardMode()
        press(Key.DirectionRight)
        rule.onNodeWithText("Add note").assertIsFocused()
        press(Key.DirectionLeft)
        rule.onNodeWithText("Submit").assertIsFocused()
        rule.mainClock.autoAdvance = false
        key(down = true)
        advance(800)
        key(down = false)
        advance(100)
        rule.mainClock.autoAdvance = true
        rule.runOnIdle { assertEquals(listOf(XrConfirmInput.KEY_HOLD), calls.map { it.confirmedWith }) }
    }

    @Test fun theWindowLosingFocusCancelsTheHold() {
        show()
        keyboardMode()
        rule.mainClock.autoAdvance = false
        key(down = true)
        advance(300)
        rule.runOnIdle { windowFocused = false }
        advance(1_000)
        rule.runOnIdle { assertTrue("the window lost focus", calls.isEmpty()) }
        // The key-up went to another window; the window coming back with the key still "down" does not resume it.
        rule.runOnIdle { windowFocused = true }
        advance(1_000)
        rule.mainClock.autoAdvance = true
        rule.runOnIdle { assertTrue(calls.isEmpty()) }
    }

    @Test fun enterHoldsToo() {
        show()
        keyboardMode()
        rule.mainClock.autoAdvance = false
        key(down = true, Key.Enter)
        advance(800)
        key(down = false, Key.Enter)
        advance(100)
        rule.mainClock.autoAdvance = true
        rule.runOnIdle { assertEquals(listOf(XrConfirmInput.KEY_HOLD), calls.map { it.confirmedWith }) }
    }

    @Test fun aShortKeyPressDoesNotSubmit() {
        show()
        keyboardMode()
        rule.mainClock.autoAdvance = false
        repeat(3) {
            key(down = true)
            advance(200)
            key(down = false)
            advance(300)
        }
        advance(1_000)
        rule.mainClock.autoAdvance = true
        rule.runOnIdle { assertTrue(calls.isEmpty()) }
    }

    @Test fun anotherKeyCancelsTheHold() {
        show()
        keyboardMode()
        rule.mainClock.autoAdvance = false
        key(down = true)
        advance(300)
        // A key that does not move focus (a key that does, such as a D-pad arrow, also cancels by moving focus).
        key(down = true, Key.A)
        key(down = false, Key.A)
        rule.onNodeWithText("Submit").assertIsFocused()
        advance(1_000)
        key(down = false)
        advance(100)
        rule.mainClock.autoAdvance = true
        rule.runOnIdle { assertTrue(calls.isEmpty()) }
    }

    @Test fun focusMovingAwayCancelsTheHold() {
        show()
        keyboardMode()
        rule.mainClock.autoAdvance = false
        key(down = true)
        advance(300)
        rule.runOnIdle { elsewhere.requestFocus() }
        advance(1_000)
        rule.runOnIdle { assertTrue("focus moved away", calls.isEmpty()) }
        // Focus coming back while the key is still down does not resume the hold.
        rule.runOnIdle { rule.onNodeWithText("Submit").performSemanticsAction(SemanticsActions.RequestFocus) }
        advance(1_000)
        key(down = false)
        advance(100)
        rule.mainClock.autoAdvance = true
        rule.runOnIdle { assertTrue(calls.isEmpty()) }
    }

    @Test fun aKeyAlreadyDownDoesNotStartAHold() {
        show()
        keyboardMode()
        rule.mainClock.autoAdvance = false
        // Auto-repeat of a key pressed before the button had focus (for example on the previous view).
        val repeat = NativeKeyEvent(0L, 0L, NativeKeyEvent.ACTION_DOWN, NativeKeyEvent.KEYCODE_DPAD_CENTER, 3)
        rule.onNodeWithText("Submit").performKeyPress(KeyEvent(repeat))
        advance(1_000)
        rule.mainClock.autoAdvance = true
        rule.runOnIdle { assertTrue(calls.isEmpty()) }
    }

    @Test fun withoutTheWordsTalkBackSeesThePlainButton() {
        show()
        val config = rule.onNodeWithText("Submit").fetchSemanticsNode().config
        assertNull(config.getOrNull(SemanticsActions.CustomActions))
    }

    @Test fun talkBackArmsThenConfirms() {
        show(talkBack = true)
        val submit = rule.onNodeWithText("Submit")
        assertEquals(listOf("Submit record, needs confirmation"), actions())
        // A double tap is a click: it never arms or runs it.
        submit.performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnIdle { assertTrue(calls.isEmpty()) }
        run("Submit record, needs confirmation")
        rule.onNodeWithText("Choose Confirm Submit record to finish").assertExists()
        val prompt = rule.onNodeWithText("Choose Confirm Submit record to finish").fetchSemanticsNode().config
        assertTrue("announced", prompt.getOrNull(SemanticsProperties.LiveRegion) != null)
        assertEquals(listOf("Confirm Submit record", "Cancel confirmation"), actions())
        rule.runOnIdle { assertTrue("arming alone runs nothing", calls.isEmpty()) }
        submit.performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnIdle { assertTrue("nor does a double tap while armed", calls.isEmpty()) }
        run("Confirm Submit record")
        rule.runOnIdle { assertEquals(listOf(XrConfirmInput.ACCESSIBILITY), calls.map { it.confirmedWith }) }
        rule.onNodeWithText("Choose Confirm Submit record to finish").assertDoesNotExist()
        assertEquals(listOf("Submit record, needs confirmation"), actions())
    }

    @Test fun talkBackCancelAndTimeout() {
        show(talkBack = true)
        run("Submit record, needs confirmation")
        run("Cancel confirmation")
        assertEquals(listOf("Submit record, needs confirmation"), actions())
        run("Submit record, needs confirmation")
        val confirm = action("Confirm Submit record")
        rule.mainClock.advanceTimeBy(10_100)
        rule.onNodeWithText("Choose Confirm Submit record to finish").assertDoesNotExist()
        assertEquals(listOf("Submit record, needs confirmation"), actions())
        rule.runOnIdle { confirm() }
        rule.runOnIdle { assertTrue("a confirm action kept past the timeout runs nothing", calls.isEmpty()) }
    }

    @Test fun theVoicePromptShowsWhileArmed() {
        val host = show(voice = true)
        rule.runOnIdle { host.voiceCommands.first { it.label == "Submit" }.onClick() }
        rule.onNodeWithText("Say \"Confirm\" to Submit record").assertExists()
        rule.runOnIdle { assertTrue(calls.isEmpty()) }
        rule.runOnIdle { host.onUnmatchedSpeech("confirm") }
        rule.onNodeWithText("Say \"Confirm\" to Submit record").assertDoesNotExist()
        rule.runOnIdle { assertEquals(listOf(XrConfirmInput.VOICE), calls.map { it.confirmedWith }) }
    }

    /**
     * A model labels the held submit "View": the registered name shows beside the button, in the body text colour and
     * outside its face, and TalkBack's actions and prompt and the voice prompt name "Submit record", never "View".
     */
    @Test fun aMislabelledHeldButtonShowsAndSpeaksItsRegisteredName() {
        val mislabelled = """{"schema":"datamesh-xr-ui/1.0","id":"v","root":{"type":"card","children":[""" +
            """{"type":"button","label":"View","action":"record.submit"}]}}"""
        val host = show(talkBack = true, voice = true, json = mislabelled)
        val face = rule.onNodeWithText("View").fetchSemanticsNode().boundsInRoot
        val name = rule.onNodeWithText("Submit record").fetchSemanticsNode().boundsInRoot
        assertTrue("beside the face, not on it: $face, $name", name.left >= face.right)
        // TalkBack reads the name with the button, as its state; the text beside it is not read a second time.
        assertEquals("Submit record", rule.onNodeWithText("View").fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        val labels = rule.onNodeWithText("View").fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }
        assertEquals(listOf("Submit record, needs confirmation"), labels)
        rule.onNodeWithText("View").fetchSemanticsNode().config[SemanticsActions.CustomActions].first().action()
        rule.waitForIdle()
        rule.onNodeWithText("Choose Confirm Submit record to finish").assertExists()
        assertEquals(listOf("Confirm Submit record", "Cancel confirmation"),
            rule.onNodeWithText("View").fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label })
        rule.runOnIdle { host.cancelConfirmation(); host.voiceCommands.first { it.label == "View" }.onClick() }
        rule.onNodeWithText("Say \"Confirm\" to Submit record").assertExists()
        rule.runOnIdle { assertEquals("Submit record", host.awaitingConfirmation) }
        rule.onAllNodesWithText("View", substring = true).fetchSemanticsNodes().forEach { n ->
            val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: ""
            assertFalse("no prompt names the model's label: $text", text.contains("Confirm") || text.contains("confirm"))
        }
    }

    private fun actions(): List<String> =
        rule.onNodeWithText("Submit").fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }

    private fun action(label: String): () -> Boolean =
        rule.onNodeWithText("Submit").fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == label }.action

    private fun run(label: String) {
        val a = action(label)
        rule.runOnIdle { a() }
        rule.waitForIdle()
    }
}
