// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.lazy.LazyListState
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/*
 * Voice for the controls: each control's actions as XrCommands, whose labels are the voice phrases. Feed them to your
 * speech matcher with the screen's other commands. The toolkit ships no phrases: pass whole phrases in the user's
 * language ("Lights on", not "on"), unique among the commands active together. The commands have no icon and the
 * TONAL style, so a presenter can show them too.
 */

/**
 * Voice phrases for a two-state control.
 *
 * @property on turns it on (checks it).
 * @property off turns it off (unchecks it).
 * @property toggle flips it, or null for no such command.
 */
public data class XrTogglePhrases(val on: String, val off: String, val toggle: String? = null)

/**
 * Voice phrases for a slider. Null leaves a command out.
 *
 * @property increase moves the value up one step.
 * @property decrease moves the value down one step.
 * @property minimum sets the minimum.
 * @property maximum sets the maximum.
 */
public data class XrSliderPhrases(
    val increase: String,
    val decrease: String,
    val minimum: String? = null,
    val maximum: String? = null,
)

/**
 * Voice phrases for scrolling a list.
 *
 * @property up scrolls up by a page.
 * @property down scrolls down by a page.
 */
public data class XrListPhrases(val up: String, val down: String)

/**
 * Commands for a toggle button, checkbox or switch currently [checked]: "on" and "off" call [onCheckedChange] with
 * true and false (saying "on" when it is on does nothing new); "toggle" with `!checked`.
 */
public fun toggleCommands(
    phrases: XrTogglePhrases,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
): List<XrCommand> = listOfNotNull(
    voiceCommand(phrases.on, enabled) { onCheckedChange(true) },
    voiceCommand(phrases.off, enabled) { onCheckedChange(false) },
    phrases.toggle?.let { voiceCommand(it, enabled) { onCheckedChange(!checked) } },
)

/**
 * Commands for a slider at [value]: increase and decrease by one step ([XrSliderMath.stepBy] with [steps] and
 * [continuousFraction]), minimum and maximum. Each calls [onValueChange] with the new, snapped value.
 */
public fun sliderCommands(
    phrases: XrSliderPhrases,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    continuousFraction: Float = 0.1f,
): List<XrCommand> = listOfNotNull(
    voiceCommand(phrases.increase, enabled) { onValueChange(XrSliderMath.stepBy(value, 1, valueRange, steps, continuousFraction)) },
    voiceCommand(phrases.decrease, enabled) { onValueChange(XrSliderMath.stepBy(value, -1, valueRange, steps, continuousFraction)) },
    phrases.minimum?.let { voiceCommand(it, enabled) { onValueChange(valueRange.start) } },
    phrases.maximum?.let { voiceCommand(it, enabled) { onValueChange(valueRange.endInclusive) } },
)

/** One command per list row: saying a row's label (the same text it shows) runs [onSelect] with its index. */
public fun listItemCommands(labels: List<String>, onSelect: (Int) -> Unit, enabled: Boolean = true): List<XrCommand> =
    labels.mapIndexed { i, label -> voiceCommand(label, enabled) { onSelect(i) } }

/** Commands that scroll the list in [state] up or down by a page (the rows now visible, less one), launched in [scope]. */
public fun listScrollCommands(phrases: XrListPhrases, state: LazyListState, scope: CoroutineScope): List<XrCommand> {
    fun scroll(direction: Int) = scope.launch {
        val page = (state.layoutInfo.visibleItemsInfo.size - 1).coerceAtLeast(1)
        val last = (state.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
        state.animateScrollToItem((state.firstVisibleItemIndex + direction * page).coerceIn(0, last))
    }
    return listOf(voiceCommand(phrases.up) { scroll(-1) }, voiceCommand(phrases.down) { scroll(1) })
}

private fun voiceCommand(phrase: String, enabled: Boolean = true, run: () -> Unit) =
    XrCommand(phrase, icon = null, style = CommandStyle.TONAL, enabled = enabled, onClick = { run() })
