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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.input.PinchRecognizer
import com.datamesh.xr.toolkit.input.FourFingerPalmUpRecognizer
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
class PumpTalk(val talk: PushToTalk, val button: TalkButton, val hasMicrophone: () -> Boolean)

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
        PumpTalk(talk, hasMicrophone = { hasMicrophone(context) }, button = TalkButton(
            onPress = { if (hasMicrophone(context)) talk.press() else microphone.launch(Manifest.permission.RECORD_AUDIO) },
            onRelease = { talk.release() },
            onTap = { if (hasMicrophone(context)) talk.tapToTalk() else microphone.launch(Manifest.permission.RECORD_AUDIO) },
        ))
    }
}

private fun hasMicrophone(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/**
 * Four fingers forward, palm up, as "Hold to talk" without a button: index to little roughly extended and together, the
 * palm facing up, the fingers pointing forward with the hand out in front, the thumb as it likes
 * (`FourFingerPalmUpRecognizer`). It presses [talk] when it starts (about 200 ms after the pose is made) and releases it
 * when it ends (300 ms after the pose is lost). It never starts while a hand pinches (a press or hold on a panel with the
 * system's pointer, or the system's palm-up-then-pinch), nor without the recording permission ([allowed]). The app has no
 * palm-up hand menu, so nothing else reads a palm turned up here; in the same poses the toolkit's palm-up recogniser
 * would often fire too, so in an app with a hand menu one of the two must give way (docs/commands.md).
 */
@Composable
fun PumpTalkGesture(hands: HandSource?, talk: PushToTalk, allowed: () -> Boolean) {
    val latestAllowed by rememberUpdatedState(allowed)
    LaunchedEffect(hands, talk) {
        val source = hands ?: return@LaunchedEffect
        val gesture = FourFingerPalmUpRecognizer()
        val pinchLeft = PinchRecognizer()
        val pinchRight = PinchRecognizer()
        var on = false
        source.frames.collect { f ->
            val left = pinchLeft.update(f.left)
            val right = pinchRight.update(f.right)
            val now = gesture.update(f, blocked = left || right)
            if (now && !on) {
                if (latestAllowed()) {
                    Log.i(PumpDevice.LogTag, "talk: four-finger palm-up on (${gesture.side})")
                    talk.press()
                } else {
                    Log.i(PumpDevice.LogTag, "talk: four-finger palm-up, but no recording permission: press Hold to talk once")
                }
            } else if (!now && on) {
                Log.i(PumpDevice.LogTag, "talk: four-finger palm-up off")
                talk.release()
            }
            on = now
        }
    }
}
