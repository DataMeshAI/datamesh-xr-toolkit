// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand

/** A command with no action, for the gallery. */
internal fun cmd(label: String, icon: ImageVector?, style: CommandStyle, enabled: Boolean = true, heard: Boolean = false): XrCommand =
    XrCommand(label, icon, style, enabled, heard) {}

/**
 * The sample's eight commands, defined once. [onRun] receives the label of the command that ran; [heard] is the label
 * the speech recognizer just matched, drawn highlighted. Icons are Material Symbols (Apache-2.0).
 */
@Composable
internal fun sampleCommands(heard: String? = null, onRun: (String) -> Unit = {}): List<XrCommand> {
    fun c(label: String, icon: ImageVector, style: CommandStyle) =
        XrCommand(label, icon, style, heard = label == heard) { onRun(label) }
    return listOf(
        c(stringResource(R.string.cmd_confirm), Icons.Rounded.Check, CommandStyle.FILLED),
        c(stringResource(R.string.cmd_next), Icons.Rounded.Refresh, CommandStyle.TONAL),
        c(stringResource(R.string.cmd_edit), Icons.Rounded.Edit, CommandStyle.TONAL),
        c(stringResource(R.string.cmd_search), Icons.Rounded.Search, CommandStyle.TONAL),
        c(stringResource(R.string.cmd_long), Icons.Rounded.Warning, CommandStyle.TONAL),
        c(stringResource(R.string.cmd_contacts), Icons.Rounded.Person, CommandStyle.TONAL),
        c(stringResource(R.string.cmd_settings), Icons.Rounded.Settings, CommandStyle.TONAL),
        c(stringResource(R.string.cmd_back), Icons.Rounded.Close, CommandStyle.TEXT),
    )
}
