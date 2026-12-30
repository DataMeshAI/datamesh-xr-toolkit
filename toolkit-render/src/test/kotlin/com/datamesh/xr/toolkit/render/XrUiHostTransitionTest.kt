// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.interaction.InputArbiter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** [XrUiHost] with its [XrUiViewTransition]: on by default, waiting for a busy hand when given the arbiter. */
@OptIn(ExperimentalCoroutinesApi::class)
class XrUiHostTransitionTest {
    private fun TestScope.host(): XrUiHost =
        XrUiHost(Pump.actions(), Pump.data(), this, worker = StandardTestDispatcher(testScheduler)).also { h ->
            h.clockMs = { testScheduler.currentTime }
        }

    @Test fun byDefaultANewViewIsShownAtOnceAndFadesIn() = runTest {
        val host = host()
        host.submit(Pump.json("pump-sensor")).join()
        assertFalse("the first view does not fade", host.fadesIn)
        host.submit(Pump.json("pump-note")).join()
        assertEquals("pump-alarm.note", host.doc?.id)
        assertTrue(host.fadesIn)
        // pump-note shares no card with pump-sensor (whose card is on the sensor's anchor).
        assertArrayEquals(BooleanArray(host.current!!.cards.size), host.keptCards)
        // The same description again: its card keeps its place and does not fade.
        host.submit(Pump.json("pump-note")).join()
        assertTrue(host.keptCards.all { it })
    }

    @Test fun aViewWaitsWhileAHandIsOnTheOldOneAndSwapsWhenItLetsGo() = runTest {
        val arbiter = InputArbiter()
        val host = host()
        host.transition = XrUiViewTransition(arbiter = arbiter)
        val engines = Any()
        host.submit(Pump.json("pump-record")).join()
        host.transition.own(engines)
        arbiter.claim(HandSide.RIGHT, engines, 0, 0.1f, engaged = true)
        host.submit(Pump.json("pump-note")).join()
        advanceTimeBy(1000)
        assertEquals("pump-alarm.record", host.doc?.id)
        assertEquals("pump-alarm.note", host.transition.pendingId)
        arbiter.release(HandSide.RIGHT, engines)
        advanceTimeBy(20)
        runCurrent()
        assertEquals("pump-alarm.note", host.doc?.id)
        assertFalse(host.transition.forced)
    }

    @Test fun aHandHeldPastDeferMaxMsSwapsAnywayAndReleasesTheOldClaim() = runTest {
        val arbiter = InputArbiter()
        val host = host()
        host.transition = XrUiViewTransition(arbiter = arbiter)
        val engines = Any()
        host.submit(Pump.json("pump-record")).join()
        host.transition.own(engines)
        arbiter.claim(HandSide.RIGHT, engines, 0, 0.1f, engaged = true)
        host.submit(Pump.json("pump-note")).join()
        advanceTimeBy(1990)
        assertEquals("pump-alarm.record", host.doc?.id)
        advanceTimeBy(40)
        runCurrent()
        assertEquals("pump-alarm.note", host.doc?.id)
        assertTrue(host.transition.forced)
        assertNull(arbiter.owner(HandSide.RIGHT))
    }

    @Test fun noneSwapsAtOnceWithoutAFadeEvenWithAHandBusy() = runTest {
        val host = host()
        host.transition = XrUiViewTransition.None
        host.submit(Pump.json("pump-record")).join()
        host.submit(Pump.json("pump-note")).join()
        assertEquals("pump-alarm.note", host.doc?.id)
        assertFalse(host.fadesIn)
    }

    @Test fun clearDropsTheWaitingView() = runTest {
        val arbiter = InputArbiter()
        val host = host()
        host.transition = XrUiViewTransition(arbiter = arbiter)
        host.submit(Pump.json("pump-record")).join()
        arbiter.claim(HandSide.LEFT, "menu", 10, 0.1f, engaged = true)
        host.submit(Pump.json("pump-note")).join()
        host.clear()
        advanceTimeBy(3000)
        assertNull(host.doc)
        assertNull(host.transition.pendingId)
        // The next view is shown at once.
        host.submit(Pump.json("pump-overview")).join()
        assertEquals("pump-alarm.overview", host.doc?.id)
    }
}
