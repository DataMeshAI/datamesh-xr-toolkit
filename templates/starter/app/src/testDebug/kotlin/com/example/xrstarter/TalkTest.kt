// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.xrstarter

import android.Manifest
import android.os.Looper
import java.time.Duration
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.datamesh.xr.toolkit.voice.PushToTalkStatus
import com.datamesh.xr.toolkit.voice.SpeechAlternative
import com.datamesh.xr.toolkit.voice.SpeechEngine
import com.datamesh.xr.toolkit.voice.SpeechError
import com.datamesh.xr.toolkit.voice.SpeechResult
import com.datamesh.xr.toolkit.voice.SpeechState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/**
 * "Hold to talk" ([rememberAppTalk]): the one-shot recognizer listens while the button is held and stops a moment
 * after it is let go, never starts again by itself, stops when the app is paused, and without the recording permission
 * a press asks for it instead of listening.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TalkTest {
    private val app = RuntimeEnvironment.getApplication()

    // One test method: Compose's main dispatcher, which runs the effects here, outlives Robolectric's per-test reset of
    // the main looper, so only the first test of the class would see its effects run. Each scenario starts with a
    // fresh activity.
    @Test fun theRecognizerListensOnlyWhileHeld() {
        for (scenario in listOf(::nothingListensUntilPressed, ::holdListensAndReleaseStops, ::pausingStops,
            ::withoutThePermissionAPressDoesNotListen, ::aRecognizerWithoutThePermissionEndsThePress)) scenario()
    }

    private fun nothingListensUntilPressed() {
        microphone(granted = true)
        val engine = OneShotSpeech()
        val (controller, _) = launch(engine)
        repeat(10) { idle() }
        assertEquals(0, engine.starts)
        controller.pause().stop().destroy()
    }

    private fun holdListensAndReleaseStops() {
        microphone(granted = true)
        val engine = OneShotSpeech()
        val (controller, talk) = launch(engine)
        talk.button.onPress()
        waitFor("listening") { engine.state.value == SpeechState.LISTENING }
        assertEquals(PushToTalkStatus.LISTENING, talk.talk.status.value)
        talk.button.onRelease()
        waitFor("stopped after the grace") { engine.state.value != SpeechState.LISTENING && talk.talk.status.value == PushToTalkStatus.IDLE }
        repeat(20) { idle() }
        assertEquals("one start per press: no restart", 1, engine.starts)
        controller.pause().stop().destroy()
    }

    private fun pausingStops() {
        microphone(granted = true)
        val engine = OneShotSpeech()
        val (controller, talk) = launch(engine)
        talk.button.onPress()
        waitFor("listening") { engine.state.value == SpeechState.LISTENING }
        controller.pause()
        waitFor("stopped on pause") { engine.state.value != SpeechState.LISTENING }
        controller.stop().destroy()
    }

    private fun withoutThePermissionAPressDoesNotListen() {
        microphone(granted = false)
        val engine = OneShotSpeech()
        val (controller, talk) = launch(engine)
        talk.button.onPress()
        talk.button.onRelease()
        repeat(10) { idle() }
        assertEquals(0, engine.starts)
        controller.pause().stop().destroy()
    }

    private fun aRecognizerWithoutThePermissionEndsThePress() {
        microphone(granted = true)
        val engine = OneShotSpeech().apply { failOnStart = SpeechError.NO_PERMISSION }
        val (controller, talk) = launch(engine)
        talk.button.onPress()
        waitFor("ended") { talk.talk.stoppedBy.value == SpeechError.NO_PERMISSION }
        assertEquals(PushToTalkStatus.IDLE, talk.talk.status.value)
        repeat(10) { idle() }
        assertEquals("no retry loop", 1, engine.starts)
        controller.pause().stop().destroy()
    }

    private fun launch(engine: SpeechEngine): Pair<ActivityController<ComponentActivity>, AppTalk> {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).create()
        var talk: AppTalk? = null
        controller.get().setContent { talk = rememberAppTalk(engine) }
        controller.start().resume().visible()
        idle()
        return controller to checkNotNull(talk)
    }

    private fun microphone(granted: Boolean) {
        if (granted) shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        else shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
    }

    /** Lets Compose draw a few frames (the looper's clock drives the frames) and run its effects. */
    private fun idle() = repeat(5) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20)) }

    /** Runs the main looper until [done]; the grace after a release is a real-time delay. */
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
