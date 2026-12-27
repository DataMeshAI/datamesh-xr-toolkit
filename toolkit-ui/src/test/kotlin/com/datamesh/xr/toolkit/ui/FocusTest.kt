// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.interaction.InteractorKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Keyboard, D-pad and touchpad focus: nothing is focused until a key asks for it, keys move focus and click, the focus
 * outline appears only with real focus (never from touch), and xrFocusState reports it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1200dp")
class FocusTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var view: View

    /**
     * The first key press on a device: the window leaves touch mode (`ViewRootImpl.ensureTouchMode(false)`, which the
     * test's injected keys skip) and focuses its first focusable, and the key is consumed. Only outside touch mode do
     * clickables take focus.
     */
    private fun keyboardMode() {
        val root = View::class.java.getMethod("getViewRootImpl").invoke(view)
        val ensure = root.javaClass.getDeclaredMethod("ensureTouchMode", Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        rule.runOnUiThread { ensure.invoke(root, false) }
        rule.waitForIdle()
    }

    /** One key press (down and up) through Compose's key input injection. */
    @OptIn(ExperimentalTestApi::class)
    private fun press(code: Int) {
        rule.onRoot().performKeyInput { pressKey(Key(code)) }
        rule.waitForIdle()
    }

    private fun ImageBitmap.pixels(): List<Int> = toPixelMap().let { m -> (0 until m.height).flatMap { y -> (0 until m.width).map { x -> m[x, y].hashCode() } } }

    @Test fun dockMovesFocusWithLeftAndRightAndClicksOnceOnConfirm() {
        val clicks = mutableListOf<String>()
        fun c(label: String, enabled: Boolean = true) = XrCommand(label, null, CommandStyle.TONAL, enabled) { clicks += label }
        rule.setContent {
            view = LocalView.current
            CommandDock(listOf(c("One"), c("Two", enabled = false), c("Three"), c("Four")), 600.dp)
        }
        // Nothing requests focus on its own.
        rule.onAllNodes(isFocused()).assertCountEquals(0)
        keyboardMode()
        rule.onNodeWithText("One").assertIsFocused()
        // The disabled button is skipped.
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        rule.onNodeWithText("Three").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        rule.onNodeWithText("Four").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        rule.onNodeWithText("Three").assertIsFocused()
        assertEquals(emptyList<String>(), clicks)

        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("Three"), clicks)
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals(listOf("Three", "Three"), clicks)
    }

    @Test fun pressableButtonsTakeFocusAndClickOnceOnEnter() {
        var clicks = 0
        rule.setContent {
            view = LocalView.current
            Column {
                PressableButton(XrCommand("Alpha", null, CommandStyle.TONAL) { clicks++ }, PressVisual.IDLE)
                XrToggleButton("Beta", checked = false, onCheckedChange = {})
                XrCheckbox("Gamma", checked = false, onCheckedChange = {})
                XrListItem("Delta", onClick = {})
            }
        }
        rule.onAllNodes(isFocused()).assertCountEquals(0)
        keyboardMode()
        rule.onNodeWithText("Alpha").assertIsFocused()
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals(1, clicks)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        rule.onNodeWithText("Beta").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        rule.onNodeWithText("Gamma").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        rule.onNodeWithText("Delta").assertIsFocused()
    }

    /** The outline is drawn only with key focus: a touch click leaves the button looking idle. */
    @Test fun outlineOnlyWithKeyFocusNeverFromTouch() {
        rule.setContent {
            view = LocalView.current
            Box(Modifier.testTag("button").size(120.dp)) {
                PressableButton(XrCommand("Alpha", null, CommandStyle.TONAL) {}, PressVisual.IDLE)
            }
        }
        val idle = rule.onNodeWithTag("button").captureToImage().pixels()
        rule.onNodeWithText("Alpha").performClick()
        rule.waitForIdle()
        rule.onAllNodes(isFocused()).assertCountEquals(0)
        assertEquals("a touch click changed the look", idle, rule.onNodeWithTag("button").captureToImage().pixels())

        keyboardMode()
        rule.onNodeWithText("Alpha").assertIsFocused()
        assertNotEquals("key focus shows no outline", idle, rule.onNodeWithTag("button").captureToImage().pixels())
    }

    /** Outside touch mode (after a key) a touch or mouse click on another button clicks it without moving focus there. */
    @OptIn(ExperimentalTestApi::class)
    @Test fun pointerClicksDoNotTakeFocus() {
        var clicks = 0
        rule.setContent {
            view = LocalView.current
            Column {
                PressableButton(XrCommand("Alpha", null, CommandStyle.TONAL) {}, PressVisual.IDLE)
                PressableButton(XrCommand("Beta", null, CommandStyle.TONAL) { clicks++ }, PressVisual.IDLE)
                DockButton("Gamma", null, CommandStyle.TONAL, enabled = true, heard = false, width = 96.dp, height = 64.dp) { clicks++ }
            }
        }
        keyboardMode()
        rule.onNodeWithText("Alpha").assertIsFocused()
        rule.onNodeWithText("Beta").performClick()
        rule.onNodeWithText("Gamma").performMouseInput { click() }
        rule.waitForIdle()
        assertEquals(2, clicks)
        rule.onNodeWithText("Alpha").assertIsFocused()
    }

    /** A FOCUS state passed to the InteractionState overload looks like the button's own focus. */
    @Test fun focusStateLooksLikeOwnFocus() {
        val cmd = XrCommand("Alpha", null, CommandStyle.TONAL) {}
        rule.setContent {
            view = LocalView.current
            Column {
                Box(Modifier.testTag("own").size(120.dp)) { PressableButton(cmd, InteractionState.IDLE) }
                Box(Modifier.testTag("state").size(120.dp)) { PressableButton(cmd, FocusedState) }
                Box(Modifier.testTag("idle").size(120.dp)) { PressableButton(cmd, InteractionState.IDLE) }
            }
        }
        keyboardMode()
        rule.onAllNodes(isFocused()).assertCountEquals(1)
        val own = rule.onNodeWithTag("own").captureToImage().pixels()
        val state = rule.onNodeWithTag("state").captureToImage().pixels()
        val idle = rule.onNodeWithTag("idle").captureToImage().pixels()
        fun diff(a: List<Int>, b: List<Int>) = a.indices.count { a[it] != b[it] }
        // The same look, up to a few anti-aliased edge pixels; far from the idle look.
        assertTrue("own focus and FOCUS state differ in ${diff(own, state)} pixels", diff(own, state) < own.size / 200)
        assertTrue(diff(own, idle) > own.size / 10)
    }

    /** DockButton with a FOCUS state draws focus (the ring in the accent), not just the hovered heard look. */
    @Test fun dockFocusStateUsesTheAccentRing() {
        val ray = InteractionState(hoveredBy = setOf(com.datamesh.xr.toolkit.interaction.Interactor(InteractorKind.FAR_RAY)))
        rule.setContent {
            view = LocalView.current
            Column {
                Box(Modifier.testTag("ray")) { DockButton("Go", null, CommandStyle.TONAL, ray, 96.dp, 64.dp) {} }
                Box(Modifier.testTag("focus")) { DockButton("Go", null, CommandStyle.TONAL, FocusedState, 96.dp, 64.dp) {} }
            }
        }
        assertNotEquals(rule.onNodeWithTag("ray").captureToImage().pixels(), rule.onNodeWithTag("focus").captureToImage().pixels())
    }

    @Test fun xrFocusStateReportsFocus() {
        val states = mutableListOf<InteractionState>()
        rule.setContent {
            view = LocalView.current
            Column {
                Box(Modifier.size(80.dp).xrFocusState { states += it }.clickable {})
                Box(Modifier.size(80.dp).clickable {})
            }
        }
        assertTrue(states.isNotEmpty())
        assertFalse(states.last().hovered)
        keyboardMode()
        assertTrue(states.last().hoveredBy(InteractorKind.FOCUS))
        assertEquals(1f, states.last().proximity)
        assertEquals(PressVisual(PressPhase.NEAR, 1f), states.last().toPressVisual())
        press(KeyEvent.KEYCODE_TAB)
        assertEquals(InteractionState.IDLE, states.last())
    }
}
