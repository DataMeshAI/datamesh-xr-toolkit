// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.xrstarter

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand

// tutorial:k1-commands begin
/**
 * The commands of this app, defined once: the dock, the hand menu and voice all show this list, and each label is
 * also the voice phrase. [onRun] receives the label of the command that ran. At most one command is
 * [CommandStyle.FILLED].
 */
@Composable
fun appCommands(onRun: (String) -> Unit): List<XrCommand> {
    fun command(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, style: CommandStyle) =
        XrCommand(label, icon, style) { onRun(label) }
    return listOf(
        command(stringResource(R.string.cmd_confirm), Icons.Rounded.Check, CommandStyle.FILLED),
        command(stringResource(R.string.cmd_next), Icons.Rounded.PlayArrow, CommandStyle.TONAL),
        command(stringResource(R.string.cmd_back), Icons.Rounded.Close, CommandStyle.TEXT),
    )
}
// tutorial:k1-commands end
