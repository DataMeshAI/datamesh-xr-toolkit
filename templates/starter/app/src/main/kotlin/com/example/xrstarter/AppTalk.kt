// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.xrstarter

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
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

/**
 * Voice by push to talk: the recognizer listens only while the wearer holds "Hold to talk" ([HoldToTalkButton]), or
 * for one utterance from TalkBack's double tap, and never starts again by itself ([PushToTalk]). On Android XR the
 * platform recognizer hears one utterance per start and its service plays a sound at every start and stop, so a
 * switch that kept it listening would beep every few seconds; with the button the wearer hears one pair of sounds
 * per utterance, when they mean to speak. It stops when the activity pauses.
 *
 * @property talk the recognizer's push to talk (`talk.status` for the button's look).
 * @property button what the button does: a press asks for the recording permission first when it is missing.
 */
class AppTalk(val talk: PushToTalk, val button: TalkButton)

/**
 * What the "Hold to talk" button does: [onPress] on touch down, [onRelease] on touch up, [onTap] for one utterance
 * (TalkBack's double tap, a key).
 */
class TalkButton(val onPress: () -> Unit, val onRelease: () -> Unit, val onTap: () -> Unit) {
    companion object {
        /** A button that does nothing, for previews and screenshot tests. */
        val None = TalkButton({}, {}, {})
    }
}

/** [AppTalk] for [engine], run for as long as it is in the composition. */
@Composable
fun rememberAppTalk(engine: SpeechEngine): AppTalk {
    val context = LocalContext.current
    val talk = remember(engine) { PushToTalk(engine) }
    // The permission is asked on the first press; that press does not listen (the wearer presses again once granted).
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(talk) { talk.run() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, talk) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) talk.cancel() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return remember(talk) {
        AppTalk(talk, TalkButton(
            onPress = { if (hasMicrophone(context)) talk.press() else microphone.launch(Manifest.permission.RECORD_AUDIO) },
            onRelease = { talk.release() },
            onTap = { if (hasMicrophone(context)) talk.tapToTalk() else microphone.launch(Manifest.permission.RECORD_AUDIO) },
        ))
    }
}

private fun hasMicrophone(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
