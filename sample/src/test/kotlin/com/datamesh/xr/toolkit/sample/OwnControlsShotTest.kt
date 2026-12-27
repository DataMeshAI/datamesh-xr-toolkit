// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.interaction.InteractorKind
import com.datamesh.xr.toolkit.voice.SpeechAlternative
import com.datamesh.xr.toolkit.voice.SpeechEngine
import com.datamesh.xr.toolkit.voice.SpeechError
import com.datamesh.xr.toolkit.voice.SpeechResult
import com.datamesh.xr.toolkit.voice.SpeechState
import com.datamesh.xr.toolkit.voice.VoiceCommands
import com.datamesh.xr.toolkit.voice.reportHeardTo
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Own controls demo: its scripted loop over the registry, and screenshots at two moments of it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h900dp-hdpi")
class OwnControlsShotTest {
    @get:Rule val activities = ShotActivities()
    private val dir = File(System.getProperty("screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @Test fun theLoopPokesHoversPinchesAndSpeaks() {
        val s = OwnControlsScript()
        val r = s.registry
        s.advanceTo(800)
        assertTrue(r.state(OwnControls.Desk).hoveredBy(InteractorKind.POKE))
        assertTrue(r.state(OwnControls.Desk).pressed)
        s.advanceTo(1_700)
        assertTrue("the poke toggled the desk lamp on", r.state(OwnControls.Desk).toggled)
        assertFalse(r.state(OwnControls.Desk).hovered)
        s.advanceTo(2_800)
        assertTrue(r.state(OwnControls.Hall).selectedBy(InteractorKind.FAR_RAY))
        s.advanceTo(3_200)
        assertFalse("the pinch toggled the hall lamp off", r.state(OwnControls.Hall).toggled)
        s.advanceTo(4_000)
        assertEquals("the disabled porch lamp ignores the ray", setOf<Any>(), r.state(OwnControls.Porch).hoveredBy)
        assertTrue(r.state(OwnControls.Porch).disabled)
        s.advanceTo(5_000)
        assertTrue(r.state(OwnControls.AllOff).heard)
        s.advanceTo(5_500)
        assertFalse(r.state(OwnControls.AllOff).heard)
        assertFalse("all off", r.state(OwnControls.Desk).toggled || r.state(OwnControls.Hall).toggled)
        s.advanceTo(OwnControls.LoopMs + 1_700)
        assertTrue("the loop repeats", r.state(OwnControls.Desk).toggled)
    }

    @Test fun aTypedControlNameLightsItsHeardStateThroughTheRegistry() = runBlocking {
        val s = OwnControlsScript()
        val label = { key: String -> key.replaceFirstChar { it.uppercase() } }
        val voice = VoiceCommands(NoSpeech)
        val reporting = launch(Dispatchers.Unconfined) { voice.reportHeardTo(s.registry) { s.keyOf(it, label) } }
        voice.handle(SpeechResult(listOf(SpeechAlternative("desk")), isFinal = true), s.voiceCommands(label))
        assertTrue(s.registry.state(OwnControls.Desk).heard)
        assertTrue("the command ran", s.registry.state(OwnControls.Desk).toggled)
        assertEquals(null, voice.handle(SpeechResult(listOf(SpeechAlternative("porch")), isFinal = true), s.voiceCommands(label)))
        assertFalse("disabled", s.registry.state(OwnControls.Porch).heard)
        reporting.cancelAndJoin()
        assertFalse("cleared when reporting stops", s.registry.state(OwnControls.Desk).heard)
    }

    /** A speech engine that never hears anything: the test types its phrases. */
    private object NoSpeech : SpeechEngine {
        override val state: StateFlow<SpeechState> = MutableStateFlow(SpeechState.UNAVAILABLE)
        override val error: SpeechError? = null
        override val results: Flow<SpeechResult> = emptyFlow()
        override fun start() = Unit
        override fun stop() = Unit
        override fun close() = Unit
    }

    @Test fun pokeMoment() = shoot("own-controls-poke.png", 800)

    @Test fun pinchMoment() = shoot("own-controls-pinch.png", 2_800)

    private fun shoot(name: String, atMs: Long) {
        val activity = activities.launch()
        activity.setContent { OwnControlsDemo(Modifier.size(800.dp, 900.dp), atMs = atMs) }
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = activity.findViewById(android.R.id.content)
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bmp))
        assertTrue("rendered nothing", bmp.width > 600 && bmp.height > 600)
        File(dir, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
