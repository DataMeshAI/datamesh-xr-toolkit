// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.interaction.Interactor
import com.datamesh.xr.toolkit.interaction.InteractorKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** XrDialog with an InteractionState per action: disabled disables the action, heard draws the heard ring. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1200dp")
class XrDialogStateTest {
    @get:Rule val rule = createComposeRule()
    private val runs = mutableListOf<String>()
    private fun c(label: String) = XrCommand(label, null, CommandStyle.TONAL) { runs += label }
    private val heard = InteractionState(selectedBy = setOf(Interactor(InteractorKind.VOICE)))

    private fun ImageBitmap.pixels(): List<Int> = toPixelMap().let { m -> (0 until m.height).flatMap { y -> (0 until m.width).map { x -> m[x, y].hashCode() } } }

    @Test fun disabledStateDisablesTheActionAndOnlyDrawnActionsAreAsked() {
        val asked = mutableListOf<Int>()
        rule.setContent {
            XrDialog("Delete the file?", "It cannot be restored.", listOf(c("Delete"), c("Keep"), c("Later"), c("Hidden")),
                state = { i -> asked += i; if (i == 0) InteractionState(disabled = true) else InteractionState.IDLE })
        }
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Delete the file?")).assertExists()
        rule.onNodeWithText("Delete").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).assertIsNotEnabled()
            .performClick()
        rule.onNodeWithText("Keep").assertIsEnabled().performClick()
        rule.onNodeWithText("Hidden").assertDoesNotExist()
        assertEquals(listOf("Keep"), runs)
        assertEquals(setOf(0, 1, 2), asked.toSet())
    }

    @Test fun heardStateDrawsTheHeardRing() {
        var state by mutableStateOf(InteractionState.IDLE)
        rule.setContent {
            XrDialog("Save?", "Changes are kept.", listOf(c("Save"), c("Cancel")), state = { i -> if (i == 0) state else InteractionState.IDLE },
                modifier = Modifier.testTag("dialog"))
        }
        val idle = rule.onNodeWithTag("dialog").captureToImage().pixels()
        state = heard
        rule.waitForIdle()
        val withHeard = rule.onNodeWithTag("dialog").captureToImage().pixels()
        assertNotEquals(idle, withHeard)
        // Heard does not disable: the action still runs.
        rule.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(listOf("Save"), runs)
    }
}
