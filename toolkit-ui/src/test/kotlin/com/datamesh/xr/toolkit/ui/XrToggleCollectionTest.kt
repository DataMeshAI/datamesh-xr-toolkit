// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.datamesh.xr.toolkit.interaction.InteractionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The toggle collection's selection rule, TalkBack semantics and per-item states. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class XrToggleCollectionTest {
    @get:Rule val rule = createComposeRule()

    private val isRadio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
    private val inGroup = SemanticsMatcher("in a selectable group") { node ->
        generateSequence(node.parent) { it.parent }.any { SemanticsProperties.SelectableGroup in it.config }
    }

    @Test fun selectionRule() {
        assertEquals(2, XrToggleSelection.next(0, 2, allowNone = false))
        assertEquals(0, XrToggleSelection.next(0, 0, allowNone = false))
        assertNull(XrToggleSelection.next(0, 0, allowNone = true))
        assertEquals(1, XrToggleSelection.next(null, 1, allowNone = true))
    }

    @Test fun segmentedIsARadioGroup() {
        var selected by mutableStateOf<Int?>(0)
        rule.setContent { XrToggleCollection(listOf("Day", "Week", "Month"), selected, { selected = it }) }
        rule.onNodeWithText("Day").assert(isRadio).assert(inGroup).assertIsSelected().assertHeightIsAtLeast(XrTargetSize.Minimum)
        rule.onNodeWithText("Week").assertIsNotSelected().performClick()
        assertEquals(1, selected)
        rule.onNodeWithText("Week").assertIsSelected()
        rule.onNodeWithText("Week").performClick()
        assertEquals(1, selected)
    }

    @Test fun radioAllowsNoneWhenAsked() {
        var selected by mutableStateOf<Int?>(1)
        rule.setContent {
            XrToggleCollection(listOf("Low", "High"), selected, { selected = it }, layout = XrToggleLayout.RADIO, allowNone = true)
        }
        rule.onNodeWithText("High").assert(isRadio).assertIsSelected().performClick()
        assertNull(selected)
    }

    @Test fun aDisabledStateDisablesThatItem() {
        var selected by mutableStateOf<Int?>(0)
        rule.setContent {
            XrToggleCollection(listOf("A", "B"), selected, { selected = it },
                states = listOf(InteractionState.IDLE, InteractionState(disabled = true)))
        }
        rule.onNodeWithText("B").assertIsNotEnabled().performClick()
        assertEquals(0, selected)
    }
}
