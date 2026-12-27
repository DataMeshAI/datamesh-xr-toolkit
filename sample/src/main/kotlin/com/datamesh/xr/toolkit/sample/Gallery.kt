// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.commands.CommandBar
import com.datamesh.xr.toolkit.commands.CommandStyle
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.interaction.Interactor
import com.datamesh.xr.toolkit.interaction.InteractorKind
import com.datamesh.xr.toolkit.interaction.toInteractionState
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.CommandDock
import com.datamesh.xr.toolkit.ui.HandMenu
import com.datamesh.xr.toolkit.ui.NearMenu
import com.datamesh.xr.toolkit.ui.PressableButton
import com.datamesh.xr.toolkit.ui.XrDialog
import com.datamesh.xr.toolkit.ui.XrPageDots
import com.datamesh.xr.toolkit.ui.XrSlate
import com.datamesh.xr.toolkit.ui.XrTooltip
import com.datamesh.xr.toolkit.ui.xrScrim

/**
 * Every toolkit component in each of [themes] side by side, with every press phase: the sample's first screen and the
 * source of the README screenshots. [background]: black is what an additive display shows as transparent; pass a grey
 * to judge how much a plate fogs.
 */
@Composable
fun ComponentGallery(
    modifier: Modifier = Modifier,
    background: Color = Color.Black,
    themes: List<XrTheme> = listOf(XrThemes.Additive, XrThemes.Mrtk3Style),
) {
    Row(modifier.background(background).horizontalScroll(rememberScrollState()).verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(48.dp)) {
        themes.forEach { theme -> XrThemeProvider(theme) { GalleryColumn() } }
    }
}

@Composable
private fun GalleryColumn() {
    val theme = LocalXrTheme.current
    val menu = sampleCommands()
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text(theme.name, Modifier.xrScrim(theme.colors), style = XrType.Title, color = theme.colors.textHi)

        Caption(stringResource(R.string.gallery_press_phases))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val c = cmd(stringResource(R.string.cmd_button), Icons.Rounded.Check, CommandStyle.TONAL)
            phaseSamples().forEach { (name, v) ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PressableButton(c, v)
                    Text(name, Modifier.xrScrim(theme.colors), style = XrType.Meta, color = theme.colors.meta)
                }
            }
        }
        Caption(stringResource(R.string.gallery_styles))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PressableButton(cmd(stringResource(R.string.cmd_confirm), Icons.Rounded.Check, CommandStyle.FILLED), PressVisual.IDLE)
            PressableButton(cmd(stringResource(R.string.cmd_edit), Icons.Rounded.Edit, CommandStyle.TONAL), PressVisual.IDLE)
            PressableButton(cmd(stringResource(R.string.cmd_back), Icons.Rounded.Close, CommandStyle.TEXT), PressVisual.IDLE)
            PressableButton(cmd(stringResource(R.string.cmd_end), Icons.Rounded.Close, CommandStyle.DANGER), PressVisual.IDLE)
            // Disabled and heard come from InteractionState here: the same look as XrCommand.enabled / heard.
            PressableButton(cmd(stringResource(R.string.cmd_disabled), Icons.Rounded.Search, CommandStyle.TONAL), InteractionState(disabled = true))
            PressableButton(cmd(stringResource(R.string.cmd_heard), Icons.Rounded.Refresh, CommandStyle.TONAL),
                InteractionState(selectedBy = setOf(Interactor(InteractorKind.VOICE))))
        }

        Caption(stringResource(R.string.gallery_hand_menu))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            val poke = Interactor(InteractorKind.POKE, HandSide.RIGHT)
            HandMenu(menu.take(4), { i -> if (i == 1) PressVisual(PressPhase.NEAR, 0.6f).toInteractionState(poke) else InteractionState.IDLE })
            HandMenu(menu, { i -> if (i == 2) PressVisual(PressPhase.PRESSED, 1f, 1f).toInteractionState(poke) else InteractionState.IDLE })
        }

        Caption(stringResource(R.string.gallery_near_menu))
        NearMenu(menu.take(6), { InteractionState.IDLE })

        Caption(stringResource(R.string.gallery_dialog))
        XrDialog(stringResource(R.string.gallery_dialog_title), stringResource(R.string.gallery_dialog_body),
            listOf(cmd(stringResource(R.string.cmd_confirm), Icons.Rounded.Check, CommandStyle.FILLED),
                cmd(stringResource(R.string.cmd_cancel), Icons.Rounded.Close, CommandStyle.TEXT)),
            visuals = listOf(PressVisual(PressPhase.NEAR, 0.8f)))

        Caption(stringResource(R.string.gallery_dock))
        CommandDock(menu.take(CommandBar.Slots), CommandBar.CardWidth.dp) { InteractionState.IDLE }

        Caption(stringResource(R.string.gallery_slate))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            XrSlate(Modifier.width(320.dp), title = stringResource(R.string.gallery_slate_title)) {
                Text(stringResource(R.string.gallery_slate_body), style = XrType.Body, color = theme.colors.text)
                XrPageDots(1, 4)
            }
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                XrTooltip(stringResource(R.string.gallery_tooltip), connectorDp = 28.dp)
                XrTooltip(stringResource(R.string.gallery_tooltip_plain))
            }
        }
    }
}

@Composable
private fun Caption(text: String) = LocalXrTheme.current.colors.let { c ->
    // Captions sit straight on the backdrop: the theme's scrim keeps them readable over a camera feed (Passthrough).
    Text(text, Modifier.xrScrim(c), style = XrType.Meta, color = c.meta)
}

@Composable
private fun phaseSamples() = listOf(
    stringResource(R.string.phase_idle) to PressVisual.IDLE,
    stringResource(R.string.phase_near_low) to PressVisual(PressPhase.NEAR, 0.3f),
    stringResource(R.string.phase_near_full) to PressVisual(PressPhase.NEAR, 1f),
    stringResource(R.string.phase_press_half) to PressVisual(PressPhase.PRESSED, 1f, 0.5f),
    stringResource(R.string.phase_press_full) to PressVisual(PressPhase.PRESSED, 1f, 1f),
)
