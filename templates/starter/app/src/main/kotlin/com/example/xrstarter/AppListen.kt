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
import com.datamesh.xr.toolkit.voice.ContinuousListening
import com.datamesh.xr.toolkit.voice.SpeechEngine

/**
 * The Listen switch. It shows what the wearer chose ([ContinuousListening.on]), not what the recognizer is doing at
 * the moment: the platform recognizer hears one utterance at a time, and [ContinuousListening] starts it again after
 * each one while the switch is on. It listens only while the activity is resumed.
 *
 * The choice is kept across launches ([ListenChoice]). It is off at first launch, since the microphone is opt-in, and
 * turned back off when the recording permission is refused or missing.
 *
 * @property listening the wearer's choice and the recognizer kept listening.
 * @property onListen for the switch: turning it on asks for the recording permission first if needed.
 */
class AppListen(val listening: ContinuousListening, val onListen: (Boolean) -> Unit)

/** [AppListen] for [engine], restored from [ListenChoice] and run for as long as it is in the composition. */
@Composable
fun rememberAppListen(engine: SpeechEngine): AppListen {
    val context = LocalContext.current
    val choice = remember { ListenChoice(context) }
    val listening = remember(engine) { ContinuousListening(engine) }
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        listening.setOn(granted)
    }
    LaunchedEffect(listening) {
        // Switched on last time and still allowed: on again, without asking at launch. Then every change is saved,
        // including listening turning itself off without the permission.
        if (choice.on && hasMicrophone(context)) listening.setOn(true)
        listening.on.collect { choice.on = it }
    }
    LaunchedEffect(listening) { listening.run() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, listening) {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) listening.pause()
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> listening.pause()
                Lifecycle.Event.ON_RESUME -> listening.resume()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return remember(listening) {
        AppListen(listening) { on ->
            when {
                !on -> listening.setOn(false)
                hasMicrophone(context) -> listening.setOn(true)
                else -> microphone.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
}

/** The wearer's Listen choice, kept in the app's shared preferences. Off until the wearer turns it on. */
class ListenChoice(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)

    /** Whether the wearer left Listen on. */
    var on: Boolean
        get() = prefs.getBoolean(Key, false)
        set(value) = prefs.edit().putBoolean(Key, value).apply()

    private companion object {
        const val PrefsName = "listen"
        const val Key = "on"
    }
}

private fun hasMicrophone(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
