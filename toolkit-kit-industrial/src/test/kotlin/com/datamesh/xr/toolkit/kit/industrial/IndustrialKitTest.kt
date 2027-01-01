// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.industrial

import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.render.XrActionCall
import com.datamesh.xr.toolkit.render.XrUiHost
import com.datamesh.xr.toolkit.render.XrUiPreDisplayCheck
import com.datamesh.xr.toolkit.render.XrUiRejection
import com.datamesh.xr.toolkit.render.XrUiVoiceConfirm
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.LimitsResult
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiButton
import com.datamesh.xr.toolkit.spec.XrUiSeverity
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import com.datamesh.xr.toolkit.ui.DefaultStrokeDeg
import com.datamesh.xr.toolkit.ui.HighlightTone
import com.datamesh.xr.toolkit.voice.SpeechAlternative
import com.datamesh.xr.toolkit.voice.SpeechEngine
import com.datamesh.xr.toolkit.voice.SpeechError
import com.datamesh.xr.toolkit.voice.SpeechResult
import com.datamesh.xr.toolkit.voice.SpeechState
import com.datamesh.xr.toolkit.voice.VoiceCommands
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The kit on a host (plain JVM): checks, sizes on the glasses, and each node's behaviour. */
@OptIn(ExperimentalCoroutinesApi::class)
class IndustrialKitTest {
    private val calls = mutableListOf<XrActionCall>()
    private val rejected = mutableListOf<XrUiRejection>()
    private val spoken = Pump.Spoken()
    private val cutaways = Pump.Cutaways()
    private val kit = IndustrialKit(Pump.trends(), cutaways, voice = spoken)

    private fun limits(device: com.datamesh.xr.toolkit.spec.DeviceProfile = BuiltInDeviceProfiles.XrealAura) =
        LayoutLimits.of(RuleProfiles.IndustrialGlasses, device).orThrow()

    private fun TestScope.host(k: IndustrialKit = kit, limits: LayoutLimits = limits()) = XrUiHost(
        Pump.actions(calls), Pump.data(), this, limits = limits, check = XrUiPreDisplayCheck(audit = true),
        onRejected = { rejected += it }, worker = StandardTestDispatcher(testScheduler), kits = listOf(k),
    )

    private suspend fun XrUiHost.show(name: String, json: String = Pump.json(name)) = submit(json).join()

    @Test fun everyPumpViewPassesWithTheKitOnEveryBuiltInDevice() = runTest {
        for (device in BuiltInDeviceProfiles.all) {
            val l = (LayoutLimits.of(RuleProfiles.IndustrialGlasses, device) as? LimitsResult.Ok)?.limits ?: continue
            for (name in Pump.views) {
                val host = host(limits = l)
                host.show(name)
                assertNotNull("$name on ${device.id}: $rejected", host.doc)
            }
        }
        assertTrue(rejected.joinToString(), rejected.isEmpty())
    }

    @Test fun theKitDrawsEachPumpViewsKitNodes() = runTest {
        val host = host()
        val expected = mapOf(
            "pump-details" to listOf(IndustrialKit.TREND), "pump-sensor" to listOf(IndustrialKit.CUTAWAY),
            "pump-record" to listOf(IndustrialKit.NUMBER_CONFIRM), "pump-note" to listOf(IndustrialKit.VOICE_FIELD),
            "pump-overview" to emptyList(),
        )
        for ((name, types) in expected) {
            host.show(name)
            assertEquals(name, types, host.kitBindings.map { it.node.type })
        }
    }

    // Checks.

    private suspend fun TestScope.refused(json: String, k: IndustrialKit = kit): XrUiRejection {
        rejected.clear()
        host(k).show("", json)
        return rejected.single()
    }

    @Test fun aTrendWithoutDataIsRefused() = runTest {
        val r = refused(Pump.json("pump-details"), IndustrialKit(voice = spoken))
        assertEquals("industrial.data", r.errors.single().code)
        val w = refused(Pump.json("pump-details").replace("\"PT30M\"", "\"30 min\""))
        assertEquals("industrial.property", w.errors.single().code)
        assertTrue(w.errors.single().path.endsWith(".window"))
    }

    @Test fun xrayIsRefusedAndVariantNeedsTheAppsModel() = runTest {
        val x = refused(Pump.json("pump-sensor").replace("\"variant\"", "\"xray\""))
        assertEquals("industrial.property", x.errors.single().code)
        assertTrue(x.errors.single().message, "not supported" in x.errors.single().message)
        val none = refused(Pump.json("pump-sensor"), IndustrialKit(Pump.trends(), Pump.Cutaways(emptySet())))
        assertEquals("industrial.cutaway", none.errors.single().code)
    }

    @Test fun aHighlightIsOfAPart() = runTest {
        fun view(anchor: String) = Pump.json("pump-sensor").replace(
            """{"type": "industrial.cutaway", "anchor": "a1", "focus": "a2", "mode": "variant",""",
            """{"type": "industrial.highlight", "anchor": "$anchor", "tone": "alert",""")
        assertTrue("the fixture changed", "industrial.highlight" in view("a1"))
        // The whole pump is not a part.
        assertEquals("industrial.part", refused(view("a1")).errors.single().code)
        val ok = host()
        ok.show("", view("a2"))
        assertEquals(listOf(IndustrialKit.HIGHLIGHT), ok.sceneContent.map { it.node.type })
        val fix = EntityFix(Pose3(Vec3(0.1f, 0.9f, -5f)), Vec3(0.2f, 0.2f, 0.2f), FixConfidence.LOCKED, 0)
        val d = industrialHighlights(ok, Vec3(0f, 1.6f, 0f)) { fix }.single().second
        assertEquals(HighlightTone.ALERT, d.tone)
        assertEquals(HighlightStyle.OUTLINE, d.highlight.style)
        assertFalse(d.highlight.dashed)
    }

    @Test fun aNumberNeedsARangeAndAFieldName() = runTest {
        val noRange = refused(Pump.json("pump-record").replace(""", "range": [0, 150]""", ""))
        assertEquals("industrial.property", noRange.errors.single().code)
        val badRange = refused(Pump.json("pump-record").replace("[0, 150]", "[150, 0]"))
        assertEquals("industrial.property", badRange.errors.single().code)
        val badField = refused(Pump.json("pump-record").replace("\"gaugeReading\"", "\"gauge reading\""))
        assertEquals("industrial.property", badField.errors.single().code)
    }

    @Test fun aNumberWithoutAHeldSubmitIsRefused() = runTest {
        val r = refused(Pump.json("pump-record").replace("\"record.submit\", \"confirm\": \"hold\"", "\"view.overview\""))
        assertEquals(listOf("industrial.submit" to XrUiSeverity.ERROR), r.errors.map { it.code to it.severity })
    }

    // Trend.

    @Test fun aTrendHasAtMostTwoLinesAndOneThreshold() {
        val line = listOf(IndustrialPoint(0, 1.0))
        IndustrialTrend(listOf(line, line))
        assertThrows { IndustrialTrend(listOf(line, line, line)) }
        assertThrows { IndustrialTrend(emptyList()) }
        IndustrialTrend(listOf(line), listOf(IndustrialThreshold(1.0, "t")))
        assertThrows { IndustrialTrend(listOf(line), List(2) { IndustrialThreshold(1.0, "t") }) }
        assertThrows { IndustrialTrend(listOf(listOf(IndustrialPoint(5, 1.0), IndustrialPoint(1, 1.0)))) }
    }

    @Test fun theStrokeIsAtLeastTheProfilesThinnest() {
        assertEquals(TrendGeometry.DEFAULT_STROKE_DP, TrendGeometry.strokeDp(null))
        // Every built-in limit is under the default; a wider one is honoured.
        for (device in BuiltInDeviceProfiles.all) {
            val l = (LayoutLimits.of(RuleProfiles.IndustrialGlasses, device) as? LimitsResult.Ok)?.limits ?: continue
            val dp = TrendGeometry.strokeDp(l.minStrokeArcmin)
            assertTrue(device.id, dp * TrendGeometry.ARCMIN_PER_DP >= l.minStrokeArcmin)
        }
        val wide = TrendGeometry.strokeDp(15.0)
        assertEquals(15.0, wide * TrendGeometry.ARCMIN_PER_DP, 1e-3)
        assertTrue(highlightStrokeDeg(null) == DefaultStrokeDeg)
        assertEquals(0.5f, highlightStrokeDeg(30.0), 1e-6f)
    }

    @Test fun theWindowKeepsOnlyItsPointsAndTheRangeHoldsThresholds() {
        val t = Pump.trend()
        val last = t.lines[0].last().timeMs
        val v = TrendGeometry.visible(t.lines[0], 10 * 60_000L, last)
        assertEquals(11, v.size)
        assertTrue(v.all { it.timeMs >= last - 600_000L })
        val r = TrendGeometry.range(listOf(v), listOf(IndustrialThreshold(200.0, "x")))
        assertTrue(r.endInclusive > 200.0 && r.start < v.minOf { it.value })
        assertEquals(30 * 60_000L, isoDurationMs("PT30M"))
        assertEquals(5_400_000L, isoDurationMs("PT1H30M"))
        assertNull(isoDurationMs("PT"))
        assertNull(isoDurationMs("30M"))
        assertNull(isoDurationMs("P1D"))
    }

    // Voice field.

    @Test fun aVoiceFieldReadsBackAndSetsTheFieldOnlyWhenConfirmed() = runTest {
        val host = host()
        host.show("pump-note")
        val f = host.kitBindings.single() as VoiceFieldBinding
        assertTrue(host.onUnmatchedSpeech("  bearing noise at the coupling "))
        assertEquals("bearing noise at the coupling", f.heard)
        assertEquals("Heard bearing noise at the coupling", spoken.said.last())
        assertTrue(host.fields.isEmpty())
        // Said again before confirming: it replaces what was heard.
        host.onUnmatchedSpeech("bearing noise")
        assertEquals("bearing noise", f.heard)
        // While it listens the field captures speech: the view's own "Save note" button is no voice command, and "Done"
        // said on its own confirms the field.
        assertTrue(host.voiceCommands.isEmpty())
        assertTrue(host.onUnmatchedSpeech("Done"))
        assertEquals(mapOf("observation" to "bearing noise"), host.fields)
        assertTrue("nothing ran", calls.isEmpty())
        // Confirmed: speech is no longer taken; "Change" clears it.
        assertFalse(host.onUnmatchedSpeech("something else"))
        assertEquals("bearing noise", f.confirmed)
        host.voiceCommands.first { it.label == "Change" }.onClick()
        assertTrue(host.fields.isEmpty())
        assertNull(f.confirmed)
    }

    @Test fun aVoiceFieldRefusesTooLongAText() = runTest {
        val host = host()
        host.show("pump-note")
        val f = host.kitBindings.single() as VoiceFieldBinding
        assertTrue(host.onUnmatchedSpeech("x".repeat(121)))
        assertNull(f.heard)
        assertEquals(IndustrialWords().tooLong, f.message)
        assertTrue("nothing to confirm", f.voiceCommands.isEmpty())
    }

    @Test fun aConfirmedNoteGoesWithTheRecordFromTheNextView() = runTest {
        val host = host()
        host.show("pump-note")
        host.onUnmatchedSpeech("bearing noise")
        (host.kitBindings.single() as VoiceFieldBinding).confirm()
        host.show("pump-record")
        host.onUnmatchedSpeech("86.4")
        val n = host.kitBindings.single() as NumberConfirmBinding
        repeat(3) { n.correct() }
        val submit = host.doc!!.root.children.last().children.first() as XrUiButton
        assertEquals("record.submit", submit.actionId)
        // Only a hold runs it: a tap does nothing, and the reading never runs an action itself.
        assertTrue(calls.isEmpty())
        host.voiceConfirm = XrUiVoiceConfirm(listOf("Confirm"), prompt = { "Say Confirm to $it" })
        host.voiceCommands.first { it.label == "Submit" }.onClick()
        assertTrue(host.onUnmatchedSpeech("Confirm"))
        assertEquals(mapOf("observation" to "bearing noise", "gaugeReading" to "86.4"), calls.single().fields)
        // Back on the note, it shows as confirmed.
        host.show("pump-note")
        assertEquals("bearing noise", (host.kitBindings.single() as VoiceFieldBinding).confirmed)
    }

    // Number.

    @Test fun aNumberIsConfirmedDigitByDigit() = runTest {
        val host = host()
        host.show("pump-record")
        val n = host.kitBindings.single() as NumberConfirmBinding
        assertTrue(host.onUnmatchedSpeech("eight six point four"))
        assertEquals("86.4", n.reading)
        assertEquals(listOf("Heard 86.4 °C", "Digit 1 of 3: 8?"), spoken.said)
        host.onUnmatchedSpeech("Correct")
        assertEquals("Digit 2 of 3: 6?", spoken.said.last())
        assertTrue("a remark confirms nothing", !host.onUnmatchedSpeech("that is not correct"))
        host.onUnmatchedSpeech("correct")
        assertTrue("not before the last digit", host.fields.isEmpty())
        host.onUnmatchedSpeech("Correct.")
        assertEquals(mapOf("gaugeReading" to "86.4"), host.fields)
        assertEquals("86.4", n.confirmed)
        assertTrue("confirming never runs an action", calls.isEmpty())
    }

    @Test fun aWrongDigitStartsAgain() = runTest {
        val host = host()
        host.show("pump-record")
        val n = host.kitBindings.single() as NumberConfirmBinding
        host.onUnmatchedSpeech("68.4")
        n.correct()
        n.change()
        assertNull(n.reading)
        assertTrue(host.fields.isEmpty())
        host.onUnmatchedSpeech("86.4 °C")
        assertEquals("86.4", n.reading)
        assertEquals(0, n.digitsConfirmed)
    }

    @Test fun aNumberOutOfRangeOrNotANumberIsRefused() = runTest {
        val host = host()
        host.show("pump-record")
        val n = host.kitBindings.single() as NumberConfirmBinding
        assertTrue(host.onUnmatchedSpeech("186"))
        assertNull(n.reading)
        assertEquals("186 is outside 0 to 150: say it again", n.message)
        assertTrue(host.onUnmatchedSpeech("about ninety"))
        assertEquals(IndustrialWords().notANumber, n.message)
        assertTrue(host.voiceCommands.none { it.label == "Correct" })
        assertTrue(host.fields.isEmpty())
    }

    @Test fun strayOrEchoedSpeechNeverReplacesAValue() = runTest {
        val host = host()
        host.show("pump-record")
        val n = host.kitBindings.single() as NumberConfirmBinding
        host.onUnmatchedSpeech("86.4")
        n.correct()
        // The spoken prompt reaching the microphone, or a remark: ignored while digits are confirmed.
        assertFalse(host.onUnmatchedSpeech("Digit 2 of 3: 6?"))
        assertFalse(host.onUnmatchedSpeech("hang on"))
        assertEquals("86.4", n.reading)
        assertEquals(1, n.digitsConfirmed)
        // Another number replaces it, from the first digit.
        assertTrue(host.onUnmatchedSpeech("84.6"))
        assertEquals("84.6", n.reading)
        assertEquals(0, n.digitsConfirmed)
        host.show("pump-note")
        val f = host.kitBindings.single() as VoiceFieldBinding
        host.onUnmatchedSpeech("bearing noise")
        assertTrue(host.onUnmatchedSpeech("Heard bearing noise"))
        assertEquals("the read-back's echo is not what was heard", "bearing noise", f.heard)
    }

    @Test fun throughTheVoiceLayer() = runTest {
        // The real matcher, as an app wires it: commands first, then unmatched speech to the host.
        val voice = VoiceCommands(SilentEngine)
        val host = host()
        fun say(text: String) {
            val r = SpeechResult(listOf(SpeechAlternative(text, 1f)), isFinal = true)
            if (voice.handle(r, host.voiceCommands) == null) host.onUnmatchedSpeech(r.text)
        }
        host.show("pump-note")
        say("bearing noise at the coupling")
        say("Done")
        assertEquals(mapOf("observation" to "bearing noise at the coupling"), host.fields)
        assertTrue("the field took the Done", calls.isEmpty())
        say("Save note")
        assertEquals("view.record", calls.single().actionId)
        host.show("pump-record")
        say("eight six point four")
        repeat(3) { say("Correct") }
        assertEquals("86.4", host.fields["gaugeReading"])
        // While digits are confirmed, a remark with a view's label in it runs nothing and changes nothing.
        host.voiceCommands.first { it.label == "Change" }.onClick()
        say("eight six point four")
        say("the reading at the back is lower")
        assertEquals("view.record", calls.last().actionId)
        assertEquals("86.4", (host.kitBindings.single() as NumberConfirmBinding).reading)
    }

    @Test fun aDictationWithAViewsLabelInItIsDictated() = runTest {
        val voice = VoiceCommands(SilentEngine)
        val host = host()
        fun say(text: String) {
            val r = SpeechResult(listOf(SpeechAlternative(text, 1f)), isFinal = true)
            if (voice.handle(r, host.voiceCommands) == null) host.onUnmatchedSpeech(r.text)
        }
        host.show("pump-note")
        val f = host.kitBindings.single() as VoiceFieldBinding
        // "back" and "done" inside the dictation: no view command runs, the record is not lost.
        say("pump runs back to normal, the job is done")
        assertTrue(calls.isEmpty())
        assertEquals("pump runs back to normal, the job is done", f.heard)
        // "Stop" hands speech back to the view: its "Save note" button is a voice command again, the field heard nothing.
        say("Stop")
        assertNull(f.heard)
        assertTrue(f.stopped)
        assertTrue(host.voiceCommands.any { it.label == "Save note" })
        say("Dictate")
        assertFalse(f.stopped)
        say("bearing noise")
        say("done")
        assertEquals("bearing noise", host.fields["observation"])
        assertTrue(calls.isEmpty())
        say("Save note")
        assertEquals("view.record", calls.single().actionId)
        assertEquals(mapOf("observation" to "bearing noise"), calls.single().fields)
    }

    private object SilentEngine : SpeechEngine {
        override val state = MutableStateFlow(SpeechState.IDLE)
        override val error: SpeechError? = null
        override val results = MutableSharedFlow<SpeechResult>()
        override fun start() {}
        override fun stop() {}
        override fun close() {}
    }

    @Test fun manualNumbersParse() {
        assertEquals("86.4", ManualNumber.parse("86.4", null))
        // A comma may be a thousands separator or a decimal mark: refused.
        assertNull(ManualNumber.parse("86,4", null))
        assertNull(ManualNumber.parse("1,450", null))
        assertEquals("86.4", ManualNumber.parse("86.4 °C", "°C"))
        assertEquals("-3", ManualNumber.parse("minus three", null))
        assertEquals("105", ManualNumber.parse("one oh five", null))
        assertNull(ManualNumber.parse("eighty six", null))
        assertNull(ManualNumber.parse("86.4.1", null))
        assertNull(ManualNumber.parse("", null))
        assertEquals("150", ManualNumber.format(150.0))
        assertEquals("0.5", ManualNumber.format(0.5))
    }

    @Test fun theManualReadingTagCannotBeBlank() {
        assertThrows { IndustrialWords(manualReading = " ") }
        assertThrows { IndustrialWords(done = "Change") }
    }

    // 3D content.

    @Test fun highlightsFollowTheFixAndTheProfile() = runTest {
        val host = host()
        host.show("pump-sensor")
        val eye = Vec3(0f, 1.6f, 0f)
        val fix = EntityFix(Pose3(Vec3(0.1f, 0.9f, -5f)), Vec3(0.2f, 0.2f, 0.2f), FixConfidence.APPROXIMATE, 0)
        val draws = industrialHighlights(host, eye) { a -> if (a.id == "a2") fix else null }
        val d = draws.single().second
        assertEquals(HighlightStyle.GLOW, d.highlight.style)
        assertTrue("approximate is dashed", d.highlight.dashed)
        assertEquals(HighlightTone.NORMAL, d.tone)
        assertTrue(d.strokeDeg >= (host.limits!!.minStrokeArcmin / 60.0).toFloat())
        assertTrue("lost is not drawn", industrialHighlights(host, eye) { EntityFix.lost(0) }.isEmpty())
    }

    @Test fun nothingToDrawMeansNoPanel() = runTest {
        // IndustrialScene enables a highlight panel only for a draw: an enabled panel takes the system's pointer even
        // where it draws nothing, so a lost fix, an anchor the view does not give and a view without a 3D node leave
        // no panel to take it.
        val host = host()
        val eye = Vec3(0f, 1.6f, 0f)
        val fix = EntityFix(Pose3(Vec3(0.1f, 0.9f, -5f)), Vec3(0.2f, 0.2f, 0.2f), FixConfidence.APPROXIMATE, 0)
        host.show("pump-sensor")
        assertTrue(industrialHighlights(host, eye) { EntityFix.lost(0) }.isEmpty())
        assertTrue(industrialHighlights(host, eye) { null }.isEmpty())
        host.show("pump-overview")
        assertTrue(industrialHighlights(host, eye) { fix }.isEmpty())
    }

    @Test fun aPartIsHighlightedInFrontOfItsEntity() = runTest {
        val host = host()
        host.show("pump-sensor")
        val eye = Vec3(0f, 1.6f, 0f)
        val part = EntityFix(Pose3(Vec3(0.1f, 0.9f, -5f)), Vec3(0.12f, 0.12f, 0.12f), FixConfidence.APPROXIMATE, 0)
        val pump = EntityFix(Pose3(Vec3(0f, 0.5f, -5f)), Vec3(1.3f, 0.86f, 0.75f), FixConfidence.LOCKED, 0)
        val alone = industrialHighlights(host, eye) { a -> if (a.id == "a2") part else null }.single().second.frame
        val inFront = industrialHighlights(host, eye) { a -> if (a.id == "a2") part else pump }.single().second.frame
        val pumpFront = com.datamesh.xr.toolkit.solvers.HighlightFrame.of(eye, pump)!!.distanceM
        assertEquals(pumpFront - InFrontM, inFront.distanceM, 1e-4f)
        assertTrue("nearer than the part's own frame", inFront.distanceM < alone.distanceM)
        // The same size as seen from the eye.
        assertEquals(alone.widthM / alone.distanceM, inFront.widthM / inFront.distanceM, 1e-5f)
        assertEquals(alone.heightM / alone.distanceM, inFront.heightM / inFront.distanceM, 1e-5f)
        // On the same line of sight.
        val d1 = (alone.pose.position - eye).normalized()
        val d2 = (inFront.pose.position - eye).normalized()
        assertTrue((d1 - d2).length < 1e-4f)
    }

    @Test fun cutawaysFollowTheShownView() = runTest {
        val host = host()
        val controller = IndustrialCutawayController(cutaways)
        host.show("pump-sensor")
        controller.update(host.sceneContent)
        controller.update(host.sceneContent)
        assertEquals(listOf("show pump-b"), cutaways.log)
        host.show("pump-overview")
        controller.update(host.sceneContent)
        assertEquals(listOf("show pump-b", "restore pump-b"), cutaways.log)
        host.show("pump-sensor")
        controller.update(host.sceneContent)
        controller.clear()
        assertEquals(4, cutaways.log.size)
        assertTrue(controller.showing.isEmpty())
    }

    private fun assertThrows(block: () -> Unit) {
        try {
            block()
        } catch (_: IllegalArgumentException) {
            return
        }
        throw AssertionError("expected IllegalArgumentException")
    }
}
