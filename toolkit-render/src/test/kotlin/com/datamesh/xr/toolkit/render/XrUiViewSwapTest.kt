// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import android.view.KeyEvent as NativeKeyEvent
import android.view.View
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.spec.XrUi
import com.datamesh.xr.toolkit.spec.XrUiDoc
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * An input held while the view changes (Robolectric): a touch, a mouse button or the confirm key held on the old view,
 * and TalkBack or voice armed on it, never run a button of the new view that needs a confirmation, even one drawn in
 * the same place. A new press on the new view still does.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class XrUiViewSwapTest {
    @get:Rule val rule = createComposeRule()
    private val calls = mutableListOf<XrActionCall>()
    private lateinit var view: View

    /**
     * Shows [first]. Descriptions are checked on the main thread ([Dispatchers.Unconfined]), so a new view is shown
     * within a frame of virtual time. With [oneCard], the first card is drawn alone, as a spatial panel draws it.
     */
    private fun show(first: XrUiDoc = record(), talkBack: Boolean = false, voice: Boolean = false, oneCard: Boolean = false): XrUiHost {
        lateinit var host: XrUiHost
        rule.setContent {
            view = LocalView.current
            val scope = rememberCoroutineScope()
            host = remember { XrUiHost(Pump.actions(calls), Pump.data(), scope, worker = Dispatchers.Unconfined) }
            host.clockMs = { rule.mainClock.currentTime }
            val talkBackWords = remember { XrUiAccessibilityConfirm(arm = { "$it, needs confirmation" },
                confirm = { "Confirm $it" }, cancel = "Cancel confirmation", prompt = { "Choose Confirm $it to finish" }) }
            val voiceWords = remember { XrUiVoiceConfirm(listOf("Confirm"), prompt = { "Say \"Confirm\" to $it" }) }
            SideEffect {
                if (talkBack) host.accessibilityConfirm = talkBackWords
                if (voice) host.voiceConfirm = voiceWords
            }
            if (!oneCard) XrUiHostContent(host, Modifier.width(420.dp))
            else host.current?.let { XrUiCardContent(host, it, 0, Modifier.width(420.dp)) }
        }
        rule.runOnIdle { host.submit(first) }
        rule.waitUntil(5_000) { host.doc != null }
        rule.waitForIdle()
        return host
    }

    private fun record(): XrUiDoc = XrUiDoc.parse(Pump.json("pump-record")).orThrow()

    /** Submits [next] (by default the same view again, parsed anew) and steps the paused clock until it is shown. */
    private fun swap(host: XrUiHost, next: XrUiDoc = record()) {
        val before = rule.runOnUiThread { host.current }
        rule.runOnUiThread { host.submit(next) }
        var frames = 0
        while (rule.runOnUiThread { host.current } === before) {
            check(++frames < 5) { "the new view was not shown" }
            rule.mainClock.advanceTimeByFrame()
        }
        rule.mainClock.advanceTimeByFrame()
    }

    /** The view shown now submitted again: the same description instance, its nodes the same objects. */
    private fun again(host: XrUiHost): XrUiDoc = rule.runOnUiThread { host.doc!! }

    private fun advance(ms: Long) = rule.mainClock.advanceTimeBy(ms)

    /** A fresh hold on the new view's Submit runs it: the guard only ignores the input that was already held. */
    private fun aNewHoldStillSubmits(expected: XrConfirmInput = XrConfirmInput.POINTER_HOLD) {
        rule.onNodeWithText("Submit").performTouchInput { down(center) }
        advance(800)
        rule.onNodeWithText("Submit").performTouchInput { up() }
        advance(100)
        rule.mainClock.autoAdvance = true
        rule.runOnIdle { assertEquals(listOf(expected), calls.map { it.confirmedWith }) }
    }

    @Test fun aTouchHeldAcrossANewViewDoesNotHoldItsButton() = touchHeldAcross(sameDoc = false, oneCard = false)

    @Test fun aTouchHeldAcrossTheSameDescriptionShownAgainDoesNotHoldIt() = touchHeldAcross(sameDoc = true, oneCard = false)

    /** A card drawn alone, as each spatial panel draws one. */
    @Test fun aTouchHeldAcrossANewViewDoesNotHoldItsButtonInACardOfItsOwn() = touchHeldAcross(sameDoc = false, oneCard = true)

    private fun touchHeldAcross(sameDoc: Boolean, oneCard: Boolean) {
        val host = show(oneCard = oneCard)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Submit").performTouchInput { down(center) }
        advance(300)
        // The same view again: a new Submit in the same place, under the finger that is still down.
        swap(host, if (sameDoc) again(host) else record())
        advance(2_000)
        rule.onRoot().performTouchInput { moveBy(Offset(1f, 0f)) }
        advance(1_000)
        rule.runOnIdle { assertTrue("the press began on the old view", calls.isEmpty()) }
        rule.onRoot().performTouchInput { up() }
        advance(100)
        rule.runOnIdle { assertTrue(calls.isEmpty()) }
        aNewHoldStillSubmits()
    }

    @Test fun aTouchHeldOnAnotherControlDoesNotHoldTheNewButtonUnderIt() {
        val host = show(XrUi.doc("v", XrUi.card(XrUi.button("Back", action = "view.overview"))))
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Back").performTouchInput { down(center) }
        advance(100)
        swap(host, XrUi.doc("w", XrUi.card(XrUi.button("Submit", action = "record.submit"))))
        advance(2_000)
        rule.runOnIdle { assertTrue("pressed before Submit was there", calls.isEmpty()) }
        rule.onRoot().performTouchInput { up() }
        advance(100)
        rule.runOnIdle { assertTrue("and the old button's click is gone with it", calls.isEmpty()) }
        aNewHoldStillSubmits()
    }

    @Test fun aMouseButtonHeldAcrossANewViewDoesNotHoldItsButton() {
        val host = show()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Submit").performMouseInput { moveTo(center); press() }
        advance(300)
        swap(host)
        advance(2_000)
        rule.onRoot().performMouseInput { moveBy(Offset(1f, 0f)) }
        advance(1_000)
        rule.runOnIdle { assertTrue("the press began on the old view", calls.isEmpty()) }
        rule.onRoot().performMouseInput { release() }
        advance(100)
        rule.runOnIdle { assertTrue(calls.isEmpty()) }
        rule.onNodeWithText("Submit").performMouseInput { moveTo(center); press() }
        advance(800)
        rule.onNodeWithText("Submit").performMouseInput { release() }
        advance(100)
        rule.mainClock.autoAdvance = true
        rule.runOnIdle { assertEquals(listOf(XrConfirmInput.POINTER_HOLD), calls.map { it.confirmedWith }) }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun theConfirmKeyHeldAcrossANewViewDoesNotHoldItsButton() {
        val host = show()
        leaveTouchMode()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        rule.onNodeWithText("Submit").assertIsFocused()
        rule.mainClock.autoAdvance = false
        rule.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        advance(300)
        swap(host)
        // Focus reaches the new Submit while the key is still down (the app or the system restores it), and the key
        // keeps repeating: none of it is a new press.
        rule.onNodeWithText("Submit").performSemanticsAction(SemanticsActions.RequestFocus)
        advance(16)
        rule.onNodeWithText("Submit").assertIsFocused()
        for (i in 1..20) {
            rule.onNodeWithText("Submit").performKeyPress(KeyEvent(NativeKeyEvent(0L, 0L, NativeKeyEvent.ACTION_DOWN, NativeKeyEvent.KEYCODE_DPAD_CENTER, i)))
            advance(50)
        }
        advance(1_000)
        rule.runOnIdle { assertTrue("the key went down on the old view", calls.isEmpty()) }
        rule.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        advance(100)
        rule.runOnIdle { assertTrue(calls.isEmpty()) }
        // A new press of the key holds it.
        rule.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        advance(800)
        rule.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        advance(100)
        rule.mainClock.autoAdvance = true
        rule.runOnIdle { assertEquals(listOf(XrConfirmInput.KEY_HOLD), calls.map { it.confirmedWith }) }
    }

    @Test fun talkBackArmedOnTheOldViewConfirmsNothingOnTheNewOne() = talkBackArmedAcross(sameDoc = false)

    @Test fun talkBackArmedConfirmsNothingAfterTheSameDescriptionIsShownAgain() = talkBackArmedAcross(sameDoc = true)

    private fun talkBackArmedAcross(sameDoc: Boolean) {
        val host = show(talkBack = true)
        actionOf("Submit record, needs confirmation").let { rule.runOnIdle { it() } }
        rule.waitForIdle()
        val staleConfirm = actionOf("Confirm Submit record")
        rule.mainClock.autoAdvance = false
        swap(host, if (sameDoc) again(host) else record())
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText("Choose Confirm Submit record to finish").assertDoesNotExist()
        assertEquals(listOf("Submit record, needs confirmation"), actions())
        rule.runOnIdle { assertTrue("the old view's confirm action runs nothing", !staleConfirm()) }
        rule.runOnIdle { assertTrue(calls.isEmpty()) }
    }

    @Test fun voiceArmedOnTheOldViewConfirmsNothingOnTheNewOne() = voiceArmedAcross(sameDoc = false)

    @Test fun voiceArmedConfirmsNothingAfterTheSameDescriptionIsShownAgain() = voiceArmedAcross(sameDoc = true)

    private fun voiceArmedAcross(sameDoc: Boolean) {
        val host = show(voice = true)
        rule.runOnIdle { host.voiceCommands.first { it.label == "Submit" }.onClick() }
        rule.onNodeWithText("Say \"Confirm\" to Submit record").assertExists()
        rule.mainClock.autoAdvance = false
        swap(host, if (sameDoc) again(host) else record())
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText("Say \"Confirm\" to Submit record").assertDoesNotExist()
        rule.runOnIdle { assertTrue("disarmed", host.awaitingConfirmation == null && !host.onUnmatchedSpeech("confirm")) }
        rule.runOnIdle { assertTrue(calls.isEmpty()) }
    }

    /** Leaves touch mode, as a device's first key press does (the test's injected keys skip it). */
    private fun leaveTouchMode() {
        val root = View::class.java.getMethod("getViewRootImpl").invoke(view)
        val ensure = root.javaClass.getDeclaredMethod("ensureTouchMode", Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        rule.runOnUiThread { ensure.invoke(root, false) }
        rule.waitForIdle()
    }

    private fun actions(): List<String> =
        rule.onNodeWithText("Submit").fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }

    private fun actionOf(label: String): () -> Boolean =
        rule.onNodeWithText("Submit").fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == label }.action
}
