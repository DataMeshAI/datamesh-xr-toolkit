// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.theme.LocalXrTheme

/*
 * The focus-list presenter (Presenter.FOCUS_LIST): commands in a column for one-dimensional input. The list itself is
 * the one focus target: it takes focus when it first appears, keeps the focused index, moves it with up and down and
 * runs the focused command on the confirm key. The items' own clickables are kept out of focus, so a key never reaches
 * them and a command runs once per press; they still run on touch and the system pointer.
 */

/**
 * The focus-list presenter: [commands] in a vertical list for a touchpad or D-pad, each drawn as a full-width button in
 * the current theme ([LocalXrTheme]), the focused one with the hovered look and a full accent outline (as the toolkit's
 * buttons show keyboard focus). See the overload with an `item` slot to draw the items yourself.
 *
 * The list requests input focus when it first appears, on the command at [initialFocus] (or the nearest enabled one
 * after it, else before it). D-pad up and down (and a touchpad swipe that the system delivers as those keys) move focus
 * between the enabled commands, skipping disabled ones; at either end the key is left to the screen, so focus can move
 * on to what lies beyond. Enter, the numeric keypad's Enter or the D-pad centre runs the focused command once per press
 * (on key up). Touch and the system pointer run any enabled command directly. A long list scrolls to keep the focused
 * command in view.
 */
@Composable
public fun XrFocusList(commands: List<XrCommand>, modifier: Modifier = Modifier, initialFocus: Int = 0): Unit =
    XrFocusList(commands, modifier, initialFocus) { command, focused, itemModifier ->
        val theme = LocalXrTheme.current
        // At least a target tall, taller for a wrapped label; an exact height, so the face fills the ring.
        ButtonFace(command, PressVisual.IDLE,
            itemModifier.fillMaxWidth().heightIn(min = XrTargetSize.Minimum + theme.button.ring * 2).height(IntrinsicSize.Min),
            vertical = false, focusedState = focused)
    }

/**
 * [XrFocusList] with your own items, for example Jetpack Compose Glimmer's `Button` or an app's component: [item] draws
 * one command, with `focused` true for the one that has the list's focus. Apply the given `modifier` to the item's root:
 * it keeps the item's own focus target (a `clickable`'s, a `Button`'s) out of focus, so keys reach only the list and
 * a command runs once per press, and it lets the list scroll the item into view. The list runs the command on the
 * confirm key; make the item itself run [XrCommand.onClick] on a click (for touch and the system pointer), and draw
 * [XrCommand.enabled] and `focused` as you like. Focus, keys and skipping are as in the default [XrFocusList].
 */
@Composable
public fun XrFocusList(
    commands: List<XrCommand>,
    modifier: Modifier = Modifier,
    initialFocus: Int = 0,
    item: @Composable (command: XrCommand, focused: Boolean, modifier: Modifier) -> Unit,
) {
    val requester = remember { FocusRequester() }
    var index by remember { mutableIntStateOf(initialFocus) }
    var hasFocus by remember { mutableStateOf(false) }
    var confirming by remember { mutableIntStateOf(-1) }
    val current = FocusListNav.resolve(commands, index)
    val latest by rememberUpdatedState(commands)
    val requesters = remember(commands.size) { List(commands.size) { BringIntoViewRequester() } }

    LaunchedEffect(requester) { requester.requestFocus() }
    LaunchedEffect(current, hasFocus) { if (hasFocus && current >= 0) requesters.getOrNull(current)?.bringIntoView() }

    Column(
        modifier
            .semantics { isTraversalGroup = true }
            .onKeyEvent { e ->
                val cmds = latest
                val at = FocusListNav.resolve(cmds, index)
                when {
                    e.key == Key.DirectionDown || e.key == Key.DirectionUp -> {
                        if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                        val next = FocusListNav.step(cmds, at, if (e.key == Key.DirectionDown) 1 else -1)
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
            .focusable()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        commands.forEachIndexed { i, c ->
            item(c, hasFocus && i == current, Modifier.focusProperties { canFocus = false }.bringIntoViewRequester(requesters[i]))
        }
    }
}

/** The focus list's index arithmetic: plain functions, so the skipping rules are tested without Compose. */
internal object FocusListNav {
    /**
     * The index that has focus when [wanted] is asked for: [wanted] itself when it is an enabled command, else the
     * nearest enabled one after it, else before it; -1 when no command is enabled.
     */
    fun resolve(commands: List<XrCommand>, wanted: Int): Int {
        if (commands.isEmpty()) return -1
        val start = wanted.coerceIn(0, commands.size - 1)
        for (i in start until commands.size) if (commands[i].enabled) return i
        for (i in start - 1 downTo 0) if (commands[i].enabled) return i
        return -1
    }

    /** The next enabled index from [from] in [direction] (+1 down, -1 up), or -1 at the end. */
    fun step(commands: List<XrCommand>, from: Int, direction: Int): Int {
        if (from < 0) return -1
        var i = from + direction
        while (i in commands.indices) {
            if (commands[i].enabled) return i
            i += direction
        }
        return -1
    }
}
