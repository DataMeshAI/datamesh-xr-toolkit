// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandBar
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.interaction.InteractionState

/**
 * The dock presenter: [commands] as the fixed command bar. Every button is the same size, a fifth of [cardWidth] wide
 * and two label lines tall if any label wraps ([CommandBar]). Place it yourself (for example in an Orbiter under the
 * card) and wrap it in your Material theme. It draws in the current [com.datamesh.xr.toolkit.theme.XrTheme]
 * ([com.datamesh.xr.toolkit.theme.LocalXrTheme]; the Additive preset by default). With a keyboard, D-pad or touchpad,
 * left and right move focus between the enabled buttons (disabled ones are skipped) and Enter or the D-pad centre
 * clicks the focused one; nothing is focused until such an input asks for it.
 */
@Composable
public fun CommandDock(commands: List<XrCommand>, cardWidth: Dp): Unit = CommandDock(commands, cardWidth) { InteractionState.IDLE }

/**
 * [CommandDock] driven by an [InteractionState] per command: [state] gives the state of the command at an index. Each
 * button is a [DockButton], disabled when the command or its state is, and drawn heard when the command is heard or
 * its state is heard or hovered.
 */
@Composable
public fun CommandDock(commands: List<XrCommand>, cardWidth: Dp, state: (index: Int) -> InteractionState) {
    val labels = commands.map { it.label }
    val width = CommandBar.buttonWidth(cardWidth.value).dp
    val height = CommandBar.buttonHeight(labels, cardWidth.value).dp
    Dock(cardWidth) {
        commands.forEachIndexed { i, c ->
            val s = state(i)
            DockButtonFace(c.label, c.icon, c.style, c.enabled && !s.disabled, c.heard || s.heard || s.hovered, width = width,
                height = height, onClick = c.onClick, focusedState = s.focused())
        }
    }
}

