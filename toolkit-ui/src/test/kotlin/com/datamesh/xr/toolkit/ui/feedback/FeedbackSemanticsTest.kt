// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.feedback

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.ui.XrTargetSize
import com.datamesh.xr.toolkit.ui.coach.XrHandCoach
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The coach, say-it hint and heard chip on the JVM: what TalkBack sees, and the chip's timing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FeedbackSemanticsTest {
    @get:Rule val rule = createComposeRule()

    private val polite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    @Test fun coachAnnouncesItsTextAndHasADismissButton() {
        var dismissed = 0
        rule.setContent { XrHandCoach("Turn your palm up", dismissLabel = "Got it", onDismiss = { dismissed++ }) }
        rule.onNodeWithText("Turn your palm up").assert(polite)
        rule.onNodeWithText("Got it", useUnmergedTree = true).assertExists()
        val button = rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        button.assertWidthIsAtLeast(XrTargetSize.Minimum).assertHeightIsAtLeast(XrTargetSize.Minimum)
        button.performClick()
        assertEquals(1, dismissed)
    }

    @Test fun hiddenCoachIsNotInTheTree() {
        rule.setContent { XrHandCoach("Turn your palm up", visible = false) }
        rule.onNodeWithText("Turn your palm up").assertDoesNotExist()
    }

    @Test fun sayItHintShowsOnlyWhileHovered() {
        var hovered by mutableStateOf(false)
        rule.setContent { XrSayIt("Say 'Confirm'", showHint = hovered) { Box(Modifier.size(96.dp)) } }
        rule.onNodeWithText("Say 'Confirm'").assertDoesNotExist()
        hovered = true
        rule.waitForIdle()
        rule.onNodeWithText("Say 'Confirm'").assertExists()
        hovered = false
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Say 'Confirm'").assertDoesNotExist()
    }

    @Test fun heardChipAppearsAndFadesAfterItsTimeout() {
        var heard by mutableStateOf<String?>(null)
        rule.mainClock.autoAdvance = false
        rule.setContent { XrHeardChip(heard, timing = HeardChipTiming(fadeInMs = 100, holdMs = 1_000, fadeOutMs = 200)) }
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithText("Heard: Confirm").assertDoesNotExist()
        heard = "Heard: Confirm"
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Heard: Confirm").assert(polite)
        // The caller clears its text early: the chip keeps it while it holds and fades.
        heard = null
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Heard: Confirm").assertExists()
        rule.mainClock.advanceTimeBy(600)
        rule.onNodeWithText("Heard: Confirm").assertDoesNotExist()
    }
}
