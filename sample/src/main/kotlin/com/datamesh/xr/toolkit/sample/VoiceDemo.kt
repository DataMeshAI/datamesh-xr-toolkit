// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import kotlinx.coroutines.delay

/**
 * Voice-first commands with no backend: the same [XrCommand] list feeds the dock, the hand menu and voice. Spoken
 * phrases come from the platform's [SpeechRecognizer] when the device has one; otherwise type the phrase. A phrase
 * runs the command whose label it matches and highlights that command ("heard") in every presenter.
 */
@Composable
fun VoiceDemo(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var heard by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var listening by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    val ran = stringResource(R.string.voice_ran)
    val commands = sampleCommands(heard = heard, onRun = { status = ran.format(it) })
    val latest by rememberUpdatedState(commands)
    val noMatch = stringResource(R.string.voice_no_match)
    val heardText = stringResource(R.string.voice_heard)

    fun handle(phrase: String) {
        val match = matchCommand(phrase, latest)
        if (match == null) { status = noMatch.format(phrase); return }
        heard = match.label
        status = heardText.format(phrase)
        match.onClick()
    }

    // Clear the "heard" highlight after a moment, as a recognizer-driven app would.
    LaunchedEffect(heard) { if (heard != null) { delay(1_500); heard = null } }

    val available = remember { SpeechRecognizer.isRecognitionAvailable(context) }
    val recognizer = remember { if (available) SpeechRecognizer.createSpeechRecognizer(context) else null }
    val onPhrase by rememberUpdatedState<(String) -> Unit>(::handle)
    DisposableEffect(recognizer) {
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                listening = false
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { onPhrase(it) }
            }
            override fun onError(error: Int) { listening = false }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        onDispose { recognizer?.destroy() }
    }
    fun listen() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        listening = true
        recognizer?.startListening(intent)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) listen() }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.voice_intro), style = XrType.Meta, color = XrThemes.Additive.colors.meta)
        if (available) {
            Button(enabled = !listening, onClick = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen()
                else permission.launch(Manifest.permission.RECORD_AUDIO)
            }) { Text(stringResource(if (listening) R.string.voice_listening else R.string.voice_listen)) }
        } else {
            Text(stringResource(R.string.voice_unavailable), style = XrType.Meta, color = XrThemes.Additive.colors.warn)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(typed, { typed = it }, label = { Text(stringResource(R.string.voice_type_hint)) }, singleLine = true,
                modifier = Modifier.weight(1f))
            Button(onClick = { handle(typed) }) { Text(stringResource(R.string.voice_run)) }
        }
        status?.let { Text(it, style = XrType.Body, color = XrThemes.Additive.colors.textHi) }
        // The dock is as wide as a 560 dp card: let it scroll on narrow phone screens.
        Row(Modifier.horizontalScroll(rememberScrollState())) { CommandDock(commands.take(CommandBar.Slots), CommandBar.CardWidth.dp) }
        XrThemeProvider(XrThemes.Mrtk3Style) { HandMenu(commands, emptyList()) }
    }
}

/** The command whose label matches [phrase]: an exact match (ignoring case and spaces) first, then one the phrase contains. */
internal fun matchCommand(phrase: String, commands: List<XrCommand>): XrCommand? {
    fun norm(s: String) = s.trim().lowercase().replace(Regex("\\s+"), " ")
    val p = norm(phrase)
    if (p.isEmpty()) return null
    val enabled = commands.filter { it.enabled }
    return enabled.firstOrNull { norm(it.label) == p } ?: enabled.firstOrNull { p.contains(norm(it.label)) }
}
