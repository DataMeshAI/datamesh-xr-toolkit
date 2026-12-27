// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.theme.LocalXrTheme

/**
 * The hand menu (the MRTK3 hand-menu pattern): a backplate exactly [HandMenuLayout.width] x [HandMenuLayout.height] dp
 * with each of the first [HandMenuLayout.MaxButtons] [commands] as a [PressableButton] at its [HandMenuLayout.buttons]
 * rectangle (absolute offsets: the very numbers the poke hit test uses). [visuals] pairs with [commands] by index;
 * missing entries are idle. Whether the menu is up is the caller's business (see `HandMenuEngine`): this only draws it.
 * TalkBack visits its buttons as one group, in layout order.
 */
@Composable
public fun HandMenu(commands: List<XrCommand>, visuals: List<PressVisual>, modifier: Modifier = Modifier) {
    val theme = LocalXrTheme.current
    val shown = commands.take(HandMenuLayout.MaxButtons)
    val n = shown.size
    Box(modifier.size(HandMenuLayout.width(n).dp, HandMenuLayout.height(n).dp)
        .xrGlass(theme.colors.backplate, theme.shapes.backplate, theme.colors, theme.shapes.edgeWidth)
        .semantics { isTraversalGroup = true }) {
        HandMenuLayout.buttons(n).forEachIndexed { i, r ->
            PressableButton(shown[i], visuals.getOrElse(i) { PressVisual.IDLE },
                Modifier.offset(r.left.dp, r.top.dp), size = r.width.dp)
        }
    }
}

/**
 * [HandMenu] with its visuals read from [visuals] when it draws. A `List` is not a stable type for Compose, so the
 * list form recomposes whenever it is handed a new list, even an equal one, and `HandMenuEngine` returns a new list on
 * every frame. Keep the visuals in a state instead (for example `remember { mutableStateOf(emptyList<PressVisual>()) }`,
 * set from each engine update): setting an equal list is no change, so the menu skips when its caller recomposes and
 * redraws only when the visuals really change.
 */
@Composable
public fun HandMenu(commands: List<XrCommand>, visuals: State<List<PressVisual>>, modifier: Modifier = Modifier) {
    HandMenu(commands, visuals.value, modifier)
}

/**
 * [HandMenu] driven by an [InteractionState] per command: [state] gives the state of the command at an index (for
 * example `{ i -> registry.state(keys[i]) }`). Each button is drawn as [PressableButton] with a state: a disabled state
 * disables it and a heard state shows the heard ring.
 */
@Composable
public fun HandMenu(commands: List<XrCommand>, state: (index: Int) -> InteractionState, modifier: Modifier = Modifier) {
    val states = commands.indices.map(state)
    HandMenu(commands.withStates(states), states.map { it.toPressVisual() }, modifier)
}
