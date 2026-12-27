// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import android.view.KeyEvent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * XrFocusRow: left and right move focus skipping disabled commands (mirrored right-to-left), the ends and up and down
 * are left to the screen, the confirm keys run the focused command once per press, and `requestFocus = false` leaves
 * focus where the screen put it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1200dp")
class FocusRowTest {
    @get:Rule val rule = createComposeRule()
    private val runs = mutableListOf<String>()

    /** The keys (down events) that reached the screen around the row, that is, that the row did not consume. */
    private val unhandled = mutableListOf<Key>()

    private fun c(label: String, enabled: Boolean = true) = XrCommand(label, null, CommandStyle.TONAL, enabled) { runs += label }
    private val five get() = listOf(c("One"), c("Two"), c("Three", enabled = false), c("Four"), c("Five"))

    @OptIn(ExperimentalTestApi::class)
    private fun press(code: Int) {
        rule.onRoot().performKeyInput { pressKey(Key(code)) }
        rule.waitForIdle()
    }

    /** The focused flags the slot overload last drew, by label. */
    private val focusedFlags = mutableMapOf<String, Boolean>()

    private fun focusedLabels() = focusedFlags.filterValues { it }.keys.toList()

    private val screen = Modifier.onKeyEvent { if (it.type == KeyEventType.KeyDown) unhandled += it.key; false }

    private fun slotRow(commands: List<XrCommand>, initialFocus: Int = 0, direction: LayoutDirection = LayoutDirection.Ltr) =
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Box(screen) {
                    XrFocusRow(commands, Modifier.width(600.dp), initialFocus = initialFocus) { command, focused, modifier ->
                        focusedFlags[command.label] = focused
                        Box(modifier.weight(1f).testTag(command.label).height(48.dp)
                            .clickable(enabled = command.enabled, onClick = command.onClick)) { Text(command.label) }
                    }
                }
            }
        }

    @Test fun defaultRowTakesFocusAndMovesSkippingDisabled() {
        rule.setContent {
            Column {
                Box(Modifier.size(48.dp).testTag("before").clickable {})
                XrFocusRow(five, Modifier.testTag("row").width(600.dp), initialFocus = 1)
            }
        }
        rule.onNodeWithTag("row").assertIsFocused()
        rule.onAllNodes(isFocused()).assertCountEquals(1)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("Two"), runs)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals(listOf("Two", "Four"), runs)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        press(KeyEvent.KEYCODE_NUMPAD_ENTER)
        assertEquals(listOf("Two", "Four", "Two"), runs)
        rule.onNodeWithTag("row").assertIsFocused()
    }

    @Test fun slotRowMovesSkipsAndHandsTheEndsBack() {
        slotRow(five)
        assertEquals(listOf("One"), focusedLabels())
        // At the start, left is the screen's.
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(listOf(Key.DirectionLeft), unhandled)
        assertEquals(listOf("One"), focusedLabels())
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(listOf("Two"), focusedLabels())
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(listOf("Four"), focusedLabels())
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(listOf("Five"), focusedLabels())
        unhandled.clear()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(listOf(Key.DirectionRight), unhandled)
        assertEquals(listOf("Five"), focusedLabels())
        assertTrue(runs.isEmpty())
    }

    @Test fun upAndDownAreLeftToTheScreen() {
        slotRow(five, initialFocus = 1)
        press(KeyEvent.KEYCODE_DPAD_UP)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(listOf(Key.DirectionUp, Key.DirectionDown), unhandled)
        assertTrue(runs.isEmpty())
    }

    @Test fun confirmRunsOncePerPressAndTheItemNeverTakesFocus() {
        slotRow(five, initialFocus = 3)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("Four"), runs)
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals(listOf("Four", "Four"), runs)
        rule.onAllNodes(isFocused()).assertCountEquals(1)
        assertTrue(unhandled.isEmpty())
    }

    @Test fun rightToLeftMirrorsTheKeys() {
        // Right-to-left, the first command is at the right edge: left moves forward through the commands.
        slotRow(five, direction = LayoutDirection.Rtl)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(listOf(Key.DirectionRight), unhandled)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(listOf("Two"), focusedLabels())
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(listOf("Four"), focusedLabels())
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(listOf("Two"), focusedLabels())
    }

    @Test fun touchRunsAnItemDirectlyWithoutMovingFocus() {
        slotRow(five)
        rule.onNodeWithTag("Four").performClick()
        rule.waitForIdle()
        assertEquals(listOf("Four"), runs)
        assertEquals(listOf("One"), focusedLabels())
    }

    @Test fun requestFocusFalseLeavesFocusToAnotherControlUntilTheUserMoves() {
        rule.setContent {
            val field = remember { FocusRequester() }
            LaunchedEffect(field) { field.requestFocus() }
            Column {
                Box(Modifier.size(48.dp).testTag("field").focusRequester(field).focusable())
                XrFocusRow(five, Modifier.testTag("row").width(600.dp), initialFocus = 1, requestFocus = false)
            }
        }
        rule.onNodeWithTag("field").assertIsFocused()
        rule.onNodeWithTag("row").assertIsNotFocused()
        // The screen moves focus down onto the row; it then works as usual, from its initial command.
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        rule.onNodeWithTag("row").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("Four"), runs)
    }

    @Test fun requestFocusFalseDrawsNothingFocused() {
        rule.setContent {
            val field = remember { FocusRequester() }
            LaunchedEffect(field) { field.requestFocus() }
            Column {
                Box(Modifier.size(48.dp).focusRequester(field).focusable())
                XrFocusRow(five, requestFocus = false) { command, focused, modifier ->
                    focusedFlags[command.label] = focused
                    Box(modifier.weight(1f).height(48.dp)) { Text(command.label) }
                }
            }
        }
        assertTrue(focusedLabels().isEmpty())
    }

    @Test fun noEnabledCommandRunsNothingAndHandsKeysBack() {
        slotRow(listOf(c("A", false), c("B", false)))
        assertTrue(focusedLabels().isEmpty())
        press(KeyEvent.KEYCODE_ENTER)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue(runs.isEmpty())
        assertEquals(listOf(Key.Enter, Key.DirectionRight), unhandled)
    }

    @Test fun emptyRowIsFine() {
        rule.setContent { XrFocusRow(emptyList()) }
        press(KeyEvent.KEYCODE_ENTER)
        assertTrue(runs.isEmpty())
    }
}
