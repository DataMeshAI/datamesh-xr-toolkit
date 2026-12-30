// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.content.res.Resources
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand

/** The command labels, which are also the voice phrases. */
data class CommandLabels(val confirm: String, val next: String, val back: String) {
    companion object {
        fun from(res: Resources) = CommandLabels(
            confirm = res.getString(R.string.cmd_confirm),
            next = res.getString(R.string.cmd_next),
            back = res.getString(R.string.cmd_back),
        )
    }
}

// tutorial:k1-commands begin
/**
 * The commands of this app, defined once: the dock, the hand menu and voice all show this list, and each label is
 * also the voice phrase. They drive [procedure]: a command is disabled when it cannot run on the step shown. At most
 * one command is [CommandStyle.FILLED].
 *
 * Confirm is first, so it is the hand menu's button 0.
 */
fun appCommands(labels: CommandLabels, procedure: MaintenanceProcedure): List<XrCommand> = listOf(
    XrCommand(labels.confirm, Icons.Rounded.Check, CommandStyle.FILLED, enabled = procedure.canConfirm) {
        procedure.confirm()
    },
    XrCommand(labels.next, Icons.AutoMirrored.Rounded.ArrowForward, CommandStyle.TONAL, enabled = procedure.canNext) {
        procedure.next()
    },
    XrCommand(labels.back, Icons.AutoMirrored.Rounded.ArrowBack, CommandStyle.TEXT, enabled = procedure.canBack) {
        procedure.back()
    },
)
// tutorial:k1-commands end

/** [appCommands] with the labels from the app's resources, rebuilt when [procedure] or the locale changes. */
@Composable
fun appCommands(procedure: MaintenanceProcedure): List<XrCommand> {
    LocalConfiguration.current // read, so a locale change recomposes with the new labels
    return appCommands(CommandLabels.from(LocalContext.current.resources), procedure)
}
