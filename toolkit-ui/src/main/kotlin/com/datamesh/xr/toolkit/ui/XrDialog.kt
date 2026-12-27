// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType

/**
 * A dialog slate (the MRTK3 dialog pattern): [title], [body] and up to three [actions] in a row of wide buttons (icon
 * beside label), [DialogWidthDp] wide. [visuals] pairs with [actions] by index, for poke; the buttons are also
 * clickable with the system pointer. TalkBack announces it as a pane titled [title], reads [title] as a heading and
 * each action as a button.
 */
@Composable
public fun XrDialog(
    title: String,
    body: String,
    actions: List<XrCommand>,
    modifier: Modifier = Modifier,
    visuals: List<PressVisual> = emptyList(),
) {
    val theme = LocalXrTheme.current
    Column(modifier.width(DialogWidthDp.dp).xrGlass(theme.colors.panel, theme.shapes.panel, theme.colors, theme.shapes.edgeWidth)
        .semantics { paneTitle = title }.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = XrType.Title, color = theme.colors.textHi, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() })
        Text(body, style = XrType.Body, color = theme.colors.text, maxLines = 6, overflow = TextOverflow.Ellipsis)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(theme.button.gap)) {
            actions.take(3).forEachIndexed { i, a ->
                ButtonFace(a, visuals.getOrElse(i) { PressVisual.IDLE }, Modifier.weight(1f).height(64.dp), vertical = false)
            }
        }
    }
}

/**
 * [XrDialog] driven by an [InteractionState] per action: [state] gives the state of the action at an index (for example
 * `{ i -> registry.state(keys[i]) }`), and is asked only for the (up to three) actions drawn. Each button draws its
 * state as [PressableButton] does: a disabled state disables the action, a heard state shows the heard ring, and hover
 * and press glow as in the [PressVisual] form.
 */
@Composable
public fun XrDialog(
    title: String,
    body: String,
    actions: List<XrCommand>,
    state: (index: Int) -> InteractionState,
    modifier: Modifier = Modifier,
) {
    val shown = actions.take(3)
    val states = shown.indices.map(state)
    XrDialog(title, body, shown.withStates(states), modifier, states.map { it.toPressVisual() })
}

/** The dialog's width, dp. */
public const val DialogWidthDp: Float = 400f
