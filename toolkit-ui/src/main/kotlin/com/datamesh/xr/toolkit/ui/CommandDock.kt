// Copyright 2026 DataMesh Inc.
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandBar
import com.datamesh.xr.toolkit.commands.XrCommand

/**
 * The dock presenter: [commands] as the fixed command bar. Every button is the same size, a fifth of [cardWidth] wide
 * and two label lines tall if any label wraps ([CommandBar]). Place it yourself (for example in an Orbiter under the
 * card) and wrap it in your Material theme. It draws in the current [com.datamesh.xr.toolkit.theme.XrTheme]
 * ([com.datamesh.xr.toolkit.theme.LocalXrTheme]; the Additive preset by default).
 */
@Composable
public fun CommandDock(commands: List<XrCommand>, cardWidth: Dp) {
    val labels = commands.map { it.label }
    val width = CommandBar.buttonWidth(cardWidth.value).dp
    val height = CommandBar.buttonHeight(labels, cardWidth.value).dp
    Dock(cardWidth) {
        commands.forEach { c -> DockButton(c.label, c.icon, c.style, c.enabled, c.heard, width = width, height = height, onClick = c.onClick) }
    }
}
