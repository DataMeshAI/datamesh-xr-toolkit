// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.datamesh.xr.toolkit.voice.PushToTalk
import com.datamesh.xr.toolkit.voice.SpeechEngine
import kotlinx.coroutines.flow.StateFlow

/**
 * Voice by push to talk: the recogniser listens only while the wearer holds "Hold to talk" ([HoldToTalkButton]), or
 * for one utterance from an accessibility action, and never restarts by itself ([PushToTalk]). The platform
 * recogniser on the glasses plays a short sound at every start and stop and hears one utterance per start, so a
 * switch that kept it listening beeped all the time and was deaf between attempts; with the button the wearer hears
 * one pair of sounds per utterance, when they mean to speak. The same button dictates into a voice field (the note):
 * hold, speak, let go. It does not listen while the app reads something back, and stops when the activity pauses.
 *
 * @property talk the recogniser's push to talk.
 * @property button what the button does: a press asks for the recording permission first when it is missing.
 */
class PumpTalk(val talk: PushToTalk, val button: TalkButton)

/**
 * What the "Hold to talk" button does: [onPress] on touch down, [onRelease] on touch up, [onTap] for one utterance
 * (TalkBack's double tap, a key).
 */
class TalkButton(val onPress: () -> Unit, val onRelease: () -> Unit, val onTap: () -> Unit) {
    companion object {
        /** A button that does nothing, for previews and tests. */
        val None = TalkButton({}, {}, {})
    }
}

/** [PumpTalk] for [engine], run for as long as it is in the composition; it does not listen while [speaking]. */
@Composable
fun rememberPumpTalk(engine: SpeechEngine, speaking: StateFlow<Boolean>? = null): PumpTalk {
    val context = LocalContext.current
    val talk = remember(engine, speaking) { PushToTalk(engine, speaking = speaking) }
    // The permission is asked on the first press; that press does not listen (the wearer presses again once granted).
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Log.i(PumpDevice.LogTag, "talk: recording permission ${if (granted) "granted" else "refused"}")
    }
    LaunchedEffect(talk) { talk.run() }
    // What the recogniser is doing, to logcat: on the glasses, read-only logcat is how presses are seen.
    LaunchedEffect(talk) {
        talk.status.collect {
            val why = talk.stoppedBy.value?.let { e -> " (stopped: $e)" } ?: ""
            Log.i(PumpDevice.LogTag, "talk: $it$why")
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, talk) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) talk.cancel() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return remember(talk) {
        PumpTalk(talk, TalkButton(
            onPress = { if (hasMicrophone(context)) talk.press() else microphone.launch(Manifest.permission.RECORD_AUDIO) },
            onRelease = { talk.release() },
            onTap = { if (hasMicrophone(context)) talk.tapToTalk() else microphone.launch(Manifest.permission.RECORD_AUDIO) },
        ))
    }
}

private fun hasMicrophone(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
