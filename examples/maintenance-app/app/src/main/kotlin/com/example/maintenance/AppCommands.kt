// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.commands.XrCommand

// tutorial:k1-commands begin
/**
 * The commands of this app, defined once: the dock, the hand menu and voice all show this list, and each label is
 * also the voice phrase. Confirm is first (button 0 of the hand menu), and the only [CommandStyle.FILLED] one.
 *
 * Each command passes a change of [procedure] to [update], which applies it to the current state, so two commands
 * run before the next recomposition both take effect. Back and Next are disabled at the ends of the procedure, and
 * Confirm once the shown step is done; voice ignores disabled commands too.
 */
@Composable
fun appCommands(procedure: Procedure, update: ((Procedure) -> Procedure) -> Unit): List<XrCommand> = listOf(
    XrCommand(
        stringResource(R.string.cmd_confirm), Icons.Rounded.Check, CommandStyle.FILLED,
        enabled = !procedure.currentDone,
    ) { update(Procedure::confirm) },
    XrCommand(
        stringResource(R.string.cmd_next), Icons.AutoMirrored.Rounded.ArrowForward, CommandStyle.TONAL,
        enabled = procedure.canGoNext,
    ) { update(Procedure::next) },
    XrCommand(
        stringResource(R.string.cmd_back), Icons.AutoMirrored.Rounded.ArrowBack, CommandStyle.TEXT,
        enabled = procedure.canGoBack,
    ) { update(Procedure::back) },
)
// tutorial:k1-commands end
