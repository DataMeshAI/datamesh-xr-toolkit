// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.PanelMapping
import com.datamesh.xr.toolkit.input.PokeStateMachine
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.PressVisual
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.interaction.Interactor
import com.datamesh.xr.toolkit.interaction.InteractorKind
import com.datamesh.xr.toolkit.interaction.toInteractionState
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrTheme
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.XrCheckbox
import com.datamesh.xr.toolkit.ui.XrList
import com.datamesh.xr.toolkit.ui.XrListItem
import com.datamesh.xr.toolkit.ui.XrListPhrases
import com.datamesh.xr.toolkit.ui.XrPokeTargets
import com.datamesh.xr.toolkit.ui.XrProgress
import com.datamesh.xr.toolkit.ui.XrSlider
import com.datamesh.xr.toolkit.ui.XrSliderPhrases
import com.datamesh.xr.toolkit.ui.XrSwitch
import com.datamesh.xr.toolkit.ui.XrToggleButton
import com.datamesh.xr.toolkit.ui.XrTogglePhrases
import com.datamesh.xr.toolkit.ui.listItemCommands
import com.datamesh.xr.toolkit.ui.listScrollCommands
import com.datamesh.xr.toolkit.ui.sliderCommands
import com.datamesh.xr.toolkit.ui.toggleCommands
import com.datamesh.xr.toolkit.ui.xrPokeTarget
import com.datamesh.xr.toolkit.ui.xrScrim
import com.datamesh.xr.toolkit.voice.CommandMatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val VolumeMax = 10f
private const val VolumeSteps = 9

/**
 * The controls, live, in both presets (they share one state): touch and the system pointer work, a button runs a
 * simulated poke through the real poke state machine, and a typed phrase runs the controls' voice commands. Below:
 * every control in every state ([ControlsGallery]).
 */
@Composable
fun ControlsDemo(modifier: Modifier = Modifier) {
    var alerts by remember { mutableStateOf(false) }
    var captions by remember { mutableStateOf(true) }
    var autoSave by remember { mutableStateOf(false) }
    var volume by remember { mutableFloatStateOf(4f) }
    var room by remember { mutableIntStateOf(0) }
    var alertsVisual by remember { mutableStateOf(PressVisual.IDLE) }
    var typed by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val targets = remember { XrPokeTargets() }
    val matcher = remember { CommandMatcher() }
    val rooms = stringArrayResource(R.array.ctl_rooms).toList()

    // Voice: every control's commands, phrases from resources. Labels must be unique across the list.
    val commands = toggleCommands(XrTogglePhrases(stringResource(R.string.phrase_alerts_on), stringResource(R.string.phrase_alerts_off)), alerts, { alerts = it }) +
        toggleCommands(XrTogglePhrases(stringResource(R.string.phrase_captions_on), stringResource(R.string.phrase_captions_off)), captions, { captions = it }) +
        toggleCommands(XrTogglePhrases(stringResource(R.string.phrase_auto_save_on), stringResource(R.string.phrase_auto_save_off)), autoSave, { autoSave = it }) +
        sliderCommands(XrSliderPhrases(stringResource(R.string.phrase_volume_up), stringResource(R.string.phrase_volume_down),
            stringResource(R.string.phrase_volume_min), stringResource(R.string.phrase_volume_max)), volume, { volume = it }, 0f..VolumeMax, VolumeSteps) +
        listItemCommands(rooms, { room = it; scope.launch { listState.animateScrollToItem(it) } }) +
        listScrollCommands(XrListPhrases(stringResource(R.string.phrase_scroll_up), stringResource(R.string.phrase_scroll_down)), listState, scope)
    val ranText = stringResource(R.string.voice_ran)
    val noMatch = stringResource(R.string.voice_no_match)

    // A scripted fingertip pokes the Alerts toggle (Additive column): it approaches, pushes 12 mm in and comes back out.
    // The poke state machine turns that into near / pressed visuals and a click on release, exactly as for a real hand.
    fun simulatePoke() = scope.launch {
        val rect = targets["alerts"] ?: return@launch
        val mapping = PanelMapping(0f, 0f, metresPerDp = 0.001f)
        val poke = PokeStateMachine()
        val buttons = mapping.buttons(listOf(rect))
        val centre = mapping.toLocal(rect.centerX, rect.centerY)
        val frames = 60
        for (f in 0..frames) {
            val r = poke.update(Vec3(centre.x, centre.y, pokeDepthAt(f.toFloat() / frames)), buttons, f * 20L)
            alertsVisual = r.visuals[0]
            if (r.clicked != null) alerts = !alerts
            delay(20)
        }
        alertsVisual = PressVisual.IDLE
    }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.ctl_intro), style = XrType.Meta, color = XrThemes.Additive.colors.meta)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(typed, { typed = it }, label = { Text(stringResource(R.string.ctl_type_hint)) }, singleLine = true,
                modifier = Modifier.weight(1f))
            Button(onClick = {
                val match = matcher.match(typed, commands)
                status = if (match == null) noMatch.format(typed) else { match.onClick(); ranText.format(match.label) }
            }) { Text(stringResource(R.string.voice_run)) }
        }
        Button(onClick = { simulatePoke() }) { Text(stringResource(R.string.ctl_poke)) }
        status?.let { Text(it, style = XrType.Body, color = XrThemes.Additive.colors.textHi) }

        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
            listOf(XrThemes.Additive, XrThemes.Mrtk3Style).forEachIndexed { i, theme ->
                XrThemeProvider(theme) {
                    Column(Modifier.width(360.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(theme.name, Modifier.xrScrim(theme.colors), style = XrType.Title, color = theme.colors.textHi)
                        Caption(stringResource(R.string.ctl_live))
                        XrToggleButton(stringResource(R.string.ctl_alerts), alerts, { alerts = it },
                            if (i == 0) Modifier.xrPokeTarget(targets, "alerts") else Modifier,
                            icon = Icons.Rounded.Notifications, visual = if (i == 0) alertsVisual else PressVisual.IDLE)
                        XrCheckbox(stringResource(R.string.ctl_captions), captions, { captions = it })
                        XrSwitch(stringResource(R.string.ctl_auto_save), autoSave, { autoSave = it }, Modifier.width(320.dp))
                        XrSlider(stringResource(R.string.ctl_volume), volume, { volume = it }, Modifier.width(320.dp),
                            valueRange = 0f..VolumeMax, steps = VolumeSteps, valueText = volume.toInt().toString())
                        XrProgress(volume / VolumeMax, stringResource(R.string.ctl_download), Modifier.width(320.dp),
                            stringResource(R.string.ctl_percent, (volume * 10).toInt()))
                        RoomList(rooms, room, { room = it }, listState.takeIf { i == 0 } ?: rememberLazyListState())
                    }
                }
            }
        }
        ControlsGallery()
    }
}

/** The scripted fingertip's distance in front of the face (m) at [t] 0..1: 60 mm out, 12 mm in, back out. */
internal fun pokeDepthAt(t: Float): Float =
    if (t < 0.5f) 0.06f - 0.072f * (t / 0.5f) else -0.012f + 0.072f * ((t - 0.5f) / 0.5f)

/**
 * Every control in every state, in each of [themes] side by side: the source of `docs/images/controls.png`.
 * [background]: black is what an additive display shows as transparent.
 */
@Composable
fun ControlsGallery(
    modifier: Modifier = Modifier,
    background: Color = Color.Black,
    themes: List<XrTheme> = listOf(XrThemes.Additive, XrThemes.Mrtk3Style),
) {
    Row(modifier.background(background).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
        themes.forEach { theme -> XrThemeProvider(theme) { StatesColumn() } }
    }
}

@Composable
private fun StatesColumn() {
    val theme = LocalXrTheme.current
    // Every state goes through the InteractionState overloads: a poke hovering at 60 % proximity, a pinch pressing.
    val poke = Interactor(InteractorKind.POKE, HandSide.RIGHT)
    val idle = InteractionState.IDLE
    val on = InteractionState(toggled = true)
    val near = PressVisual(PressPhase.NEAR, 0.6f).toInteractionState(poke)
    val pressed = PressVisual(PressPhase.PRESSED, 1f, 1f).toInteractionState(Interactor(InteractorKind.FAR_RAY, HandSide.RIGHT))
    val alerts = stringResource(R.string.ctl_alerts)
    val captions = stringResource(R.string.ctl_captions)
    val autoSave = stringResource(R.string.ctl_auto_save)
    val volume = stringResource(R.string.ctl_volume)
    Column(Modifier.width(600.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(theme.name, Modifier.xrScrim(theme.colors), style = XrType.Title, color = theme.colors.textHi)
        Caption(stringResource(R.string.ctl_states))

        Caption(stringResource(R.string.ctl_toggle_buttons))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val icon = Icons.Rounded.Notifications
            XrToggleButton(alerts, idle, {}, icon = icon)
            XrToggleButton(alerts, on, {}, icon = icon)
            XrToggleButton(alerts, near, {}, icon = icon)
            XrToggleButton(alerts, pressed.copy(toggled = true), {}, icon = icon)
            XrToggleButton(alerts, InteractionState(toggled = true, disabled = true), {}, icon = icon)
        }

        Caption(stringResource(R.string.ctl_checkboxes))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            XrCheckbox(captions, idle, {})
            XrCheckbox(captions, on, {})
            XrCheckbox(captions, near, {})
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            XrCheckbox(captions, pressed.copy(toggled = true), {})
            XrCheckbox(captions, InteractionState(toggled = true, disabled = true), {})
        }

        Caption(stringResource(R.string.ctl_switches))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            XrSwitch(autoSave, idle, {})
            XrSwitch(autoSave, on, {})
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            XrSwitch(autoSave, near.copy(toggled = true), {})
            XrSwitch(autoSave, InteractionState(disabled = true), {})
        }

        Caption(stringResource(R.string.ctl_sliders))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            XrSlider(volume, 0.3f, {}, idle, Modifier.width(280.dp))
            XrSlider(volume, 6f, {}, near, Modifier.width(280.dp), valueRange = 0f..10f, steps = 4, valueText = "6")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            XrSlider(volume, 0.8f, {}, pressed, Modifier.width(280.dp))
            XrSlider(volume, 0.5f, {}, InteractionState(disabled = true), Modifier.width(280.dp))
        }

        Caption(stringResource(R.string.ctl_list))
        val rooms = stringArrayResource(R.array.ctl_rooms).toList()
        XrList(Modifier.width(360.dp).height(240.dp)) {
            itemsIndexed(rooms) { i, name ->
                val state = (if (i == 2) near else idle).copy(toggled = i == 1, disabled = i == 3)
                XrListItem(name, state, {}, icon = Icons.Rounded.Place)
            }
        }

        Caption(stringResource(R.string.ctl_progress))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val download = stringResource(R.string.ctl_download)
            XrProgress(0f, download, Modifier.width(120.dp), showLabel = false)
            XrProgress(0.4f, download, Modifier.width(120.dp), showLabel = false)
            XrProgress(1f, download, Modifier.width(120.dp), showLabel = false)
            XrProgress(null, stringResource(R.string.ctl_sync), Modifier.width(120.dp), showLabel = false)
        }
    }
}

@Composable
private fun RoomList(rooms: List<String>, selected: Int, onSelect: (Int) -> Unit, state: LazyListState) {
    XrList(Modifier.width(320.dp).height(240.dp), state) {
        itemsIndexed(rooms) { i, name -> XrListItem(name, { onSelect(i) }, icon = Icons.Rounded.Place, selected = i == selected) }
    }
}

@Composable
private fun Caption(text: String) = LocalXrTheme.current.colors.let { c ->
    // Captions sit straight on the backdrop: the theme's scrim keeps them readable over a camera feed (Passthrough).
    Text(text, Modifier.xrScrim(c), style = XrType.Meta, color = c.meta)
}
