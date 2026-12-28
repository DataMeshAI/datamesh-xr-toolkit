// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import com.datamesh.xr.toolkit.solvers.RenderedPanel
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationPhase
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationTransform
import com.datamesh.xr.toolkit.solvers.manipulation.ModelBounds
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The README's adb sequences for the vice (`<!-- adb:... -->` blocks), read from README.md and run through the debug
 * receiver's code ([runSimCommand]) on the Android XR emulator's layout as its log gave it (logcat-3): the main panel
 * first drawn at the origin, sized and moved left, the vice beside it, and the simulated head the app gives the hands.
 * Each command is 300 ms after the one before, about what separate `adb shell am broadcast` calls take.
 */
class AdbSequencesTest {
    private val home = RenderedPanel(Pose3(Vec3.ZERO, Quat.IDENTITY), 2.235738f, 1.3973364f, 1.7466704f)
    private val cardW = 1.3274695f
    private val cardH = 0.9792271f
    private val shift = SceneLayout.panelShiftM(home, cardW, ModelSizeM)
    private val card = RenderedPanel(Pose3(Vec3(shift, 0f, 0f), Quat.IDENTITY), cardW, cardH, 1.7466704f)

    // bench_vice.glb as the app loads it.
    private val bounds = ModelBounds(Vec3(0f, 0.06125f, 0f), Vec3(0.085f, 0.06125f, 0.04306f))
    private val scale = scaleFor(bounds)
    private val start = SceneLayout.modelPose(home, card, bounds.halfExtents * scale)

    /** The emulator's camera, from its screenshots: about 1.48 m out from the panel, 5 degrees above its centre. */
    private val camera = SceneLayout.eye(home, distanceM = 1.48f)

    private var now = 0L
    private val hands = SimulatedHandSource(headPose = { SceneLayout.simulatedHead(home) }, clock = { now })
    private val vice = AssemblyManipulation(bounds.halfExtents, ManipulationTransform(start, scale))
    private val phases = mutableSetOf<ManipulationPhase>()

    private fun step(ms: Long) {
        val end = now + ms
        while (now < end) {
            now += 16
            hands.tick()
            phases += vice.update(hands.frames.value).phase
        }
    }

    /** The `cmd` strings of the README's code block after `<!-- adb:[name] -->`. */
    private fun readmeSequence(name: String): List<String> {
        val readme = listOf(File("../README.md"), File("README.md")).first { it.exists() }.readText()
        val after = readme.substringAfter("<!-- adb:$name -->", missingDelimiterValue = "")
        assertTrue("README has an adb:$name block", after.isNotEmpty())
        val block = after.substringAfter("```bash").substringBefore("```")
        return Regex("""--es cmd "([^"]+)"""").findAll(block).map { it.groupValues[1] }.toList()
    }

    private fun run(sequence: List<String>) {
        assertTrue(sequence.isNotEmpty())
        for (cmd in sequence) {
            assertTrue("$cmd runs", runSimCommand(cmd, hands, HandMenuEngine.HandMenuState(), buttonCount = 3))
            step(300)
        }
        step(500)
    }

    /** The vice is well inside the camera's view and not behind the card. */
    private fun assertInView(what: String) {
        val p = vice.transform.pose.position
        val q = camera.inverseTransformPoint(p)
        val off = Math.toDegrees(atan2(hypot(q.x, q.y).toDouble(), (-q.z).toDouble()))
        assertTrue("$what: the vice is in front of the camera ($q)", -q.z > 0.3f)
        assertTrue("$what: the vice is ${off.toInt()} degrees off the view's centre", off < 40.0)
        if (p.z < 0f) {
            // Behind the card's plane: where the line from the camera to it crosses that plane must be off the card.
            val c = camera.position
            val t = c.z / (c.z - p.z)
            val x = c.x + (p.x - c.x) * t
            val y = c.y + (p.y - c.y) * t
            val onCard = abs(x - shift) < cardW / 2 && abs(y) < cardH / 2
            assertTrue("$what: the vice is hidden behind the card", !onCard)
        }
    }

    @Test fun theViceStartsWhereTheEmulatorLogged() {
        assertEquals(0.70373476f, start.position.x, 1e-3f)
        assertEquals(0f, start.position.y, 1e-3f)
        assertEquals(0.15f, start.position.z, 1e-3f)
        assertInView("at the start")
    }

    @Test fun grabAndMove() {
        run(readmeSequence("grab-and-move"))
        assertTrue("one hand held it far ($phases)", ManipulationPhase.FAR in phases)
        assertEquals("let go", ManipulationPhase.IDLE, vice.state?.phase)
        val moved = vice.transform.pose.position - start.position
        assertTrue("it was lifted ($moved)", moved.y > 0.1f)
        assertEquals("moving does not scale it", scale, vice.transform.scale, 1e-4f)
        assertInView("after the move")
    }

    @Test fun twoHandScale() {
        run(readmeSequence("two-hand-scale"))
        assertTrue("both hands held it ($phases)", ManipulationPhase.TWO_HANDED in phases)
        assertEquals("let go", ManipulationPhase.IDLE, vice.state?.phase)
        val grown = vice.transform.scale / scale
        assertTrue("it grew (${grown}x)", grown > 1.2f)
        assertTrue("within the limit (${grown}x)", grown <= AssemblyManipulation.MaxScaleFactor + 1e-3f)
        assertInView("after scaling")
    }
}
