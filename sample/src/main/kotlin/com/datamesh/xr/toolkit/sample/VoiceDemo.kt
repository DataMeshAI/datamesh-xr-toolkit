// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.datamesh.xr.toolkit.commands.CommandBar
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.theme.XrThemeProvider
import com.datamesh.xr.toolkit.theme.XrThemes
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.CommandDock
import com.datamesh.xr.toolkit.ui.HandMenu
import com.datamesh.xr.toolkit.ui.XrSwitch
import com.datamesh.xr.toolkit.ui.audio.XrAudioFeedback
import com.datamesh.xr.toolkit.ui.audio.rememberXrSoundPlayer
import com.datamesh.xr.toolkit.ui.audio.toggleSound
import com.datamesh.xr.toolkit.voice.CommandMatcher
import com.datamesh.xr.toolkit.voice.SpeechAlternative
import com.datamesh.xr.toolkit.voice.SpeechResult
import com.datamesh.xr.toolkit.voice.SpeechState
import com.datamesh.xr.toolkit.voice.SystemSpeechEngine
import com.datamesh.xr.toolkit.voice.SystemTextToSpeech
import com.datamesh.xr.toolkit.voice.VoiceCommands

/**
 * Voice-first commands with no backend: the same [XrCommand] list feeds the dock, the hand menu and voice. Spoken
 * phrases come from the platform recognizer ([SystemSpeechEngine]) when the device has one; otherwise type the phrase.
 * [VoiceCommands] runs the command a phrase names ([sampleMatcher]) and highlights it ("heard") in every presenter, and
 * with "Speak confirmations" on, says that it ran ([SystemTextToSpeech]). The switches click with synthesised sounds.
 */
@Composable
fun VoiceDemo(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var status by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableStateOf("") }
    val engine = remember { SystemSpeechEngine(context) }
    // Spoken confirmations (platform text to speech) and interaction sounds, each behind a switch.
    var speak by remember { mutableStateOf(false) }
    var sounds by remember { mutableStateOf(true) }
    val tts = remember { SystemTextToSpeech(context) }
    val player = rememberXrSoundPlayer()
    val feedback = if (sounds) XrAudioFeedback() else XrAudioFeedback.Off
    val spokenFormat by rememberUpdatedState(stringResource(R.string.voice_spoken))
    val speakNow by rememberUpdatedState(speak)
    val voice = remember {
        VoiceCommands(engine, sampleMatcher, spoken = tts, confirmation = { if (speakNow) spokenFormat.format(it.label) else null })
    }
    DisposableEffect(engine) { onDispose { engine.close(); tts.close() } }
    val state by engine.state.collectAsState()
    val heard by voice.heard.collectAsState()

    val ran = stringResource(R.string.voice_ran)
    val commands = sampleCommands(heard = heard, onRun = { status = ran.format(it) })
    val latest by rememberUpdatedState(commands)
    val noMatch = stringResource(R.string.voice_no_match)
    // Final results run the command they name (its onRun sets the status line) and mark it heard for a moment.
    LaunchedEffect(voice) { voice.run(commands = { latest }, onUnmatched = { status = noMatch.format(it.text) }) }
    fun runTyped(text: String) {
        if (voice.handle(SpeechResult(listOf(SpeechAlternative(text)), isFinal = true), latest) == null) status = noMatch.format(text)
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) engine.start() }
    val listening = state == SpeechState.LISTENING

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.voice_intro), style = XrType.Meta, color = XrThemes.Additive.colors.meta)
        if (state != SpeechState.UNAVAILABLE) {
            Button(enabled = !listening, onClick = {
                // Recording permission is your app's job, not the engine's.
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) engine.start()
                else permission.launch(Manifest.permission.RECORD_AUDIO)
            }) { Text(stringResource(if (listening) R.string.voice_listening else R.string.voice_listen)) }
        } else {
            Text(stringResource(R.string.voice_unavailable), style = XrType.Meta, color = XrThemes.Additive.colors.warn)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(typed, { typed = it }, label = { Text(stringResource(R.string.voice_type_hint)) }, singleLine = true,
                modifier = Modifier.weight(1f))
            Button(onClick = { if (typed.isNotBlank()) runTyped(typed) }) {
                Text(stringResource(R.string.voice_run))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            XrSwitch(stringResource(R.string.voice_speak), speak, { speak = it; feedback.play(player, toggleSound(it)) })
            XrSwitch(stringResource(R.string.voice_sounds), sounds, { sounds = it; XrAudioFeedback().play(player, toggleSound(it)) })
        }
        status?.let { Text(it, style = XrType.Body, color = XrThemes.Additive.colors.textHi) }
        // The dock is as wide as a 560 dp card: let it scroll on narrow phone screens.
        Row(Modifier.horizontalScroll(rememberScrollState())) { CommandDock(commands.take(CommandBar.Slots), CommandBar.CardWidth.dp) }
        XrThemeProvider(XrThemes.Mrtk3Style) { HandMenu(commands, emptyList()) }
    }
}

/**
 * The sample's matcher: labels, plus a few extra phrases (aliases) keyed by the English labels. Apps with
 * translated labels key aliases per locale in the same way.
 */
internal val sampleMatcher: CommandMatcher = CommandMatcher(
    mapOf("Confirm" to listOf("ok", "yes"), "Back" to listOf("go back", "close")),
)
