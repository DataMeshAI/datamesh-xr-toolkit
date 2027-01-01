// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.conformance

import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.recording.HandRecording
import com.datamesh.xr.toolkit.input.recording.MiniJson
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The conformance fixtures in `conformance/` (see its README): the Kotlin side of the contract with the Godot plugin.
 *
 * Normally this test VERIFIES the committed files: every expected file replays through [ConformanceRunner] by the
 * README's rules (discrete keys equal on the same frame, continuous keys within the tolerance), every scripted
 * recording in [ConformanceCases] still regenerates to the committed one (within the format's rounding), and every
 * case still shows what it is meant to show.
 *
 * To (re)write the recordings and expected files after changing a case or the behaviour, run from the repository root:
 *
 *     ./gradlew :toolkit-core:testDebugUnitTest --tests '*ConformanceTest*' -Pconformance.write=true
 *
 * Writing refuses a case where a discrete decision of a shared subject comes within 1e-4 of its threshold (the margin
 * guard): change the script (timing, positions, noise seed) until it has a clear margin. Files are only overwritten,
 * never deleted. Review the diff like code.
 */
class ConformanceTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile && File(it, "conformance").isDirectory }
    private val dir = File(root, "conformance")
    private val write = System.getProperty("conformance.write") == "true"

    @Test fun casesRegenerateOrVerify() {
        val recordings = mutableMapOf<String, HandRecording>()
        for (spec in ConformanceCases.recordings) {
            val text = HandRecording(spec.frames()).toText()
            val file = File(dir, "${spec.name}.jsonl")
            if (write) file.writeText(text)
            else {
                assertTrue("missing ${file.name}: regenerate (see the KDoc)", file.isFile)
                assertSameRecording(spec.name, HandRecording.parse(text), HandRecording.parse(file.readText()))
            }
            recordings[spec.name + ".jsonl"] = HandRecording.parse(file.readText())
        }
        val outputs = mutableMapOf<String, List<Map<*, *>>>()
        val refused = mutableListOf<String>()
        for (case in ConformanceCases.cases) {
            val scenario = case.scenarioLine()
            val s = ConformanceRunner.Scenario.parse(scenario)
            val run = ConformanceRunner.run(s) {
                val name = case.recording!!
                (recordings[name] ?: HandRecording.parse(File(dir, name).readText())).frames
            }
            if (s.subject in ConformanceRunner.sharedSubjects) runCatching { guardMargins(case.name, run) }.exceptionOrNull()?.let { refused += it.message!! }
            val lines = run.lines.map { ConformanceRunner.toJson(it) }
            val parsed = lines.map { MiniJson.parse(it) as Map<*, *> }
            try { case.check(parsed) } catch (e: IllegalArgumentException) { refused += "${case.name} no longer shows its feature: ${e.message}" }
            outputs[case.name] = parsed
            val file = File(dir, "${case.name}.expected.jsonl")
            if (write && refused.isEmpty()) file.writeText((listOf(scenario) + lines).joinToString("\n", postfix = "\n"))
            else if (!write) assertEquals("${file.name}: scenario line (regenerate, see the KDoc)", scenario, file.readLines().firstOrNull())
        }
        assertTrue(refused.joinToString("\n"), refused.isEmpty())
        try { ConformanceCases.crossChecks(outputs) } catch (e: IllegalArgumentException) { fail(e.message) }
    }

    @Test fun everyExpectedFileReplays() {
        val files = dir.listFiles { f -> f.name.endsWith(".expected.jsonl") }!!.sortedBy { it.name }
        assertTrue("no expected files", files.isNotEmpty())
        val problems = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        for (file in files) { val r = replay(file); if (r == null) skipped += file.name else problems += r }
        assertTrue(problems.take(30).joinToString("\n"), problems.isEmpty())
        if (skipped.isNotEmpty()) println("skipped (subject not implemented): $skipped")
    }

    @Test fun anUnknownSubjectIsSkippedBeforeItsRecordingIsRead() {
        val tmp = kotlin.io.path.createTempDirectory("conformance").toFile()
        val file = File(tmp, "future.expected.jsonl")
        file.writeText(
            """{"format":"datamesh-xr-conformance","version":1,"recording":null,"subject":"future-subject","config":{},""" +
                """"script":[{"t":0,"step":1}],"tolerance":0.001}""" + "\n" + """{"i":0,"t":0,"x":1}""" + "\n",
        )
        assertEquals(null, replay(file))
        file.writeText(file.readText().replace("\"recording\":null", "\"recording\":\"missing.jsonl\""))
        assertEquals(null, replay(file))
    }

    /** The mismatches of one expected file, or null (skipped) when the runner does not implement its subject. */
    private fun replay(file: File): List<String>? {
        val lines = file.readLines().filter { it.isNotBlank() }
        val s = ConformanceRunner.Scenario.parse(lines.first())
        if (!ConformanceRunner.implements(s.subject)) return null
        val run = ConformanceRunner.run(s) { HandRecording.parse(File(file.parentFile, s.recording!!).readText()).frames }
        val expected = lines.drop(1)
        if (expected.size != run.lines.size) return listOf("${file.name}: ${expected.size} expected lines for ${run.lines.size} frames or steps")
        val continuous = ConformanceRunner.continuousKeys.getValue(s.subject)
        val problems = mutableListOf<String>()
        run.lines.forEachIndexed { i, line ->
            val actual = MiniJson.parse(ConformanceRunner.toJson(line)) as Map<*, *>
            ConformanceRunner.compare(MiniJson.parse(expected[i]) as Map<*, *>, actual, continuous, s.tolerance)
                .forEach { problems += "${file.name} frame $i: $it" }
        }
        return problems
    }

    @Test fun everyExpectedFileHasACase() {
        val names = ConformanceCases.cases.map { it.name }.toSet()
        val files = dir.listFiles { f -> f.name.endsWith(".expected.jsonl") }!!.map { it.name.removeSuffix(".expected.jsonl") }.toSet()
        assertEquals("expected files without a case (or cases without a file)", names, files)
    }

    @Test fun aScenarioWithoutARecordingParsesAndAnUnknownSubjectIsNotRun() {
        val s = ConformanceRunner.Scenario.parse(
            """{"format":"datamesh-xr-conformance","version":1,"recording":null,"script":[{"t":0}],"subject":"some-scripted-subject"}""",
        )
        assertEquals(null, s.recording)
        // everyExpectedFileReplays looks at the subject before it reads a recording.
        assertTrue(s.subject !in ConformanceRunner.continuousKeys)
        assertTrue(runCatching { ConformanceRunner.run(s, emptyList()) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun marginGuardRefusesACloseCall() {
        val hand = { gap: Float ->
            HandFrame(HandSide.RIGHT, true, mapOf(HandJoint.THUMB_TIP to Pose3(Vec3(0f, 1f, 0f)), HandJoint.INDEX_TIP to Pose3(Vec3(gap, 1f, 0f))))
        }
        val frames = listOf(0.03f, 0.02005f, 0.01f).mapIndexed { i, g -> HandsFrame(right = hand(g), timeMs = i * 33L) }
        val s = ConformanceRunner.Scenario.parse("""{"format":"datamesh-xr-conformance","version":1,"recording":"x.jsonl","subject":"pinch","config":{}}""")
        val error = runCatching { guardMargins("close", ConformanceRunner.run(s, frames)) }.exceptionOrNull()
        assertTrue("the guard must refuse a gap 0.05 mm from pinchM", error is AssertionError && "right gap vs start" in error.message!!)
    }

    @Test fun marginGuardMeasuresPalmUpHandMenuAndFarPointer() {
        val expected = mapOf(
            "palm-up" to listOf("fingers open", "palm angle vs facing", "palm angle vs hide"),
            "hand-menu" to listOf("fingers open", "palm angle vs facing", "poke tip on button", "poke z vs start"),
            "far-pointer" to listOf("pinch gap vs start", "palm toward head", "palm up", "ray origin in front", "hit distance vs max", "ray on button"),
            "far-pointer-slip" to listOf("ray on button", "ray in slop of button 1"),
            "manip-near" to listOf("right gap vs start", "right gap vs release", "right near grab distance"),
            "manip-far" to listOf("right near grab distance", "palm toward head", "palm up", "right ray on box", "right ray box ahead"),
            "manip-two-hands" to listOf("left gap vs start", "left near grab distance", "right near grab distance"),
            "manip-handle" to listOf("right handle radius", "right handle tie"),
        )
        for ((name, labels) in expected) {
            val case = ConformanceCases.cases.single { it.name == name }
            val s = ConformanceRunner.Scenario.parse(case.scenarioLine())
            val run = ConformanceRunner.run(s, HandRecording.parse(File(dir, case.recording).readText()).frames)
            for (label in labels) assertTrue("$name: no margin \"$label\"", run.margins.any { label in it.what })
        }
    }

    private fun guardMargins(case: String, run: ConformanceRunner.Run) {
        val close = run.margins.filter { it.gap < 1e-4f }
        if (close.isNotEmpty()) {
            fail("$case: discrete decisions too close to their thresholds (change the script):\n" +
                close.take(10).joinToString("\n") { "frame ${it.frame} ${it.what}: ${it.value} vs ${it.threshold}" })
        }
    }

    /** Equal up to the format's rounding (one step: 0.1 mm, 0.0001), which `sin` on another JDK could move. */
    private fun assertSameRecording(name: String, generated: HandRecording, committed: HandRecording) {
        assertEquals("$name.jsonl: frame count (regenerate, see the KDoc)", generated.frames.size, committed.frames.size)
        generated.frames.zip(committed.frames).forEachIndexed { i, (g, c) ->
            assertEquals("$name.jsonl frame $i: time", g.timeMs, c.timeMs)
            for (side in HandSide.entries) {
                val gh = g.hand(side); val ch = c.hand(side)
                assertEquals("$name.jsonl frame $i $side: presence", gh == null, ch == null)
                if (gh == null || ch == null) continue
                assertEquals("$name.jsonl frame $i $side: tracked", gh.tracked, ch.tracked)
                assertEquals("$name.jsonl frame $i $side: joints", gh.joints.keys, ch.joints.keys)
                for ((j, p) in gh.joints) {
                    val q = ch.joints.getValue(j)
                    val dp = (p.position - q.position).length
                    val dq = maxOf(abs(p.rotation.x - q.rotation.x), abs(p.rotation.y - q.rotation.y), abs(p.rotation.z - q.rotation.z), abs(p.rotation.w - q.rotation.w))
                    assertTrue("$name.jsonl frame $i $side $j differs (regenerate, see the KDoc)", dp < 0.00025f && dq < 0.00025f)
                }
            }
        }
    }
}
