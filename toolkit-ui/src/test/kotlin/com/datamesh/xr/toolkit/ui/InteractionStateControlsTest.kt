// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.interaction.Interactor
import com.datamesh.xr.toolkit.interaction.InteractorKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The InteractionState overloads: toggled, disabled and heard reach the controls' semantics and commands. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class InteractionStateControlsTest {
    @get:Rule val rule = createComposeRule()

    private val voice = Interactor(InteractorKind.VOICE)
    private val ray = Interactor(InteractorKind.FAR_RAY, HandSide.RIGHT)

    @Test fun togglesReadToggledAndDisabledFromTheState() {
        var flipped: Boolean? = null
        rule.setContent {
            Column {
                XrToggleButton("Lamp", InteractionState(toggled = true, hoveredBy = setOf(ray), proximity = 1f), { flipped = it })
                XrCheckbox("Captions", InteractionState(), {})
                XrSwitch("Auto save", InteractionState(toggled = true, disabled = true), {})
                XrListItem("Lobby", InteractionState(toggled = true), {})
            }
        }
        rule.onNodeWithText("Lamp").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).assertIsOn().assertIsEnabled()
            .performClick()
        assertEquals(false, flipped)
        rule.onNodeWithText("Captions").assertIsOff().assertIsEnabled()
        rule.onNodeWithText("Auto save").assertIsOn().assertIsNotEnabled()
        rule.onNodeWithText("Lobby").assertIsSelected()
    }

    @Test fun pressableButtonAndDockFollowTheState() {
        var clicks = 0
        val cmd = XrCommand("Open", null, CommandStyle.FILLED) { clicks++ }
        rule.setContent {
            Column {
                PressableButton(cmd, InteractionState(disabled = true))
                DockButton("Save", null, CommandStyle.TONAL, InteractionState(), 120.dp, 64.dp) { clicks++ }
            }
        }
        rule.onNodeWithText("Open").assertIsNotEnabled()
        rule.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(1, clicks)
    }

    @Test fun commandsFoldInDisabledAndHeard() {
        val cmd = XrCommand("Open", null, CommandStyle.FILLED) {}
        assertSame(cmd, cmd.withState(InteractionState(hoveredBy = setOf(ray))))
        val heard = cmd.withState(InteractionState(selectedBy = setOf(voice)))
        assertTrue(heard.heard); assertTrue(heard.enabled); assertSame(cmd.onClick, heard.onClick)
        assertFalse(cmd.withState(InteractionState(disabled = true)).enabled)
        assertFalse(cmd.copy(enabled = false).withState(InteractionState(selectedBy = setOf(voice))).enabled)
        assertEquals(listOf(true, false), listOf(cmd, cmd).withStates(listOf(InteractionState(selectedBy = setOf(voice)), InteractionState.IDLE)).map { it.heard })
    }
}
