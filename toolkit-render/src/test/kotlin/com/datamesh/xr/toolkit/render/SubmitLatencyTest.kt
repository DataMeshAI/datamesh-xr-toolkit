// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiSlot
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import java.lang.management.ManagementFactory
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a generated view costs from [XrUiHost.submit] to the swap (docs/performance.md, "From submit to swap"): parsing,
 * the renderer's own check and the pre-display check (validator and probe) on the worker, then the swap on a "main"
 * thread. None of it runs in the frame loop. The numbers printed are the baseline; the bound asserted is loose (a
 * regression of an order of magnitude), since wall-clock time on a shared CI machine is noisy.
 */
class SubmitLatencyTest {
    private val aura = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()

    /**
     * A view of 64 nodes, the format's limit: a root column, a `below` and a `dock` card of 13 nodes each (three rows of
     * a status and two captions) and a `hand` card of 37 (text only, so the view fits the Aura's field of view).
     */
    private val sixtyFour: String = run {
        fun card(slot: String, prefix: String, rowCount: Int, cells: Int): String {
            val rows = (0 until rowCount).joinToString(", ") { r ->
                """{"type": "row", "children": [""" + (0 until cells).joinToString(", ") { c ->
                    if (c == 0) """{"type": "status", "level": "normal", "text": "$prefix $r"}"""
                    else """{"type": "text", "role": "caption", "text": "$prefix$r.$c"}"""
                } + "]}"
            }
            return """{"type": "card", "slot": "$slot", "children": [$rows]}"""
        }
        val hand = """{"type": "card", "slot": "hand", "children": [""" +
            (0 until 36).joinToString(", ") { """{"type": "text", "text": "Note $it"}""" } + "]}"
        """{"schema": "datamesh-xr-ui/1.0", "id": "sixty-four", "root": {"type": "column", "children": [${card("below", "A", 3, 3)}, ${card("dock", "B", 3, 3)}, $hand]}}"""
    }

    /**
     * 16 poked buttons, the size the probe's on-device target is set for (ProbeBudgetTest), with labels a voice can tell
     * apart: two `below` cards of four rows of two, under ImmersiveVR on the Meta Quest 3 (poked at arm's reach, they are too large for the Aura's field
     * of view).
     */
    private val sixteen: String = run {
        fun card(k: Int) = """{"type": "card", "slot": "below", "children": [""" + (0 until 4).joinToString(", ") { r ->
            """{"type": "row", "children": [""" + (0 until 2).joinToString(", ") { c ->
                val i = k * 8 + r * 2 + c
                """{"type": "button", "label": "${WORDS[i]}", "action": "b.$i"}"""
            } + "]}"
        } + "]}"
        """{"schema": "datamesh-xr-ui/1.0", "id": "sixteen", "root": {"type": "column", "children": [${card(0)}, ${card(1)}]}}"""
    }

    private class Workload(val name: String, val json: String, val host: (CoroutineScope) -> XrUiHost)

    private fun pumpHost(scope: CoroutineScope, limits: LayoutLimits = aura) =
        XrUiHost(Pump.actions(), Pump.data(), scope, limits, check = XrUiPreDisplayCheck(audit = true))

    private val workloads: List<Workload> = Pump.views.map { v -> Workload(v, Pump.json(v)) { pumpHost(it) } } + listOf(
        Workload("64 nodes (ImmersiveVR)", sixtyFour) {
            XrUiHost(XrActionRegistry(), MutableXrUiData(), it,
                LayoutLimits.of(RuleProfiles.ImmersiveVR, BuiltInDeviceProfiles.XrealAura).orThrow(), check = XrUiPreDisplayCheck())
        },
        Workload("16 poked buttons (ImmersiveVR, Quest 3)", sixteen) {
            val actions = XrActionRegistry().apply { for (i in 0 until 16) register(XrAction("b.$i", XrUiConfirm.NONE) {}) }
            XrUiHost(actions, MutableXrUiData(), it,
                LayoutLimits.of(RuleProfiles.ImmersiveVR, BuiltInDeviceProfiles.MetaQuest3).orThrow(), check = XrUiPreDisplayCheck(
                probe = XrUiProbeConfig(inputs = mapOf(XrUiSlot.BELOW to XrUiInput.POKE), distanceM = 0.55)))
        },
    )

    @Test fun everyWorkloadIsShown() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        for (w in workloads) {
            val r = XrUiPipeline.prepare(XrUiPipeline.parse(w.json), w.host(scope))
            assertTrue("${w.name}: $r", r is RenderView)
        }
        assertEquals(64, countNodes(XrUiDoc.parse(sixtyFour).orThrow().root))
    }

    /** The worker's part, parse to a checked view, on this thread: the median of [N] runs after a warm-up. */
    @Test fun pipeline() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        for (w in workloads) {
            val host = w.host(scope)
            val parse = LongArray(N)
            val checks = LongArray(N)
            repeat(WARMUP) { XrUiPipeline.prepare(XrUiPipeline.parse(w.json), host) }
            for (i in 0 until N) {
                val t0 = System.nanoTime()
                val p = XrUiPipeline.parse(w.json)
                val t1 = System.nanoTime()
                sink = XrUiPipeline.prepare(p, host)
                checks[i] = System.nanoTime() - t1
                parse[i] = t1 - t0
            }
            val total = LongArray(N) { parse[it] + checks[it] }
            println(String.format(Locale.ROOT, "LATENCY pipeline %s: parse %s, checks %s, total %s (p90 %s)",
                w.name, us(median(parse)), us(median(checks)), us(median(total)), us(p90(total))))
            assertTrue("${w.name} took ${us(median(total))}", median(total) < BOUND_NANOS)
        }
    }

    /** From submit to the swap on a single "main" thread, the worker on [Dispatchers.Default]: thread hops included. */
    @Test fun submitToSwap() = onMain { scope, _ ->
        for (w in workloads) {
            val host = w.host(scope)
            host.transition = XrUiViewTransition.None
            val t = LongArray(N)
            repeat(WARMUP) { runBlocking { host.submit(w.json).join() } }
            for (i in 0 until N) {
                val t0 = System.nanoTime()
                runBlocking { host.submit(w.json).join() }
                t[i] = System.nanoTime() - t0
            }
            assertEquals(w.name, XrUiDoc.parse(w.json).orThrow().id, host.doc?.id)
            println(String.format(Locale.ROOT, "LATENCY submit-to-swap %s: %s (p90 %s)", w.name, us(median(t)), us(p90(t))))
            assertTrue("${w.name} took ${us(median(t))}", median(t) < BOUND_NANOS)
        }
    }

    /**
     * What runs on the main thread once per view, after the swap: [XrUiSpatialPanels] places the cards
     * ([XrUiHost.placement]) when the view changes, not on every frame.
     */
    @Test fun placementAfterTheSwap() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val head = Pose3(Vec3(0f, 1.6f, 0f))
        for (w in workloads) {
            val host = w.host(scope)
            host.transition = XrUiViewTransition.None
            runBlocking { host.submit(w.json).join() }
            assertTrue(w.name, host.placement(head)?.cards?.isNotEmpty() == true)
            val t = LongArray(N)
            repeat(WARMUP) { sink = host.placement(head) }
            for (i in 0 until N) {
                val t0 = System.nanoTime()
                sink = host.placement(head)
                t[i] = System.nanoTime() - t0
            }
            println(String.format(Locale.ROOT, "LATENCY placement %s: %s (p90 %s)", w.name, us(median(t)), us(p90(t))))
            assertTrue("${w.name} took ${us(median(t))}", median(t) < BOUND_NANOS)
        }
    }

    /**
     * Parsing and every check run on the worker, never on the thread views are swapped in on (the main thread in an
     * app, where the frames are drawn): the check sees the worker's thread, and the main thread allocates a small part
     * of what parsing alone allocates.
     */
    @Test fun neverOnTheMainThread() = onMain { scope, mainThread ->
        val checkedOn = ArrayList<Thread>()
        val preDisplay = XrUiPreDisplayCheck(audit = true)
        val host = XrUiHost(Pump.actions(), Pump.data(), scope, aura, check = { doc, h ->
            synchronized(checkedOn) { checkedOn += Thread.currentThread() }
            preDisplay.check(doc, h)
        })
        host.transition = XrUiViewTransition.None
        val json = sixtyFour.replace("\"id\": \"sixty-four\"", "\"id\": \"main-thread\"")
        repeat(WARMUP) { runBlocking { host.submit(Pump.json("pump-overview")).join() } }
        val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val parseBytes = run {
            val b0 = threads.currentThreadAllocatedBytes
            XrUiPipeline.parse(sixtyFour)
            threads.currentThreadAllocatedBytes - b0
        }
        // The 64-node view is refused under IndustrialGlasses (too many cards), after the check: parse and check ran.
        val m0 = threads.getThreadAllocatedBytes(mainThread.id)
        runBlocking { host.submit(json).join() }
        val mainBytes = threads.getThreadAllocatedBytes(mainThread.id) - m0
        assertTrue("checked on $checkedOn", checkedOn.isNotEmpty() && checkedOn.none { it === mainThread })
        assertTrue("checked: ${preDisplay.last}", preDisplay.last?.viewId == "main-thread")
        println("LATENCY main thread: $mainBytes B for one submit, parsing alone $parseBytes B")
        assertTrue("the main thread allocated $mainBytes B, parsing alone $parseBytes B", mainBytes * 4 < parseBytes)
    }

    /** Runs [body] with a scope on a single "main" thread. */
    private fun onMain(body: (CoroutineScope, Thread) -> Unit) {
        val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "main") }
        val main = executor.asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + main)
        try {
            val thread = executor.submit<Thread> { Thread.currentThread() }.get()
            body(scope, thread)
        } finally {
            scope.cancel()
            main.close()
        }
    }

    private var sink: Any? = null

    private fun countNodes(n: com.datamesh.xr.toolkit.spec.XrUiNode): Int =
        1 + n.children.sumOf { countNodes(it) } + (n.fallback?.let { countNodes(it) } ?: 0)

    private fun median(a: LongArray): Long = a.sortedArray()[a.size / 2]

    private fun p90(a: LongArray): Long = a.sortedArray()[a.size * 9 / 10]

    private fun us(n: Long): String = String.format(Locale.ROOT, "%.1f us", n / 1000.0)

    private companion object {
        val WORDS = listOf("Alpha", "Bravo", "Charlie", "Delta", "Echo", "Foxtrot", "Golf", "Hotel", "India", "Juliett",
            "Kilo", "Lima", "Mike", "November", "Oscar", "Papa")
        const val WARMUP = 300
        const val N = 300

        /**
         * 50 ms on the JVM. Every workload takes well under 1 ms locally (about 0.3 ms), but a median on a shared CI
         * runner once went over the earlier 5 ms bound with no code change. 50 ms, about 100 times the local figure,
         * still fails a large regression and not a slow runner. The check that matters is the one that parsing and
         * the checks run off the main thread.
         */
        const val BOUND_NANOS = 50_000_000L
    }
}
