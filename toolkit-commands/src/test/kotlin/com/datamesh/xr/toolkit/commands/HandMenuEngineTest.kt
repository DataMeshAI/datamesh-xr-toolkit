// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.commands

import com.datamesh.xr.toolkit.input.HandAvailability
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.PanelMapping
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandMenuEngineTest {
    private var now = 0L
    private val head = Pose3(Vec3(0f, 1.6f, 0f))
    private val sim = SimulatedHandSource(headPose = { head }, clock = { now })
    private val engine = HandMenuEngine()
    private val mPerDp = 0.000868f * HandMenuEngine.HandMenuScale

    /** Steps the clock in 33 ms frames for [ms], returning the last state and every click. */
    private fun run(ms: Long, n: Int = 4): Pair<HandMenuEngine.HandMenuState, List<Int>> {
        val clicks = mutableListOf<Int>()
        var state = HandMenuEngine.HandMenuState()
        val end = now + ms
        while (now < end) {
            now += 33; sim.tick()
            state = engine.update(sim.frames.value, n, { true }, mPerDp)
            state.clicked?.let { clicks += it }
        }
        return state to clicks
    }

    @Test fun palmUpShowsTheMenuAfterTheDwellAndPalmAwayHidesItAfterTheGrace() {
        sim.palmUp(HandSide.LEFT)
        assertFalse(run(150).first.shown)
        val shown = run(600).first
        assertTrue(shown.shown)
        assertEquals(HandSide.LEFT, shown.side)
        // Facing the eye: the panel's +Z points back toward the head.
        val toEye = (head.position - shown.pose!!.position).normalized()
        assertTrue(shown.pose.rotation.rotate(Vec3(0f, 0f, 1f)) dot toEye > 0.9f)
        sim.palmAway(HandSide.LEFT)
        assertTrue("grace keeps it up", run(300).first.shown)
        assertFalse(run(800).first.shown)
    }

    @Test fun menuSidesLimitsTheMenuToOneHand() {
        engine.menuSides = setOf(HandSide.RIGHT)
        assertEquals(setOf(HandSide.RIGHT), engine.menuSides)
        sim.palmUp(HandSide.LEFT)
        assertFalse(run(900).first.shown)
        engine.menuSides = HandSide.entries.toSet()
        assertTrue(run(900).first.shown)
    }

    @Test fun theOtherHandsPokeClicksTheButtonUnderIt() {
        sim.palmUp(HandSide.LEFT)
        val state = run(900).first
        val pose = state.pose!!
        val frame = PanelMapping(state.widthDp, state.heightDp, mPerDp)
        val target = HandMenuLayout.buttons(4)[2]
        val centre = pose.transformPoint(frame.toLocal(target.centerX, target.centerY))
        sim.press(HandSide.RIGHT, centre, pose.rotation.rotate(Vec3(0f, 0f, 1f)))
        val (_, clicks) = run(1_500)
        assertEquals(listOf(2), clicks)
    }

    @Test fun noPalmNoMenu() {
        sim.pointer(HandSide.RIGHT)
        val state = run(1_000).first
        assertFalse(state.shown); assertNull(state.pose)
    }

    @Test fun policy() {
        val p = PresenterPolicy
        assertEquals(Presenter.DOCK, p.decide(MenuMode.FIXED, HandAvailability.RUNNING, true, 0, false).presenter)
        assertEquals(Presenter.HAND_MENU, p.decide(MenuMode.HAND, HandAvailability.RUNNING, false, 1_000, false).presenter)
        assertEquals(PresenterPolicy.Fallback.NO_HAND, p.decide(MenuMode.HAND, HandAvailability.RUNNING, false, 6_000, false).fallback)
        assertEquals(Presenter.HAND_MENU, p.decide(MenuMode.HAND, HandAvailability.RUNNING, true, 60_000, false).presenter)
        assertEquals(PresenterPolicy.Fallback.NO_TRACKING, p.decide(MenuMode.HAND, HandAvailability.UNSUPPORTED, false, 0, false).fallback)
        assertEquals(PresenterPolicy.Fallback.NO_PERMISSION, p.decide(MenuMode.HAND, HandAvailability.NO_PERMISSION, false, 0, false).fallback)
        assertEquals(PresenterPolicy.Decision(Presenter.DOCK), p.decide(MenuMode.HAND, HandAvailability.RUNNING, true, 0, true))
    }

    /** Hands down means "don't show the menu": once a hand was seen, no absence brings the dock back; an explicit dock request does. */
    @Test fun aLongAbsenceAfterAHandWasSeenKeepsTheHandMenu() {
        val p = PresenterPolicy
        for (ms in listOf(PresenterPolicy.NoHandMs, 10 * 60_000L, 8 * 3_600_000L))
            assertEquals("$ms ms", PresenterPolicy.Decision(Presenter.HAND_MENU), p.decide(MenuMode.HAND, HandAvailability.RUNNING, true, ms, false))
        assertEquals(PresenterPolicy.Decision(Presenter.DOCK), p.decide(MenuMode.HAND, HandAvailability.RUNNING, true, 10 * 60_000L, true))
    }
}
