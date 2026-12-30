// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandShape
import com.datamesh.xr.toolkit.input.HandShapeModel
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.interaction.InputArbiter
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.spec.BuiltInDeviceProfiles
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleProfiles
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiSlot
import com.datamesh.xr.toolkit.testing.Allocations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [XrUiViewTransition]: a new view waits for the hands (queue and timeout), the old view's claims are released, the
 * new view's engines stay armed off until the hands let go, same-ID nodes are kept, and the new cards fade in.
 */
class XrUiViewTransitionTest {
    private val limits = LayoutLimits.of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).orThrow()
    private fun doc(name: String): XrUiDoc = XrUiDoc.parse(Pump.json(name)).orThrow()

    // --- Queue and timeout -------------------------------------------------------------------------------------------

    @Test fun theFirstViewIsShownAtOnceWithoutAFade() {
        val tr = XrUiViewTransition()
        assertTrue(tr.submit("a", setOf("action:x")))
        assertEquals("a", tr.shownId)
        assertNull(tr.pendingId)
        assertEquals(1f, tr.fade(0), 0f)
        assertFalse(tr.update(0, busy = true))
    }

    @Test fun aViewWaitsWhileAHandIsBusyAndOnlyTheLatestIsKept() {
        val tr = XrUiViewTransition()
        tr.submit("a", emptySet())
        assertFalse(tr.submit("b", emptySet()))
        assertFalse(tr.update(0, busy = true))
        assertEquals("a", tr.shownId)
        assertEquals("b", tr.pendingId)
        tr.submit("c", emptySet())
        assertFalse(tr.update(500, busy = true))
        assertEquals("c", tr.pendingId)
        assertTrue(tr.update(516, busy = false))
        assertEquals("c", tr.shownId)
        assertNull(tr.pendingId)
        assertFalse(tr.forced)
        assertFalse(tr.update(532))
    }

    @Test fun aHandHeldPastDeferMaxMsForcesTheSwapCountedFromTheFirstViewQueued() {
        val tr = XrUiViewTransition()
        tr.submit("a", emptySet())
        tr.submit("b", emptySet())
        assertFalse(tr.update(1000, busy = true))
        tr.submit("c", emptySet()) // replaces b, keeps b's place in time
        assertFalse(tr.update(2999, busy = true))
        assertTrue(tr.update(3000, busy = true))
        assertEquals("c", tr.shownId)
        assertTrue(tr.forced)
    }

    @Test fun anOwnerInTheArbiterIsABusyHand() {
        val arbiter = InputArbiter()
        val tr = XrUiViewTransition(arbiter = arbiter)
        tr.submit("a", emptySet())
        arbiter.claim(HandSide.LEFT, "other engine", 0, 1f)
        tr.submit("b", emptySet())
        assertTrue(tr.handsBusy)
        assertFalse(tr.update(0))
        arbiter.release(HandSide.LEFT, "other engine")
        assertTrue(tr.update(16))
    }

    @Test fun configIsChecked() {
        assertThrows(IllegalArgumentException::class.java) { XrUiViewTransitionConfig(deferMaxMs = -1) }
        assertThrows(IllegalArgumentException::class.java) { XrUiViewTransitionConfig(fadeMs = -1) }
        assertThrows(IllegalArgumentException::class.java) { XrUiViewTransitionConfig(maxJumpDeg = -0.1) }
        val d = XrUiViewTransitionConfig()
        assertEquals(2000L, d.deferMaxMs)
        assertEquals(200L, d.fadeMs)
        assertEquals(2.0, d.maxJumpDeg, 0.0)
    }

    // --- Release -----------------------------------------------------------------------------------------------------

    @Test fun theSwapReleasesTheOldViewsClaimsOnBothHandsAndNoOtherEngines() {
        val arbiter = InputArbiter()
        val tr = XrUiViewTransition(arbiter = arbiter)
        val oldEngines = Any()
        val menu = Any()
        tr.submit("a", emptySet())
        tr.own(oldEngines)
        arbiter.claim(HandSide.RIGHT, oldEngines, 0, 0.5f, engaged = true)
        arbiter.claim(HandSide.LEFT, menu, 10, 0.3f, engaged = true)
        tr.submit("b", emptySet())
        assertFalse(tr.update(0))
        assertTrue(tr.update(2000)) // forced
        assertNull(arbiter.owner(HandSide.RIGHT))
        assertEquals(menu, arbiter.owner(HandSide.LEFT))
        // The new view's owners are its own: an old owner registered before the swap is not released again.
        arbiter.claim(HandSide.RIGHT, oldEngines, 0, 0.5f)
        arbiter.release(HandSide.LEFT, menu)
        tr.submit("c", emptySet())
        assertFalse(tr.update(2016))
        arbiter.release(HandSide.RIGHT, oldEngines)
        assertTrue(tr.update(2032))
    }

    @Test fun clearReleasesTheOwnersAndShowsTheNextViewAtOnce() {
        val arbiter = InputArbiter()
        val tr = XrUiViewTransition(arbiter = arbiter)
        val engines = Any()
        tr.submit("a", emptySet())
        tr.own(engines)
        arbiter.claim(HandSide.LEFT, engines, 0, 0.5f, engaged = true)
        tr.clear()
        assertNull(arbiter.owner(HandSide.LEFT))
        assertNull(tr.shownId)
        assertTrue(tr.submit("b", emptySet()))
    }

    // --- Arming: a pinch held across the swap ------------------------------------------------------------------------

    private class Views(val targets: List<XrUiPlacedTarget>, val submit: XrUiPlacedTarget)

    private fun record(): Views {
        val config = XrUiProbeConfig(inputs = mapOf(XrUiSlot.BELOW to XrUiInput.POKE))
        val targets = XrUiProbe(limits, config).place(doc("pump-record"), Pump.actions())
        return Views(targets, targets.first { it.label == "Submit" })
    }

    private fun hand(target: XrUiPlacedTarget, shape: HandShape): HandFrame {
        val panel = target.panel!!
        val tip = HandShapeModel.local(HandSide.RIGHT, shape).getValue(HandJoint.INDEX_TIP).position
        val at = target.centre!! + panel.rotation.rotate(Vec3(0f, 0f, 0.01f)) - panel.rotation.rotate(tip)
        return HandFrame(HandSide.RIGHT, true, HandShapeModel.joints(HandSide.RIGHT, Pose3(at, panel.rotation), shape))
    }

    /**
     * The app's loop: the shown view's engines claim the right hand while it pinches (engaged), the transition swaps,
     * new engines are made for the new view. Returns every control clicked, as "<view> <path>".
     */
    private fun loop(forcedAtMs: Long?, releaseAtMs: Long): List<String> {
        val arbiter = InputArbiter()
        val tr = XrUiViewTransition(arbiter = arbiter)
        val v = record()
        val pinched = hand(v.submit, HandShape.PINCHING)
        val open = hand(v.submit, HandShape.AIMING)
        val clicks = ArrayList<String>()
        tr.submit("old", emptySet())
        var engines = XrUiTargetEngines(v.targets, XrUiProbeConfig(inputs = mapOf(XrUiSlot.BELOW to XrUiInput.POKE)))
        tr.own(engines)
        var t = 0L
        // Arm the old view and press its Submit; the new view is submitted while the pinch is held.
        repeat(30) { engines.update(HandsFrame(right = open, head = XrUiProbeConfig().head, timeMs = t)); t += 16 }
        while (t < releaseAtMs + 1000) {
            val pinching = t in 600 until releaseAtMs
            if (t == 800L) tr.submit("new", emptySet())
            if (pinching) arbiter.claim(HandSide.RIGHT, engines, 0, 0.01f, engaged = true) else arbiter.release(HandSide.RIGHT, engines)
            if (tr.update(t)) {
                if (forcedAtMs != null) assertEquals("forced at", forcedAtMs, t)
                assertEquals(forcedAtMs != null, tr.forced)
                engines = XrUiTargetEngines(v.targets, XrUiProbeConfig(inputs = mapOf(XrUiSlot.BELOW to XrUiInput.POKE)))
                tr.own(engines)
            }
            val frame = arbiter.frameFor(engines, HandsFrame(right = if (pinching) pinched else open, head = XrUiProbeConfig().head, timeMs = t))
            engines.update(frame)?.let { clicks += "${tr.shownId} ${it.path}" }
            t += 16
        }
        assertEquals("new", tr.shownId)
        // A new pinch on the new view clicks.
        repeat(10) { engines.update(HandsFrame(right = pinched, head = XrUiProbeConfig().head, timeMs = t)); t += 16 }
        repeat(10) { engines.update(HandsFrame(right = open, head = XrUiProbeConfig().head, timeMs = t))?.let { clicks += "${tr.shownId} ${it.path} (new pinch)" }; t += 16 }
        return clicks
    }

    @Test fun aPinchHeldWhileTheViewChangesFiresNothingOnRelease() {
        // Released before deferMaxMs: the swap waits for the release.
        val clicks = loop(forcedAtMs = null, releaseAtMs = 1600)
        assertEquals(listOf("new ${record().submit.path} (new pinch)"), clicks)
    }

    @Test fun aPinchHeldPastDeferMaxMsSwapsButTheNewViewWaitsForTheRelease() {
        val clicks = loop(forcedAtMs = 2800, releaseAtMs = 3600)
        assertEquals(listOf("new ${record().submit.path} (new pinch)"), clicks)
    }

    // --- Same IDs ----------------------------------------------------------------------------------------------------

    @Test fun nodeIdsAreTheIdsTheNodesCarry() {
        assertEquals(
            setOf("action:view.details", "action:view.record", "card:below:anchor:a1"),
            XrUiViewTransition.nodeIds(doc("pump-overview")),
        )
        assertEquals(
            setOf("action:record.submit", "action:view.note", "action:view.overview", "card:below:action:record.submit"),
            XrUiViewTransition.nodeIds(doc("pump-record")),
        )
    }

    @Test fun aKeyTwoNodesShareIdentifiesNeither() {
        val json = """{"schema":"datamesh-xr-ui/1.0","id":"twice","root":{"type":"column","children":[
            {"type":"card","children":[{"type":"button","label":"Back","action":"view.overview"},
                                       {"type":"button","label":"Note","action":"view.note"}]},
            {"type":"card","children":[{"type":"button","label":"Back again","action":"view.overview"},
                                       {"type":"value","label":"Temperature","bind":"data:pump-b.temp"}]}]}}"""
        val ids = XrUiViewTransition.nodeIds(XrUiDoc.parse(json).orThrow())
        assertEquals(setOf("action:view.note", "data:pump-b.temp", "card:below:action:view.note", "card:below:data:pump-b.temp"), ids)
    }

    @Test fun retainedAreTheIdsInBothViews() {
        val tr = XrUiViewTransition()
        tr.submit(doc("pump-record"))
        tr.submit(doc("pump-note"))
        assertTrue(tr.update(0))
        assertEquals(XrUiViewTransition.nodeIds(doc("pump-record")).intersect(XrUiViewTransition.nodeIds(doc("pump-note"))), tr.retained)
    }

    private val head = Pose3(Vec3(0f, 1.6f, 0f))

    private fun placed(d: XrUiDoc, config: XrUiPlacementConfig = XrUiPlacementConfig.DEFAULT): Pair<XrUiPlacement, List<String?>> {
        val p = XrUiPlacement.place(d, limits, head, config = config)
        val (_, cards) = XrUiViewTransition.ids(XrUiPipeline.layout(d, limits.defaultSlot, ArrayList()))
        assertEquals(p.cards.size, cards.size)
        return p to cards
    }

    private fun jumpDeg(a: XrUiCardPose, b: XrUiCardPose): Double {
        val u = (a.pose!!.position - head.position).normalized()
        val v = (b.pose!!.position - head.position).normalized()
        return Math.toDegrees(kotlin.math.acos((u dot v).toDouble().coerceIn(-1.0, 1.0)))
    }

    /** The row lowered by [deg] from where it goes by default. */
    private fun lowered(d: XrUiDoc, deg: Double): XrUiPlacementConfig {
        val top = placed(d).first.cards[0].topDeg
        return XrUiPlacementConfig(rowTopDeg = kotlin.math.abs(top) + deg)
    }

    @Test fun aCardInBothViewsKeepsItsPoseWithinMaxJumpDeg() {
        val record = doc("pump-record")
        val (a, aIds) = placed(record)
        val (b, bIds) = placed(record, lowered(record, 1.0))
        assertTrue(jumpDeg(a.cards[0], b.cards[0]) in 0.5..2.0)
        val (kept, keeps) = settle(a, aIds, b, bIds, 2.0)
        assertTrue(keeps[0])
        assertEquals(a.cards[0].pose, kept.cards[0].pose)
        // Moved farther than maxJumpDeg: drawn as new, where it is placed.
        val (far, farIds) = placed(record, lowered(record, 5.0))
        assertTrue(jumpDeg(a.cards[0], far.cards[0]) > 2.0)
        val (moved, keeps2) = settle(a, aIds, far, farIds, 2.0)
        assertFalse(keeps2[0])
        assertEquals(far.cards[0].pose, moved.cards[0].pose)
        // No view before, or another centre of view: nothing kept.
        assertFalse(settle(null, emptyList(), b, bIds, 2.0).second[0])
        val turned = XrUiPlacement.place(record, limits, Pose3(head.position, Quat.axisAngle(Vec3(0f, 1f, 0f), 0.01f)))
        assertFalse(settle(a, aIds, turned, aIds, 2.0).second[0])
    }

    @Test fun aCardWithAnotherIdOrSizeIsNotKept() {
        val (a, aIds) = placed(doc("pump-record"))
        val (b, bIds) = placed(doc("pump-overview"))
        assertFalse(settle(a, aIds, b, bIds, 2.0).second.any { it })
        // The same ID on a card of another size.
        val (c, _) = placed(doc("pump-note"))
        assertTrue(c.cards[0].sizeDp != a.cards[0].sizeDp)
        assertFalse(settle(a, aIds, c, aIds.take(1), 90.0).second[0])
    }

    private fun twoCards(text: String): XrUiDoc = XrUiDoc.parse("""{"schema":"datamesh-xr-ui/1.0","id":"two","root":{"type":"column","children":[
        {"type":"card","children":[{"type":"button","label":"Back","action":"view.overview"}]},
        {"type":"card","children":[{"type":"text","text":"$text"},{"type":"button","label":"Note","action":"view.note"}]}]}}""").orThrow()

    @Test fun aKeptCardNeverOverlapsANeighbourPlacedAnew() {
        val (a, aIds) = placed(twoCards("Short"))
        var sawOverlapDropped = false
        for (n in 1..40) {
            val (b, bIds) = placed(twoCards("Wider " + "w".repeat(n)))
            val (kept, keeps) = settle(a, aIds, b, bIds, 2.0)
            for (i in keeps.indices) for (k in keeps.indices) if (i != k && keeps[i] && !keeps[k]) {
                val p = kept.cards[i]
                val q = kept.cards[k]
                val apart = minOf(p.rightDeg, p.leftDeg) >= maxOf(q.rightDeg, q.leftDeg) || minOf(q.rightDeg, q.leftDeg) >= maxOf(p.rightDeg, p.leftDeg)
                assertTrue("$n: kept card $i overlaps card $k", apart)
            }
            // The Back card moved less than maxJumpDeg but its old place is under the grown neighbour.
            if (!keeps[0] && jumpDeg(a.cards[0], b.cards[0]) <= 2.0) sawOverlapDropped = true
        }
        assertTrue("no width made the neighbour reach the kept card", sawOverlapDropped)
    }

    // --- Fade --------------------------------------------------------------------------------------------------------

    @Test fun theNewViewFadesInOverFadeMsAndKeptCardsDoNot() {
        val tr = XrUiViewTransition()
        tr.submit("a", emptySet())
        tr.submit("b", emptySet())
        assertTrue(tr.update(1000))
        assertEquals(0f, tr.fade(1000), 0f)
        assertEquals(0.5f, tr.fade(1100), 1e-6f)
        assertEquals(1f, tr.fade(1200), 0f)
        assertEquals(1f, tr.alpha(keeps = true, timeMs = 1000), 0f)
        val none = XrUiViewTransition(XrUiViewTransitionConfig(fadeMs = 0))
        none.submit("a", emptySet())
        none.submit("b", emptySet())
        none.update(0)
        assertEquals(1f, none.fade(0), 0f)
    }

    // --- Per frame ---------------------------------------------------------------------------------------------------

    private var sink = false

    @Test fun updateAllocatesNothingWhileAViewWaits() {
        val times = List(200) { it * 16L }
        val m = Allocations.perFrame(times, {
            val arbiter = InputArbiter()
            arbiter.claim(HandSide.RIGHT, "engines", 0, 0.1f, engaged = true)
            XrUiViewTransition(XrUiViewTransitionConfig(deferMaxMs = Long.MAX_VALUE), arbiter).apply {
                submit("a", emptySet())
                submit("b", emptySet())
            }
        }) { tr, t -> sink = tr.update(t) }
        Allocations.assertAtMost("XrUiViewTransition.update", m, 0.0)
    }
}
