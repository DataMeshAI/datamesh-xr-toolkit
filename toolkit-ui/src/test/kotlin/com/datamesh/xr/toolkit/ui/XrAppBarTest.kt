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
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The app bar's buttons, labels and TalkBack semantics, and its layout numbers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class XrAppBarTest {
    @get:Rule val rule = createComposeRule()

    private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    @Test fun adjustBecomesDoneAndRemoveRuns() {
        var adjusting by mutableStateOf(false)
        var removed = 0
        rule.setContent {
            XrAppBar(adjusting, { adjusting = it }, adjustLabel = "Adjust", doneLabel = "Done", removeLabel = "Remove", onRemove = { removed++ })
        }
        rule.onNodeWithText("Adjust").assert(isButton).assertWidthIsAtLeast(XrTargetSize.Minimum)
            .assertHeightIsAtLeast(XrTargetSize.Minimum).performClick()
        assertTrue(adjusting)
        rule.onNodeWithText("Done").assert(isButton).performClick()
        assertEquals(false, adjusting)
        rule.onNodeWithText("Remove").assert(isButton).performClick()
        assertEquals(1, removed)
    }

    @Test fun withoutRemoveThereIsOneButton() {
        rule.setContent { XrAppBar(false, {}, adjustLabel = "Adjust", doneLabel = "Done") }
        rule.onNodeWithText("Adjust").assert(isButton)
        assertEquals(0, rule.onAllNodesWithTextCount("Remove"))
    }

    @Test fun layoutRectsMatchTheWidth() {
        val r = XrAppBarLayout.rects(2)
        assertEquals(XrAppBarLayout.widthDp(2), r.last().right + XrAppBarLayout.PadDp, 1e-4f)
        assertEquals(XrAppBarLayout.heightDp, r[0].bottom + XrAppBarLayout.PadDp, 1e-4f)
        assertEquals(1, XrAppBarLayout.count(removable = false))
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String): Int =
        onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size
}
