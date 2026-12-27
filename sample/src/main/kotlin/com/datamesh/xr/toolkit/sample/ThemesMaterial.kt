// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.theme.XrMaterialTheme
import com.datamesh.xr.toolkit.theme.XrTheme
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.PressableButton
import com.datamesh.xr.toolkit.ui.xrScrim

/**
 * Material 3 components beside the toolkit's in [theme], both themed by one [XrMaterialTheme]: a Material `Button`,
 * `OutlinedButton` and `Card` next to a [PressableButton]. On [backdrop] 2 (a bright room) for passthrough, else black.
 */
@Composable
internal fun MaterialSideBySide(theme: XrTheme, backdrop: Int, modifier: Modifier = Modifier) {
    val bg = when (backdrop) {
        0 -> Modifier.background(Color.Black)
        1 -> Modifier.background(Color(0xFF808080))
        else -> Modifier.roomBackdrop()
    }
    XrMaterialTheme(theme) {
        Column(modifier.then(bg).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(theme.name, Modifier.xrScrim(theme.colors), style = XrType.Title, color = theme.colors.textHi)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                PressableButton(cmd(stringResource(R.string.cmd_confirm), Icons.Rounded.Check, CommandStyle.FILLED), PressVisual.IDLE)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {}) { Text(stringResource(R.string.cmd_confirm)) }
                    OutlinedButton(onClick = {}) { Text(stringResource(R.string.cmd_cancel)) }
                }
                Card(Modifier.width(220.dp)) {
                    Box(Modifier.padding(16.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.themes_material_card_title), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.themes_material_card_body), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
