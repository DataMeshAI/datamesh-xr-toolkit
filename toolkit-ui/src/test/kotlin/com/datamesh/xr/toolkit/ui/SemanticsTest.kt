// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

/** What TalkBack sees: roles, labels, disabled state, headings, pane titles, state descriptions and target sizes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SemanticsTest {
    @get:Rule val rule = createComposeRule()

    private fun role(r: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, r)

    private var clicks = 0
    private fun cmd(label: String, enabled: Boolean = true) = XrCommand(label, null, CommandStyle.TONAL, enabled) { clicks++ }

    @Test fun pressableButtonIsAButtonNamedByItsLabel() {
        rule.setContent { PressableButton(cmd("Confirm"), PressVisual.IDLE) }
        rule.onNodeWithText("Confirm").assert(role(Role.Button)).assertIsEnabled().assertHasClickAction().performClick()
        assertEquals(1, clicks)
    }

    @Test fun disabledButtonsAreReportedDisabled() {
        rule.setContent { PressableButton(cmd("Search", enabled = false), PressVisual.IDLE) }
        rule.onNodeWithText("Search").assert(role(Role.Button)).assertIsNotEnabled()
    }

    @Test fun pressableButtonNeverShrinksBelowTheMinimum() {
        rule.setContent { Box { PressableButton(cmd("Tiny"), PressVisual.IDLE, size = 20.dp) } }
        rule.onNodeWithText("Tiny").assertWidthIsAtLeast(XrTargetSize.Minimum).assertHeightIsAtLeast(XrTargetSize.Minimum)
    }

    @Test fun pressableButtonKeepsItsSizeAboveTheMinimum() {
        rule.setContent { Box { PressableButton(cmd("Normal"), PressVisual.IDLE, size = 96.dp) } }
        rule.onNodeWithText("Normal").assertWidthIsEqualTo(96.dp)
    }

    @Test fun dockButtonsAreButtonsAndKeepTheMinimum() {
        rule.setContent {
            Box {
                DockButton("Back", null, CommandStyle.TEXT, enabled = false, heard = false, width = 30.dp, height = 30.dp) {}
            }
        }
        rule.onNodeWithText("Back").assert(role(Role.Button)).assertIsNotEnabled()
        rule.onNode(role(Role.Button)).assertWidthIsAtLeast(XrTargetSize.Minimum).assertHeightIsAtLeast(XrTargetSize.Minimum)
    }

    @Test fun commandDockAndHandMenuExposeEveryCommand() {
        val commands = listOf(cmd("One"), cmd("Two"), cmd("Three", enabled = false))
        rule.setContent { Box { CommandDock(commands, 560.dp); HandMenu(commands, emptyList(), Modifier) } }
        for (l in listOf("One", "Two")) rule.onAllNodesWithTextCount(l, 2)
        assertEquals(6, rule.onAllNodes(role(Role.Button)).fetchSemanticsNodes().size)
    }

    @Test fun dialogHasAPaneTitleAHeadingAndActionButtons() {
        rule.setContent { XrDialog("Delete file?", "This cannot be undone.", listOf(cmd("Delete"), cmd("Cancel"))) }
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Delete file?")).assertExists()
        rule.onNodeWithText("Delete file?").assert(isHeading())
        rule.onNodeWithText("Delete").assert(role(Role.Button))
        rule.onNodeWithText("Cancel").assert(role(Role.Button))
    }

    @Test fun slateTitleIsAHeading() {
        rule.setContent { XrSlate(title = "Steps") {} }
        rule.onNodeWithText("Steps").assert(isHeading())
    }

    @Test fun pageDotsUseTheCallersStateDescription() {
        rule.setContent { XrPageDots(page = 1, count = 5, stateDescription = "Page 2 of 5") }
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Page 2 of 5")).assertExists()
    }

    @Test fun tooltipReadsAsOneItem() {
        rule.setContent { XrTooltip("Valve A", connectorDp = 20.dp) }
        val node = rule.onNodeWithText("Valve A").fetchSemanticsNode()
        assertEquals(listOf("Valve A"), node.config.getOrNull(SemanticsProperties.Text)?.map { it.text })
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String, n: Int) =
        assertEquals(n, onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size)
}
