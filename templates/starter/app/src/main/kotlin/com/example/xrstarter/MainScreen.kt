// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.xrstarter

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandBar
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.CommandDock
import com.datamesh.xr.toolkit.ui.HandMenu
import com.datamesh.xr.toolkit.ui.XrSlate
import com.datamesh.xr.toolkit.ui.XrSwitch

/**
 * The screen: a card with the [commands] in a dock under it, and the hand menu beside it while [menu] is shown. It
 * holds no state, so the screenshot test can draw it directly.
 *
 * On a headset, draw the hand menu in its own spatial panel at `menu.pose` instead (see the toolkit's sample app).
 */
@Composable
fun MainScreen(
    commands: List<XrCommand>,
    menu: HandMenuEngine.HandMenuState,
    status: String?,
    listening: Boolean,
    voiceAvailable: Boolean,
    onListen: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalXrTheme.current.colors
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            XrSlate(Modifier.width(CommandBar.CardWidth.dp), title = stringResource(R.string.app_name)) {
                Text(status ?: stringResource(R.string.status_idle), style = XrType.Body, color = colors.textHi)
                // tutorial:k2-switch begin
                if (voiceAvailable) XrSwitch(stringResource(R.string.listen), listening, onListen)
                // tutorial:k2-switch end
            }
            CommandDock(commands, CommandBar.CardWidth.dp)
        }
        // tutorial:k1-draw begin
        if (menu.shown) HandMenu(commands, menu.visuals)
        // tutorial:k1-draw end
    }
}
