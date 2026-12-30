// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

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
import com.datamesh.xr.toolkit.ui.XrProgress
import com.datamesh.xr.toolkit.ui.XrSlate
import com.datamesh.xr.toolkit.ui.XrSwitch

/**
 * The screen: a card with the step of [procedure] shown, the [commands] in a dock under it, and the hand menu beside
 * it while [menu] is shown. It holds no state of its own, so the screenshot test can draw it directly.
 *
 * On a headset with the device's hands the hand menu is drawn at the palm instead ([WorldHandMenu]), and the caller
 * passes a hidden [menu] here.
 */
@Composable
fun MainScreen(
    commands: List<XrCommand>,
    menu: HandMenuEngine.HandMenuState,
    procedure: MaintenanceProcedure,
    modelStatus: ModelStatus,
    listening: Boolean,
    voiceAvailable: Boolean,
    onListen: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalXrTheme.current.colors
    val total = procedure.steps.size
    val done = procedure.confirmed.size
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            XrSlate(Modifier.width(CommandBar.CardWidth.dp), title = stringResource(R.string.procedure_title)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.step_of, procedure.current + 1, total), style = XrType.Meta, color = colors.meta)
                    Text(procedure.step.title, style = XrType.Title, color = colors.textHi)
                    Text(procedure.step.instruction, style = XrType.Body, color = colors.text)
                    when {
                        procedure.complete ->
                            Text(stringResource(R.string.procedure_complete), style = XrType.Body, color = colors.pass)
                        procedure.current in procedure.confirmed ->
                            Text(stringResource(R.string.step_confirmed), style = XrType.Body, color = colors.pass)
                        else -> Text(stringResource(R.string.step_pending), style = XrType.Meta, color = colors.meta)
                    }
                    XrProgress(done.toFloat() / total, stringResource(R.string.progress, done, total))
                    Text(stringResource(modelStatus.message), style = XrType.Meta, color = colors.meta)
                    // tutorial:k2-switch begin
                    if (voiceAvailable) XrSwitch(stringResource(R.string.listen), listening, onListen)
                    // tutorial:k2-switch end
                }
            }
            CommandDock(commands, CommandBar.CardWidth.dp)
        }
        // tutorial:k1-draw begin
        if (menu.shown) HandMenu(commands, menu.visuals)
        // tutorial:k1-draw end
    }
}

private val ModelStatus.message: Int
    get() = when (this) {
        ModelStatus.NO_XR -> R.string.model_no_xr
        ModelStatus.LOADING -> R.string.model_loading
        ModelStatus.SHOWN -> R.string.model_shown
        ModelStatus.FAILED -> R.string.model_failed
    }
