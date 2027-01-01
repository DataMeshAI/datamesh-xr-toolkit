// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.xrstarter

import android.Manifest
import android.os.Looper
import java.time.Duration
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.datamesh.xr.toolkit.voice.SpeechAlternative
import com.datamesh.xr.toolkit.voice.SpeechEngine
import com.datamesh.xr.toolkit.voice.SpeechError
import com.datamesh.xr.toolkit.voice.SpeechResult
import com.datamesh.xr.toolkit.voice.SpeechState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/**
 * The Listen switch ([rememberAppListen]) is the wearer's choice, not the recognizer's moment-to-moment state: it
 * stays on after an utterance while the one-shot recognizer is started again, listens only while the app is in front,
 * is off at first launch, is remembered, and turns itself off without the recording permission.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ListenTest {
    private val app = RuntimeEnvironment.getApplication()

    // One test method: Compose's main dispatcher, which runs the effects here, outlives Robolectric's per-test reset of
    // the main looper, so only the first test of the class would see its effects run. Each scenario starts with
    // Listen never chosen and a fresh activity.
    @Test fun theSwitchIsTheWearersChoice() {
        for (scenario in listOf(
            ::offAtFirstLaunch, ::staysOnAfterAnUtteranceAndListensAgain, ::listensOnlyWhileInFront,
            ::theChoiceIsRestoredAtTheNextLaunch, ::withoutThePermissionItTurnsBackOff,
            ::aRecognizerWithoutThePermissionTurnsItOff,
        )) {
            app.getSharedPreferences("listen", android.content.Context.MODE_PRIVATE).edit().clear().commit()
            scenario()
        }
    }

    private fun offAtFirstLaunch() {
        microphone(granted = true)
        val (controller, listen) = launch(OneShotSpeech())
        assertFalse(listen.listening.on.value)
        assertFalse(ListenChoice(app).on)
        controller.pause().stop().destroy()
    }

    private fun staysOnAfterAnUtteranceAndListensAgain() {
        microphone(granted = true)
        val engine = OneShotSpeech()
        val (controller, listen) = launch(engine)
        listen.onListen(true)
        waitFor("the first start") { engine.starts == 1 }

        engine.hear("next")
        assertTrue("the switch stays on after the utterance", listen.listening.on.value)
        waitFor("a restart after the utterance") { engine.starts == 2 }
        assertTrue(listen.listening.on.value)
        assertTrue("the choice is kept", ListenChoice(app).on)
        controller.pause().stop().destroy()
    }

    private fun listensOnlyWhileInFront() {
        microphone(granted = true)
        val engine = OneShotSpeech()
        val (controller, listen) = launch(engine)
        listen.onListen(true)
        waitFor("listening") { engine.state.value == SpeechState.LISTENING }

        controller.pause()
        waitFor("stopped on pause") { engine.state.value != SpeechState.LISTENING }
        assertTrue("paused, the choice stays on", listen.listening.on.value)
        controller.resume()
        waitFor("listening again on resume") { engine.state.value == SpeechState.LISTENING }
        controller.pause().stop().destroy()
    }

    private fun theChoiceIsRestoredAtTheNextLaunch() {
        microphone(granted = true)
        ListenChoice(app).on = true
        val engine = OneShotSpeech()
        val (controller, listen) = launch(engine)
        assertTrue(listen.listening.on.value)
        waitFor("listening at launch") { engine.starts == 1 }
        controller.pause().stop().destroy()
    }

    private fun withoutThePermissionItTurnsBackOff() {
        // Left on last time, but the permission was taken away since: off, and saved off.
        microphone(granted = false)
        ListenChoice(app).on = true
        val engine = OneShotSpeech()
        val (controller, listen) = launch(engine)
        assertFalse(listen.listening.on.value)
        assertFalse(ListenChoice(app).on)
        assertEquals(0, engine.starts)
        controller.pause().stop().destroy()
    }

    private fun aRecognizerWithoutThePermissionTurnsItOff() {
        microphone(granted = true)
        val engine = OneShotSpeech().apply { failOnStart = SpeechError.NO_PERMISSION }
        val (controller, listen) = launch(engine)
        listen.onListen(true)
        waitFor("turned off") { !listen.listening.on.value }
        assertEquals(SpeechError.NO_PERMISSION, listen.listening.stoppedBy.value)
        assertFalse(ListenChoice(app).on)
        controller.pause().stop().destroy()
    }

    private fun launch(engine: SpeechEngine): Pair<ActivityController<ComponentActivity>, AppListen> {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).create()
        var listen: AppListen? = null
        controller.get().setContent { listen = rememberAppListen(engine) }
        controller.start().resume().visible()
        idle()
        return controller to checkNotNull(listen)
    }

    private fun microphone(granted: Boolean) {
        if (granted) shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        else shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
    }

    /** Lets Compose draw a few frames (the looper's clock drives the frames) and run its effects. */
    private fun idle() = repeat(5) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)) }

    /** Runs the main looper until [done]; the restart gaps are real-time delays. */
    private fun waitFor(what: String, done: () -> Boolean) {
        val until = System.currentTimeMillis() + 5_000
        while (true) {
            idle()
            if (done()) return
            check(System.currentTimeMillis() < until) { "timed out waiting for $what" }
            Thread.sleep(20)
        }
    }

    /** Like the platform recognizer: one utterance per [start], then back to [SpeechState.IDLE]. */
    private class OneShotSpeech : SpeechEngine {
        override val state = MutableStateFlow(SpeechState.IDLE)
        override var error: SpeechError? = null
        override val results = MutableSharedFlow<SpeechResult>(extraBufferCapacity = 8)
        var starts = 0
        var failOnStart: SpeechError? = null

        override fun start() {
            if (state.value == SpeechState.LISTENING) return
            starts++
            error = null
            state.value = SpeechState.LISTENING
            failOnStart?.let { error = it; state.value = SpeechState.ERROR }
        }

        override fun stop() {
            if (state.value == SpeechState.LISTENING) state.value = SpeechState.IDLE
        }

        override fun close() {}

        fun hear(text: String) {
            results.tryEmit(SpeechResult(listOf(SpeechAlternative(text)), isFinal = true))
            state.value = SpeechState.IDLE
        }
    }
}
