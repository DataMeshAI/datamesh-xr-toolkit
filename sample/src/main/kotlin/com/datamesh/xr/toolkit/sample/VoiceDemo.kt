// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.Manifest
import android.content.Context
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import com.datamesh.xr.toolkit.voice.PushToTalk
import com.datamesh.xr.toolkit.voice.PushToTalkStatus
import com.datamesh.xr.toolkit.voice.ReadBackGate
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.voice.SpeechAlternative
import com.datamesh.xr.toolkit.voice.SpeechEngine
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
 *
 * The recognizer listens only while "Hold to talk" is held ([HoldToTalkButton], [PushToTalk]): the platform recognizer
 * hears one utterance per start and plays a sound at every start and stop, so push to talk gives one pair of sounds
 * per utterance, when the user means to speak. It does not listen while a confirmation is spoken.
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
    // What the microphone hears while a confirmation is spoken is the app's own voice: dropped.
    val gated = remember { ReadBackGate(engine, tts.speaking) }
    val voice = remember {
        VoiceCommands(gated, sampleMatcher, spoken = tts, confirmation = { if (speakNow) spokenFormat.format(it.label) else null })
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

    val talk = rememberTalk(engine, tts.speaking)
    val talking by talk.status.collectAsState()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.voice_intro), style = XrType.Meta, color = XrThemes.Additive.colors.meta)
        if (state != SpeechState.UNAVAILABLE) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                // Recording permission is your app's job, not the engine's: the first press asks for it.
                HoldToTalkButton(stringResource(R.string.voice_listen), talking, talk) {
                    hasMicrophone(context).also { if (!it) permission.launch(Manifest.permission.RECORD_AUDIO) }
                }
            }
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
 * Push to talk on [engine] for as long as this is composed: [PushToTalk.run] on the main thread, cancelled when the
 * activity pauses, and waiting for [speaking] (the app's spoken confirmations). The Voice and Own controls tabs use it.
 */
@Composable
internal fun rememberTalk(engine: SpeechEngine, speaking: StateFlow<Boolean>? = null): PushToTalk {
    val talk = remember(engine, speaking) { PushToTalk(engine, speaking = speaking) }
    LaunchedEffect(talk) { talk.run() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, talk) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) talk.cancel() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return talk
}

/**
 * "Hold to talk", [label]: [talk] listens while it is held (a pinch held with the system's pointer, or a touch) and
 * stops a moment after it is let go; TalkBack's double tap listens for one utterance. [allowed] is asked first on each
 * press (the recording permission). At least 48 dp high; "Listening" while it listens.
 */
@Composable
internal fun HoldToTalkButton(label: String, status: PushToTalkStatus, talk: PushToTalk, allowed: () -> Boolean) {
    val colors = LocalXrTheme.current.colors
    val active = status != PushToTalkStatus.IDLE
    val latestAllowed by rememberUpdatedState(allowed)
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 132.dp)
            .background(if (active) colors.pressedFill else colors.tonalFill, RoundedCornerShape(24.dp))
            .border(if (active) 2.dp else 1.dp, if (active) colors.accent else colors.edge, RoundedCornerShape(24.dp))
            .pointerInput(talk) {
                detectTapGestures(onPress = {
                    if (!latestAllowed()) return@detectTapGestures
                    talk.press()
                    tryAwaitRelease()
                    talk.release()
                })
            }
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick(label = "Talk once") { if (latestAllowed()) talk.tapToTalk(); true }
            }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (active) stringResource(R.string.voice_listening) else label, style = XrType.Meta,
            color = if (active) colors.textHi else colors.text, maxLines = 1)
    }
}

internal fun hasMicrophone(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/**
 * The sample's matcher: labels, plus a few extra phrases (aliases) keyed by the English labels. Apps with
 * translated labels key aliases per locale in the same way.
 */
internal val sampleMatcher: CommandMatcher = CommandMatcher(
    mapOf("Confirm" to listOf("ok", "yes"), "Back" to listOf("go back", "close")),
)
