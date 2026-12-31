// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import com.datamesh.xr.toolkit.entity.FixedPoseLocator
import com.datamesh.xr.toolkit.kit.industrial.IndustrialCutawayController
import com.datamesh.xr.toolkit.kit.industrial.IndustrialKit
import com.datamesh.xr.toolkit.kit.industrial.MutableIndustrialTrendData
import com.datamesh.xr.toolkit.kit.industrial.industrialHighlights
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.render.MutableXrUiData
import com.datamesh.xr.toolkit.render.XrActionCall
import com.datamesh.xr.toolkit.render.XrUiHost
import com.datamesh.xr.toolkit.render.XrUiPreDisplayCheck
import com.datamesh.xr.toolkit.render.XrUiRejection
import com.datamesh.xr.toolkit.render.XrUiVoiceConfirm
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.voice.NoSpokenFeedback
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The app with the industrial kit, on the JVM: the decisions of its 3D content (what `IndustrialScene` and
 * [PumpScene] draw: one highlight on the sensor, pump B's cutaway while the sensor view is shown) and the record, from
 * dictation to the held submit. The SceneCore side (panels, the model swap) needs the emulator or a device.
 */
class PumpKitTest {
    private val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
    private val trends = MutableIndustrialTrendData()
    private val data = MutableXrUiData().also { FakeDataSource().update(it, 0L, trends) }
    private val cutaways = PumpCutaways()
    private val calls = mutableListOf<XrActionCall>()
    private val submitted = mutableListOf<Map<String, String>>()
    private val rejected = mutableListOf<XrUiRejection>()
    private val actions = PumpActions.registry(onInvoke = { calls += it }, submit = { submitted += it })
    private val host = XrUiHost(
        actions, data, CoroutineScope(Dispatchers.Unconfined), limits, check = XrUiPreDisplayCheck(audit = true, lightFills = false),
        onRejected = { rejected += it }, worker = Dispatchers.Unconfined,
        kits = listOf(IndustrialKit(trends = trends, cutaways = cutaways, voice = NoSpokenFeedback)),
    )

    private fun show(view: String) = runBlocking {
        host.submit(File("src/main/assets/$view").readText()).join()
        assertTrue("$view refused: $rejected", rejected.isEmpty())
        assertNotNull(view, host.doc)
    }

    /** The pumps placed from an eye at the origin, as [PumpScene] puts them in the locator. */
    private val eye = Pose3(Vec3(0f, 1.6f, 0f))
    private val locator = FixedPoseLocator().apply {
        val poses = PumpLayout.poses(eye)
        for ((i, pump) in Pump.entries.withIndex()) set(pump.id, PumpLayout.fix(poses[i], 0L))
        set(PumpLayout.SensorEntity, PumpLayout.sensorFix(poses[1], 0L))
    }

    @Test fun everyViewIsShownWithTheKit() {
        for (view in PumpViews.all) show(view)
        show(PumpViews.Details)
        assertTrue("the trend is the kit's", host.kitBindings.any { it.node.type == IndustrialKit.TREND })
    }

    @Test fun theSensorGetsOneHighlightTheKitsFocus() {
        show(PumpViews.Sensor)
        // The kit draws one highlight, the cutaway's focus on the sensor, dashed: its fix is approximate.
        val draws = industrialHighlights(host, eye.position) { a -> locator.fix(a.entityId).takeIf { it.found } }
        val d = draws.single().second
        assertEquals(HighlightStyle.GLOW, d.highlight.style)
        assertTrue("approximate: dashed and captioned", d.highlight.dashed && d.highlight.captioned)
        // The app skips the anchor's own glow there, so the sensor has one overlay, not two.
        assertEquals(setOf("a2"), kitHighlightedAnchors(host.sceneContent))
        assertEquals(mapOf(Pump.B.id to HighlightStyle.NONE), appHighlights(host.doc, host.sceneContent))
        // Without the kit's 3D content (a host without the kit) the app draws the anchor's glow itself.
        assertEquals(HighlightStyle.GLOW, appHighlights(host.doc, emptyList())[PumpLayout.SensorEntity])
    }

    @Test fun theOverviewOutlinesPumpB() {
        show(PumpViews.Overview)
        assertTrue(host.sceneContent.isEmpty())
        assertEquals(mapOf(Pump.B.id to HighlightStyle.OUTLINE), appHighlights(host.doc, host.sceneContent))
    }

    @Test fun pumpBsCutawayIsShownWithTheSensorViewOnly() {
        val controller = IndustrialCutawayController(cutaways)
        show(PumpViews.Overview)
        controller.update(host.sceneContent)
        assertTrue(cutaways.showing.isEmpty())
        show(PumpViews.Sensor)
        controller.update(host.sceneContent)
        assertEquals(setOf(Pump.B.id), cutaways.showing)
        show(PumpViews.Overview)
        controller.update(host.sceneContent)
        assertTrue("the whole pump again", cutaways.showing.isEmpty())
        assertTrue(cutaways.has(Pump.B.id))
        assertFalse(cutaways.has(Pump.A.id))
    }

    @Test fun aRecordIsDictatedConfirmedAndSubmittedOnlyOnceHeld() {
        // The note: dictated, read back, confirmed by "Done" said on its own.
        show(PumpViews.Note)
        assertTrue(host.onUnmatchedSpeech("bearing noise on the motor side"))
        assertTrue("not before it is confirmed", host.fields.isEmpty())
        assertTrue(host.onUnmatchedSpeech("Done"))
        assertEquals("bearing noise on the motor side", host.fields[PumpActions.Observation])
        // The view's own button is "Save note", not a second "Done".
        assertTrue(host.voiceCommands.any { it.label == "Save note" })
        host.voiceCommands.first { it.label == "Save note" }.onClick()
        // The reading, digit by digit.
        show(PumpViews.Record)
        assertTrue(host.onUnmatchedSpeech("eight six point four"))
        repeat(3) { host.onUnmatchedSpeech("Correct") }
        assertEquals("86.4", host.fields[PumpActions.GaugeReading])
        // Submit is held: its phrase only arms it, and nothing runs without the second step.
        host.voiceConfirm = XrUiVoiceConfirm(listOf("Confirm"), prompt = { "Say Confirm to $it" })
        host.voiceCommands.first { it.label == "Submit" }.onClick()
        assertTrue(submitted.isEmpty())
        assertTrue(host.onUnmatchedSpeech("Confirm"))
        assertEquals(listOf(mapOf("observation" to "bearing noise on the motor side", "gaugeReading" to "86.4")), submitted)
        assertTrue(PumpActions.submittable(submitted.single()))
    }

    @Test fun anEmptyRecordIsRefused() {
        show(PumpViews.Record)
        host.voiceConfirm = XrUiVoiceConfirm(listOf("Confirm"), prompt = { "Say Confirm to $it" })
        host.voiceCommands.first { it.label == "Submit" }.onClick()
        assertTrue(host.onUnmatchedSpeech("Confirm"))
        val fields = submitted.single()
        assertFalse(PumpActions.submittable(fields))
        assertTrue(PumpActions.submitMessage(fields).startsWith("Not submitted"))
    }

    @Test fun theSwapButtonAlternatesTheOverviewAndTheDetails() {
        assertEquals(PumpViews.Details, PumpViews.swapTarget(PumpViews.Overview))
        assertEquals(PumpViews.Overview, PumpViews.swapTarget(PumpViews.Details))
        assertEquals(PumpViews.Overview, PumpViews.swapTarget(PumpViews.Record))
    }

    /**
     * The adb hooks (typed speech, the delayed view swap, the rule profile switch) are in the debug source set only: a
     * release build has none of them.
     */
    @Test fun adbHooksAreDebugOnly() {
        val release = listOf("DebugSpeech.kt", "DebugHooks.kt").joinToString("\n") { File("src/release/kotlin/com/example/pumpalarm/$it").readText() }
        for (word in listOf("BroadcastReceiver", "registerReceiver", "IntentFilter", "SAY", "SWAP_LATER", "RULE_PROFILE", "MutableSharedFlow")) {
            assertFalse("release has $word", release.contains(word))
        }
        val main = File("src/main").walkTopDown().filter { it.isFile && it.extension in setOf("kt", "xml") }.map { it.readText() }.toList()
        assertTrue("main registers no receiver", main.none { it.contains("registerReceiver") || it.contains("<receiver") })
        assertTrue(File("src/debug/kotlin/com/example/pumpalarm/DebugSpeech.kt").readText().contains("registerReceiver"))
        val hooks = File("src/debug/kotlin/com/example/pumpalarm/DebugHooks.kt").readText()
        for (word in listOf("registerReceiver", "com.example.pumpalarm.SWAP_LATER", "com.example.pumpalarm.RULE_PROFILE")) {
            assertTrue("debug hooks lack $word", hooks.contains(word))
        }
    }

    /** The rule profile hook: a named profile, the other one when none is named, nothing for an unknown name. */
    @Test fun ruleProfileHook() {
        val glasses = RuleProfiles.IndustrialGlasses
        val vr = RuleProfiles.ImmersiveVR
        assertEquals(vr, ruleProfileFor("ImmersiveVR", glasses))
        assertEquals(vr, ruleProfileFor("immersivevr", vr))
        assertEquals(glasses, ruleProfileFor("IndustrialGlasses", vr))
        assertEquals(vr, ruleProfileFor(null, glasses))
        assertEquals(glasses, ruleProfileFor(null, vr))
        assertEquals(null, ruleProfileFor("Phone", glasses))
    }
}
