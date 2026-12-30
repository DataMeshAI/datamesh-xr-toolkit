// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.interaction.InputArbiter
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiSlot
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The `view-transition` script cases in conformance/ui (conformance/README.md, "view-transition"): a hand presses on one
 * view, a new view is submitted, the hand lets go, and nothing fires on the new view. Kotlin's [XrUiViewTransition]
 * and the arm delay of [XrUiTargetEngines] write them; the Godot plugin reports them as skipped until it ports the
 * subject.
 *
 * From the repository root,
 * `./gradlew :toolkit-render:testDebugUnitTest --tests '*ViewTransitionConformanceTest*' -Pconformance.write=true`
 * rewrites them; without the property the test verifies them.
 */
class ViewTransitionConformanceTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile && File(it, "conformance").isDirectory }
    private val dir = File(root, "conformance/ui")
    private val write = System.getProperty("conformance.write") == "true"

    /** One step: [json] is the step without its `t`. */
    private class Step(val t: Long, val json: String, val submit: String? = null, val press: Pair<HandSide, String>? = null, val release: HandSide? = null)

    private fun submit(t: Long, input: String) = Step(t, """"submit":"$input"""", submit = input)
    private fun press(t: Long, side: HandSide, node: String) =
        Step(t, """"press":{"side":"${side.json}","node":"$node"}""", press = side to node)
    private fun release(t: Long, side: HandSide) = Step(t, """"release":{"side":"${side.json}"}""", release = side)
    private fun frames(from: Long, to: Long, every: Long = 100) = (from..to step every).map { Step(it, "") }

    private val HandSide.json get() = name.lowercase()

    private class Case(val name: String, val config: String, val steps: List<Step>)

    private val record = "pump-record.json"
    private val note = "pump-note.json"
    private val submitNode = "action:record.submit"

    private val cases = listOf(
        // Pinch held on Submit, a new view submitted, then the release: the swap waits for it, and fires nothing.
        Case("view-transition-release", "{}", listOf(submit(0, record)) + frames(100, 400) +
            listOf(press(500, HandSide.RIGHT, submitNode), submit(600, note)) + frames(700, 1100) +
            listOf(release(1200, HandSide.RIGHT)) + frames(1300, 1600) +
            listOf(press(1700, HandSide.RIGHT, "action:view.record"), release(1800, HandSide.RIGHT))),
        // Held past deferMaxMs: the swap comes at 2600 anyway, the old claim is released and the new view's engines
        // take the hand; its release later still fires nothing.
        Case("view-transition-timeout", "{}", listOf(submit(0, record)) + frames(100, 400) +
            listOf(press(500, HandSide.RIGHT, submitNode), submit(600, note)) + frames(700, 3000) +
            listOf(release(3100, HandSide.RIGHT)) + frames(3200, 3500)),
        // The same description again under the held pinch, its Submit right under the hand: nothing fires; every ID
        // is retained. A shorter wait and fade, set by config.
        Case("view-transition-same", """{"deferMaxMs":1000,"fadeMs":150,"armDelayMs":300}""", listOf(submit(0, record)) +
            frames(100, 400) + listOf(press(500, HandSide.RIGHT, submitNode), submit(550, record)) + frames(600, 1550, 50) +
            listOf(release(1600, HandSide.RIGHT)) + frames(1700, 2000) +
            listOf(press(2100, HandSide.RIGHT, submitNode), release(2200, HandSide.RIGHT))),
        // A press on another hand's engine (the left hand on the hand menu, say) defers the view too.
        Case("view-transition-other-hand", "{}", listOf(submit(0, record)) + frames(100, 400) +
            listOf(press(500, HandSide.LEFT, "action:view.note"), submit(600, note)) + frames(700, 900) +
            listOf(release(1000, HandSide.LEFT)) + frames(1100, 1400)),
    )

    /** What every runner computes for [c]: one line per step. */
    private fun run(c: Case): List<String> {
        val cfg = parse(c.config)
        val arbiter = InputArbiter()
        val tr = XrUiViewTransition(
            XrUiViewTransitionConfig(
                deferMaxMs = cfg["deferMaxMs"]?.toLong() ?: 2000L,
                fadeMs = cfg["fadeMs"]?.toLong() ?: 200L,
                maxJumpDeg = cfg["maxJumpDeg"]?.toDouble() ?: 2.0,
            ),
            arbiter,
        )
        val armDelayMs = cfg["armDelayMs"]?.toLong() ?: 250L
        val docs = HashMap<String, XrUiDoc>()
        var pending: XrUiDoc? = null
        var owner: Owner? = null
        var nodes: Set<String> = emptySet()
        var gate = XrUiArmGate()
        val held = arrayOfNulls<String>(2)
        fun show(doc: XrUiDoc) {
            owner = Owner(doc.id).also(tr::own)
            nodes = XrUiViewTransition.nodeIds(doc, XrUiSlot.BELOW)
            gate = XrUiArmGate()
            // The new view's engines take a hand still held (the transition released the old view's claim).
            for (side in HandSide.entries) if (held[side.ordinal] != null) arbiter.claim(side, owner!!, 0, 0f, engaged = true)
        }
        return c.steps.mapIndexed { i, s ->
            var candidate: String? = null
            s.submit?.let { input ->
                val doc = docs.getOrPut(input) { XrUiDoc.parse(File(dir, input).readBytes()).orThrow() }
                if (tr.submit(doc, XrUiSlot.BELOW)) show(doc) else pending = doc
            }
            s.press?.let { (side, node) ->
                require(node in nodes) { "${c.name} step $i: $node is not in the view shown" }
                require(arbiter.claim(side, owner!!, 0, 0f, engaged = true)) { "${c.name} step $i: the hand is not free" }
                held[side.ordinal] = node
            }
            s.release?.let { side ->
                candidate = held[side.ordinal]
                held[side.ordinal] = null
                arbiter.owner(side)?.let { arbiter.release(side, it) }
            }
            if (tr.update(s.t)) show(pending!!).also { pending = null }
            val holding = held.any { it != null }
            val fired = if (gate.pass(s.t, holding, armDelayMs) && candidate in nodes) candidate else null
            fun ownerOf(side: HandSide) = (arbiter.owner(side) as Owner?)?.view?.let { q(it) } ?: "null"
            """{"i":$i,"t":${s.t},"shown":${tr.shownId?.let(::q) ?: "null"},"pending":${tr.pendingId?.let(::q) ?: "null"},""" +
                """"forced":${tr.forced},"armed":${gate.armed},"fired":${fired?.let(::q) ?: "null"},""" +
                """"left":${ownerOf(HandSide.LEFT)},"right":${ownerOf(HandSide.RIGHT)},""" +
                """"retained":${tr.retained.sorted().joinToString(",", "[", "]") { q(it) }},"fade":${num(tr.fade(s.t))}}"""
        }
    }

    /** An engine of one shown view, compared by identity: the same description shown again is another owner. */
    private class Owner(val view: String)

    private fun scenario(c: Case): String =
        """{"format":"datamesh-xr-conformance","version":1,"recording":null,"subject":"view-transition",""" +
            """"config":${c.config},"script":""" +
            c.steps.joinToString(",", "[", "]") { s -> if (s.json.isEmpty()) """{"t":${s.t}}""" else """{"t":${s.t},${s.json}}""" } +
            ""","tolerance":0.001}"""

    private fun parse(json: String): Map<String, String> {
        val body = json.trim().removePrefix("{").removeSuffix("}").trim()
        if (body.isEmpty()) return emptyMap()
        return body.split(",").associate { pair ->
            val (k, v) = pair.split(":", limit = 2)
            k.trim().removeSurrounding("\"") to v.trim()
        }
    }

    private fun q(s: String) = "\"" + s + "\""

    private fun num(f: Float): String =
        BigDecimal(f.toDouble()).setScale(6, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()

    @Test fun casesRegenerateOrVerify() {
        val problems = mutableListOf<String>()
        val names = HashSet<String>()
        for (c in cases) {
            val name = "${c.name}.expected.jsonl"
            assertTrue("duplicate $name", names.add(name))
            val lines = listOf(scenario(c)) + run(c)
            val file = File(dir, name)
            if (write) file.writeText(lines.joinToString("\n", postfix = "\n"))
            else if (!file.isFile) problems += "missing $name: regenerate (see the KDoc)"
            else if (file.readLines() != lines) problems += "$name differs: regenerate and review the diff"
        }
        val stale = dir.listFiles { f -> f.name.startsWith("view-transition") && f.name.endsWith(".expected.jsonl") }!!
            .map { it.name }.filter { it !in names }
        if (stale.isNotEmpty()) problems += "not written by this test: $stale"
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    /** The point of the subject: no case fires anything on a view that came while a hand was held. */
    @Test fun nothingFiresOnTheNewViewFromAHeldHand() {
        for (c in cases) {
            val fired = run(c).filter { !it.contains("\"fired\":null") }
            val last = c.steps.last()
            // Only the cases' final fresh press fires.
            assertTrue("${c.name}: $fired", fired.size <= 1)
            if (fired.isNotEmpty()) assertTrue("${c.name}: $fired", fired.single().contains("\"t\":${last.t},"))
        }
        assertEquals(1, run(cases[0]).count { it.contains("\"fired\":\"action:view.record\"") })
    }
}
