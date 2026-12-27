// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.theme.LocalXrTheme

/*
 * The focus list's horizontal layout: commands in a row for one-dimensional input, with the same rules (FocusListNav).
 * The row is the one focus target; left and right move the focused index (mirrored right-to-left), the confirm key runs
 * the focused command, and up and down are left to the screen. It does not scroll, so its items can share its width.
 */

/**
 * The horizontal [XrFocusList]: [commands] in a row of equal-width buttons, for a touchpad or D-pad, drawn as in the list
 * (the focused one with the hovered look and a full accent outline). Use it for a row of commands under a card or a
 * step. See the overload with an `item` slot to draw the items yourself.
 *
 * D-pad left and right (mirrored in a right-to-left layout, so the key moves the way it points) move focus between the
 * enabled commands, skipping disabled ones; at either end the key is left to the screen. Up and down are always left to
 * the screen, so focus can move off the row to what lies above or below. Enter, the numeric keypad's Enter or the D-pad
 * centre runs the focused command once per press (on key up). Touch and the system pointer run any enabled command
 * directly. Focus starts on [initialFocus] (or the nearest enabled command after it, else before it), and the row
 * remembers the focused command while it leaves and regains focus. The row does not scroll: it shares the width it is
 * given between its commands.
 *
 * Two things differ from [XrFocusList]:
 * - [requestFocus]: true (the default) requests input focus when the row first appears, as the list does. Pass false
 *   when another control on the screen takes focus first (a text field, a list above the row): the row then takes focus
 *   only when the user moves to it. Either way, wrap the row in `key(...)` to request focus again when its content
 *   changes, for example `key(step.id) { XrFocusRow(...) }`.
 * - The `item` slot of the other overload runs in a [RowScope], so an item can take `Modifier.weight`.
 */
@Composable
public fun XrFocusRow(
    commands: List<XrCommand>,
    modifier: Modifier = Modifier,
    initialFocus: Int = 0,
    requestFocus: Boolean = true,
): Unit =
    XrFocusRow(commands, modifier, initialFocus, requestFocus) { command, focused, itemModifier ->
        val theme = LocalXrTheme.current
        // An equal share of the row, at least a target tall; an exact height, so the face fills the ring.
        ButtonFace(command, PressVisual.IDLE,
            itemModifier.weight(1f).heightIn(min = XrTargetSize.Minimum + theme.button.ring * 2).height(IntrinsicSize.Min),
            vertical = false, focusedState = focused)
    }

/**
 * [XrFocusRow] with your own items: [item] draws one command in the row's [RowScope] (so it can take
 * `Modifier.weight(1f)` for equal widths), with `focused` true for the one that has the row's focus. Apply the given
 * `modifier` to the item's root: it keeps the item's own focus target out of focus, so keys reach only the row and a
 * command runs once per press. The row runs the command on the confirm key; make the item itself run
 * [XrCommand.onClick] on a click (for touch and the system pointer), and draw [XrCommand.enabled] and `focused` as you
 * like. Focus, keys, skipping and [requestFocus] are as in the default [XrFocusRow].
 */
@Composable
public fun XrFocusRow(
    commands: List<XrCommand>,
    modifier: Modifier = Modifier,
    initialFocus: Int = 0,
    requestFocus: Boolean = true,
    item: @Composable RowScope.(command: XrCommand, focused: Boolean, modifier: Modifier) -> Unit,
) {
    val requester = remember { FocusRequester() }
    var index by remember { mutableIntStateOf(initialFocus) }
    var hasFocus by remember { mutableStateOf(false) }
    var confirming by remember { mutableIntStateOf(-1) }
    val current = FocusListNav.resolve(commands, index)
    val latest by rememberUpdatedState(commands)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val itemModifier = remember { Modifier.focusProperties { canFocus = false } }

    // Only when the row first appears: a later change of requestFocus does not move focus.
    LaunchedEffect(requester) { if (requestFocus) requester.requestFocus() }

    Row(
        modifier
            .semantics { isTraversalGroup = true }
            .onKeyEvent { e ->
                val cmds = latest
                val at = FocusListNav.resolve(cmds, index)
                when {
                    e.key == Key.DirectionRight || e.key == Key.DirectionLeft -> {
                        if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                        // Index order runs from the start edge: right is forward left-to-right, backward right-to-left.
                        val forward = (e.key == Key.DirectionRight) != rtl
                        val next = FocusListNav.step(cmds, at, if (forward) 1 else -1)
                        if (next < 0) return@onKeyEvent false
                        index = next
                        true
                    }
                    e.key == Key.Enter || e.key == Key.NumPadEnter || e.key == Key.DirectionCenter -> {
                        if (at < 0) return@onKeyEvent false
                        if (e.type == KeyEventType.KeyDown) {
                            if (e.nativeKeyEvent.repeatCount == 0) confirming = at
                        } else if (e.type == KeyEventType.KeyUp) {
                            if (confirming == at) cmds[at].onClick()
                            confirming = -1
                        }
                        true
                    }
                    else -> false
                }
            }
            .focusRequester(requester)
            .onFocusChanged { hasFocus = it.isFocused }
            .focusable(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        commands.forEachIndexed { i, c -> item(c, hasFocus && i == current, itemModifier) }
    }
}
