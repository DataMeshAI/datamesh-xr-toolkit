// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.PressVisual
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * XrSlider with keys: a focus target outside touch mode (not when disabled); left and right move the value one stop or
 * 5 % of the range and finish on key up; up and down are left to the screen.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1200dp")
class SliderFocusTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var view: View
    private var value by mutableFloatStateOf(0.5f)
    private var finished = 0
    private val unhandled = mutableListOf<Key>()

    /** The first key press on a device: the window leaves touch mode and focuses its first focusable (see FocusTest). */
    private fun keyboardMode() {
        val root = View::class.java.getMethod("getViewRootImpl").invoke(view)
        val ensure = root.javaClass.getDeclaredMethod("ensureTouchMode", Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        rule.runOnUiThread { ensure.invoke(root, false) }
        rule.waitForIdle()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun press(code: Int) {
        rule.onRoot().performKeyInput { pressKey(Key(code)) }
        rule.waitForIdle()
    }

    private fun slider(
        steps: Int = 0,
        enabled: Boolean = true,
        range: ClosedFloatingPointRange<Float> = 0f..1f,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) = rule.setContent {
        view = LocalView.current
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            Column(Modifier.onKeyEvent { if (it.type == KeyEventType.KeyDown) unhandled += it.key; false }) {
                XrSlider("Volume", value, { value = it }, Modifier.width(400.dp).testTag("slider"), valueRange = range,
                    steps = steps, enabled = enabled, onValueChangeFinished = { finished++ })
                PressableButton(XrCommand("After", null, CommandStyle.TONAL) {}, PressVisual.IDLE)
            }
        }
    }

    @Test fun continuousSliderMovesFivePercentPerKeyAndFinishesOnKeyUp() {
        slider(range = 0f..200f).also { value = 100f }
        // Not focused in touch mode.
        rule.onAllNodes(isFocused()).assertCountEquals(0)
        keyboardMode()
        rule.onNodeWithTag("slider").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(110f, value, 1e-3f)
        assertEquals(1, finished)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(90f, value, 1e-3f)
        assertEquals(3, finished)
        assertEquals(emptyList<Key>(), unhandled)
    }

    @Test fun steppedSliderMovesOneStopAndClampsAtTheEnd() {
        // 4 stops between the ends: 0, 0.2, ..., 1.
        slider(steps = 4).also { value = 0.6f }
        keyboardMode()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(0.8f, value, 1e-4f)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(1f, value, 0f)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(0.8f, value, 1e-4f)
    }

    @Test fun upAndDownAreLeftToTheScreen() {
        slider()
        keyboardMode()
        rule.onNodeWithTag("slider").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_UP)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(listOf(Key.DirectionUp, Key.DirectionDown), unhandled)
        assertEquals(0.5f, value, 0f)
        assertEquals(0, finished)
        // Down moved focus on to the button below.
        rule.onNodeWithText("After").assertIsFocused()
    }

    @Test fun keysMoveTheThumbTheWayTheyPointRightToLeftToo() {
        // The track runs left to right in every layout direction, so right still raises the value.
        slider(direction = LayoutDirection.Rtl)
        keyboardMode()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(0.55f, value, 1e-4f)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(0.45f, value, 1e-4f)
    }

    @Test fun disabledSliderIsNotFocusable() {
        slider(enabled = false)
        keyboardMode()
        rule.onNodeWithText("After").assertIsFocused()
        rule.onAllNodes(isFocused()).assertCountEquals(1)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(0.5f, value, 0f)
    }
}
