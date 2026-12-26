// Copyright 2026 DataMesh Inc.
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** TalkBack semantics, minimum target sizes and touch for the controls, on the JVM. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ControlSemanticsTest {
    @get:Rule val rule = createComposeRule()

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    @Test fun checkboxIsACheckboxTargetThatToggles() {
        var checked by mutableStateOf(false)
        rule.setContent { XrCheckbox("Captions", checked, { checked = it }) }
        val node = rule.onNodeWithText("Captions")
        node.assert(hasRole(Role.Checkbox)).assertIsOff().assertHeightIsAtLeast(XrTargetSize.Minimum)
        node.performClick()
        node.assertIsOn()
        assertTrue(checked)
    }

    @Test fun switchIsASwitch() {
        var checked by mutableStateOf(true)
        rule.setContent { XrSwitch("Auto save", checked, { checked = it }) }
        rule.onNodeWithText("Auto save").assert(hasRole(Role.Switch)).assertIsOn().performClick().assertIsOff()
    }

    @Test fun toggleButtonTogglesAndKeepsTheMinimumSize() {
        var checked by mutableStateOf(false)
        rule.setContent { XrToggleButton("Lights", checked, { checked = it }, size = 32.dp) }
        rule.onNodeWithText("Lights").assert(hasRole(Role.Switch))
            .assertWidthIsAtLeast(XrTargetSize.Minimum).assertHeightIsAtLeast(XrTargetSize.Minimum)
            .performClick().assertIsOn()
    }

    @Test fun disabledControlsAreDisabledAndIgnoreClicks() {
        var checked by mutableStateOf(false)
        rule.setContent { XrCheckbox("Captions", checked, { checked = it }, enabled = false) }
        rule.onNodeWithText("Captions").assertIsNotEnabled().performClick()
        assertEquals(false, checked)
    }

    @Test fun sliderReportsItsRangeAndSetsProgress() {
        var value by mutableFloatStateOf(4f)
        rule.setContent { XrSlider("Volume", value, { value = it }, Modifier.width(300.dp), valueRange = 0f..10f, steps = 4, valueText = "${value.toInt()}") }
        val node = rule.onNodeWithText("Volume")
        node.assert(hasProgressBarRangeInfo(ProgressBarRangeInfo(4f, 0f..10f, 4))).assert(hasStateDescription("4")).assertIsEnabled()
        node.performSemanticsAction(SemanticsActions.SetProgress) { it(7.1f) }
        assertEquals(8f, value, 1e-5f)
        rule.onNodeWithText("Volume").assert(hasStateDescription("8"))
    }

    @Test fun tappingTheTrackSetsTheSnappedValue() {
        var value by mutableFloatStateOf(0f)
        rule.setContent { XrSlider("Volume", value, { value = it }, Modifier.width(300.dp), valueRange = 0f..10f, steps = 4) }
        // The far right end of the slider: the track's last stop.
        rule.onNodeWithText("Volume").performTouchInput { click(androidx.compose.ui.geometry.Offset(right - 1f, bottom - 10f)) }
        assertEquals(10f, value, 0f)
    }

    @Test fun disabledSliderHasNoSetProgress() {
        rule.setContent { XrSlider("Volume", 0.5f, {}, enabled = false) }
        val config = rule.onNodeWithText("Volume").assertIsNotEnabled().fetchSemanticsNode().config
        assertEquals(null, config.getOrNull(SemanticsActions.SetProgress))
    }

    @Test fun progressReportsDeterminateAndIndeterminate() {
        rule.setContent {
            androidx.compose.foundation.layout.Column {
                XrProgress(0.25f, label = "Upload")
                XrProgress(null, label = "Sync", valueText = "Waiting")
            }
        }
        rule.onNodeWithText("Upload").assert(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.25f, 0f..1f)))
        rule.onNodeWithText("Sync").assert(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assert(hasStateDescription("Waiting"))
    }

    @Test fun compactProgressIsStillNamed() {
        rule.setContent { XrProgress(0.4f, "Download", Modifier.width(120.dp), showLabel = false) }
        rule.onNodeWithContentDescription("Download").assert(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.4f, 0f..1f)))
        rule.onAllNodes(androidx.compose.ui.test.hasText("Download")).assertCountEquals(0)
    }

    /** On/off controls are switches; only the checkbox is a checkbox. */
    @Test fun rolesAreConsistent() {
        rule.setContent {
            androidx.compose.foundation.layout.Column {
                XrToggleButton("Lights", false, {})
                XrSwitch("Auto save", false, {})
                XrCheckbox("Captions", false, {})
            }
        }
        assertEquals(2, rule.onAllNodes(hasRole(Role.Switch)).fetchSemanticsNodes().size)
        assertEquals(1, rule.onAllNodes(hasRole(Role.Checkbox)).fetchSemanticsNodes().size)
        rule.onNodeWithText("Captions").assert(hasRole(Role.Checkbox))
    }

    @Test fun listItemsAreSelectableButtonsAndScrollByVoice() {
        val state = LazyListState()
        var picked by mutableStateOf(-1)
        lateinit var down: () -> Unit
        rule.setContent {
            val scope = rememberCoroutineScope()
            down = listScrollCommands(XrListPhrases("Scroll up", "Scroll down"), state, scope)[1].onClick
            XrList(Modifier.height(200.dp), state) {
                items((0 until 30).toList()) { i -> XrListItem("Row $i", { picked = i }, selected = i == picked) }
            }
        }
        rule.onNodeWithText("Row 1").assert(hasRole(Role.Button)).assertHeightIsAtLeast(XrTargetSize.Minimum).performClick().assertIsSelected()
        assertEquals(1, picked)
        rule.runOnIdle { down() }
        rule.waitForIdle()
        assertTrue("scrolled down a page", state.firstVisibleItemIndex > 0)
    }

    @Test fun pokeTargetsReportBoundsInOrder() {
        val targets = XrPokeTargets()
        rule.setContent {
            androidx.compose.foundation.layout.Column {
                XrCheckbox("A", false, {}, Modifier.xrPokeTarget(targets, "a"))
                XrCheckbox("B", false, {}, Modifier.xrPokeTarget(targets, "b"))
            }
        }
        rule.waitForIdle()
        val rects = targets.rects(listOf("b", "a"))!!
        assertTrue(rects[0].top >= rects[1].bottom - 0.5f)
        assertTrue(rects[1].height >= XrTargetSize.Minimum.value - 0.5f)
        assertEquals(null, targets.rects(listOf("a", "missing")))
    }

}
