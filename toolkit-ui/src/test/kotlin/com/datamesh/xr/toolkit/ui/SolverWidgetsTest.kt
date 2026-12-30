// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.solvers.CardPlacement
import com.datamesh.xr.toolkit.solvers.DirectionalIndicator
import com.datamesh.xr.toolkit.solvers.EntityHighlight
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Semantics of the solver-driven widgets. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SolverWidgetsTest {
    @get:Rule val rule = createComposeRule()

    @Test fun arrowIsAnnouncedOnlyWhileItShows() {
        var out by mutableStateOf(true)
        rule.setContent {
            val s = DirectionalIndicator.edge(CardPlacement.Offset(-60f, 0f), out)
            XrDirectionalArrow(s, Modifier.size(300.dp), contentDescription = "Panel to the right")
        }
        rule.onAllNodesWithContentDescription("Panel to the right").assertCountEquals(1)
        out = false
        rule.waitForIdle()
        rule.onAllNodesWithContentDescription("Panel to the right").assertCountEquals(0)
    }

    @Test fun arrowWithoutDescriptionIsDecorative() {
        rule.setContent { XrDirectionalArrow(DirectionalIndicator.edge(CardPlacement.Offset(60f, 0f), true), Modifier.size(300.dp)) }
        rule.onAllNodesWithContentDescription("", substring = true).assertCountEquals(0)
    }

    @Test fun dwellRingIsDecorative() {
        rule.setContent { XrDwellRing(0.5f) }
        rule.onAllNodesWithContentDescription("", substring = true).assertCountEquals(0)
    }

    @Test fun highlightIsAnnouncedOnlyWhileDrawnAndCaptionedOnlyWhenApproximate() {
        var confidence by mutableStateOf(FixConfidence.LOCKED)
        rule.setContent {
            XrEntityHighlight(EntityHighlight.of(HighlightStyle.OUTLINE, confidence), Modifier.size(200.dp), contentDescription = "Unit 3")
        }
        rule.onAllNodesWithContentDescription("Unit 3").assertCountEquals(1)
        rule.onAllNodesWithText("Approximate position").assertCountEquals(0)
        confidence = FixConfidence.APPROXIMATE
        rule.waitForIdle()
        rule.onAllNodesWithText("Approximate position").assertCountEquals(1)
        confidence = FixConfidence.LOST
        rule.waitForIdle()
        rule.onAllNodesWithContentDescription("Unit 3").assertCountEquals(0)
        rule.onAllNodesWithText("Approximate position").assertCountEquals(0)
    }

    @Test fun angleSizedHighlightIsAnnouncedAndCaptionedTheSameWay() {
        var confidence by mutableStateOf(FixConfidence.LOCKED)
        val eye = com.datamesh.xr.toolkit.math.Vec3(0f, 1.6f, 0f)
        val fix = com.datamesh.xr.toolkit.entity.EntityFix(
            com.datamesh.xr.toolkit.math.Pose3(com.datamesh.xr.toolkit.math.Vec3(0f, 1.6f, -3f)),
            com.datamesh.xr.toolkit.math.Vec3(1f, 0.7f, 0.5f), FixConfidence.LOCKED, 0,
        )
        val frame = com.datamesh.xr.toolkit.solvers.HighlightFrame.of(eye, fix)!!
        rule.setContent {
            XrEntityHighlight(
                EntityHighlight.of(HighlightStyle.OUTLINE, confidence), frame, Modifier.size(300.dp, 200.dp),
                tone = HighlightTone.ALERT, contentDescription = "Pump B",
            )
        }
        rule.onAllNodesWithContentDescription("Pump B").assertCountEquals(1)
        rule.onAllNodesWithText("Approximate position").assertCountEquals(0)
        confidence = FixConfidence.APPROXIMATE
        rule.waitForIdle()
        rule.onAllNodesWithText("Approximate position").assertCountEquals(1)
        confidence = FixConfidence.LOST
        rule.waitForIdle()
        rule.onAllNodesWithContentDescription("Pump B").assertCountEquals(0)
    }
}
