// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import android.view.KeyEvent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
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
 * XrFocusList: it takes focus on its own (in touch mode too) on the initial command, up and down move focus skipping
 * disabled commands, and the confirm keys run the focused command exactly once per press, in both overloads.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1200dp")
class FocusListTest {
    @get:Rule val rule = createComposeRule()
    private val runs = mutableListOf<String>()

    private fun c(label: String, enabled: Boolean = true) = XrCommand(label, null, CommandStyle.TONAL, enabled) { runs += label }
    private val five get() = listOf(c("One"), c("Two"), c("Three", enabled = false), c("Four"), c("Five"))

    @OptIn(ExperimentalTestApi::class)
    private fun press(code: Int) {
        rule.onRoot().performKeyInput { pressKey(Key(code)) }
        rule.waitForIdle()
    }

    /** The focused flags the slot overload last drew, by label. */
    private val focusedFlags = mutableMapOf<String, Boolean>()

    private fun slotList(commands: List<XrCommand>, initialFocus: Int) = rule.setContent {
        XrFocusList(commands, initialFocus = initialFocus) { command, focused, modifier ->
            focusedFlags[command.label] = focused
            Box(modifier.testTag(command.label).height(48.dp).clickable(enabled = command.enabled, onClick = command.onClick)) { Text(command.label) }
        }
    }

    private fun focusedLabels() = focusedFlags.filterValues { it }.keys.toList()

    @Test fun defaultListTakesInitialFocusInTouchModeAndMovesSkippingDisabled() {
        rule.setContent {
            Column {
                // A focusable before the list: the list must take focus itself, not by being first.
                Box(Modifier.size(48.dp).testTag("before").clickable {})
                XrFocusList(five, Modifier.testTag("list"), initialFocus = 1)
            }
        }
        rule.onNodeWithTag("list").assertIsFocused()
        rule.onAllNodes(isFocused()).assertCountEquals(1)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("Two"), runs)
        // The disabled third command is skipped.
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals(listOf("Two", "Four"), runs)
        press(KeyEvent.KEYCODE_DPAD_UP)
        press(KeyEvent.KEYCODE_NUMPAD_ENTER)
        assertEquals(listOf("Two", "Four", "Two"), runs)
        // Moving keys never run anything; nothing else took focus.
        press(KeyEvent.KEYCODE_DPAD_UP)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(3, runs.size)
        rule.onNodeWithTag("list").assertIsFocused()
    }

    @Test fun slotListReportsFocusedAndRunsOncePerConfirm() {
        slotList(five, initialFocus = 0)
        assertEquals(listOf("One"), focusedLabels())
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(listOf("Two"), focusedLabels())
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(listOf("Four"), focusedLabels())
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("Four"), runs)
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals(listOf("Four", "Four"), runs)
        // The item's own clickable never takes focus, so the key cannot click it a second time.
        rule.onAllNodes(isFocused()).assertCountEquals(1)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(listOf("Five"), focusedLabels())
    }

    @Test fun touchRunsAnItemDirectlyWithoutMovingFocus() {
        slotList(five, initialFocus = 0)
        rule.onNodeWithTag("Four").performClick()
        rule.waitForIdle()
        assertEquals(listOf("Four"), runs)
        assertEquals(listOf("One"), focusedLabels())
        rule.onNodeWithText("Three").performClick()
        assertEquals(listOf("Four"), runs)
    }

    @Test fun initialFocusOnDisabledOrOutOfRangeResolvesToAnEnabledCommand() {
        slotList(five, initialFocus = 2)
        assertEquals(listOf("Four"), focusedLabels())
    }

    @Test fun initialFocusPastTheEndTakesTheLast() {
        slotList(five, initialFocus = 99)
        assertEquals(listOf("Five"), focusedLabels())
    }

    @Test fun noEnabledCommandFocusesNothingAndRunsNothing() {
        slotList(listOf(c("A", false), c("B", false)), initialFocus = 0)
        assertTrue(focusedLabels().isEmpty())
        press(KeyEvent.KEYCODE_ENTER)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue(runs.isEmpty())
    }

    @Test fun emptyListIsFine() {
        rule.setContent { XrFocusList(emptyList()) }
        press(KeyEvent.KEYCODE_ENTER)
        assertTrue(runs.isEmpty())
    }

    @Test fun navigationArithmetic() {
        val l = five
        assertEquals(0, FocusListNav.resolve(l, -3))
        assertEquals(3, FocusListNav.resolve(l, 2))
        assertEquals(1, FocusListNav.resolve(listOf(c("a", false), c("b"), c("c", false)), 2))
        assertEquals(-1, FocusListNav.resolve(emptyList(), 0))
        assertEquals(3, FocusListNav.step(l, 1, 1))
        assertEquals(1, FocusListNav.step(l, 3, -1))
        assertEquals(-1, FocusListNav.step(l, 4, 1))
        assertEquals(-1, FocusListNav.step(l, 0, -1))
        assertEquals(-1, FocusListNav.step(l, -1, 1))
    }
}
