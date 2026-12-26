// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.commands

import com.datamesh.xr.toolkit.input.FarPointerConfig
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.PanelMapping
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandMenuFarSelectTest {
    private var now = 0L
    private val head = Pose3(Vec3(0f, 1.6f, 0f))
    private val sim = SimulatedHandSource(headPose = { head }, clock = { now })
    private val mPerDp = 0.000868f * HandMenuEngine.HandMenuScale

    private class Run(val last: HandMenuEngine.HandMenuState, val clicks: List<Int>, val states: List<HandMenuEngine.HandMenuState>)

    private fun HandMenuEngine.run(ms: Long, n: Int = 4): Run {
        val clicks = mutableListOf<Int>(); val states = mutableListOf<HandMenuEngine.HandMenuState>()
        val end = now + ms
        while (now < end) {
            now += 33; sim.tick()
            val s = update(sim.frames.value, n, { true }, mPerDp); states += s
            s.clicked?.let { clicks += it }
        }
        return Run(states.last(), clicks, states)
    }

    /** Raises the left palm and returns the world centre of button [index] once the menu has settled. */
    private fun HandMenuEngine.menuUp(index: Int): Pair<Vec3, HandMenuEngine.HandMenuState> {
        sim.palmUp(HandSide.LEFT)
        val state = run(900).last
        val r = HandMenuLayout.buttons(4)[index]
        val centre = state.pose!!.transformPoint(PanelMapping(state.widthDp, state.heightDp, mPerDp).toLocal(r.centerX, r.centerY))
        return centre to state
    }

    private fun HandMenuEngine.aimPinchRelease(at: Vec3): Run {
        sim.aimAt(HandSide.RIGHT, at); val hover = run(500)
        sim.pinch(HandSide.RIGHT, true); val down = run(300)
        sim.pinch(HandSide.RIGHT, false); val up = run(300)
        return Run(up.last, hover.clicks + down.clicks + up.clicks, hover.states + down.states + up.states)
    }

    @Test fun farSelectIsOffByDefault() {
        val engine = HandMenuEngine()
        val (centre, _) = engine.menuUp(1)
        val r = engine.aimPinchRelease(centre)
        assertTrue(r.clicks.isEmpty())
        assertTrue(r.states.all { it.farRay == null && it.farHit == null })
        assertTrue(r.states.all { s -> s.visuals.all { it.phase == PressPhase.IDLE } })
    }

    @Test fun farSelectHoversPressesAndClicksWithTheOtherHand() {
        val engine = HandMenuEngine(farSelect = FarPointerConfig())
        val (centre, _) = engine.menuUp(1)
        sim.aimAt(HandSide.RIGHT, centre)
        val hover = engine.run(500).last
        assertNotNull(hover.farRay); assertEquals(1, hover.farHit!!.button)
        assertEquals(PressPhase.NEAR, hover.visuals[1].phase); assertEquals(1f, hover.visuals[1].proximity)
        sim.pinch(HandSide.RIGHT, true)
        assertEquals(PressPhase.PRESSED, engine.run(300).last.visuals[1].phase)
        sim.pinch(HandSide.RIGHT, false)
        assertEquals(listOf(1), engine.run(300).clicks)
    }

    @Test fun pokeWinsWhenTheFingertipIsNearAndClicksOnlyOnce() {
        val engine = HandMenuEngine(farSelect = FarPointerConfig())
        val (centre, state) = engine.menuUp(2)
        sim.press(HandSide.RIGHT, centre, state.pose!!.rotation.rotate(Vec3(0f, 0f, 1f)))
        val r = engine.run(1_500)
        assertEquals(listOf(2), r.clicks)
        assertTrue("no far ray while poking", r.states.filter { s -> s.visuals.any { it.phase != PressPhase.IDLE } }.all { it.farRay == null })
    }

    @Test fun aPinchHeldThroughAPokeDoesNotPressAfterwards() {
        val engine = HandMenuEngine(farSelect = FarPointerConfig())
        val (centre, _) = engine.menuUp(0)
        sim.aimAt(HandSide.RIGHT, centre); engine.run(400)
        sim.pinch(HandSide.RIGHT, true); engine.run(200) // pressed
        // The hand moves in close (poke wins): the far press is cancelled; released later out there, nothing clicks.
        sim.pokeTo(HandSide.RIGHT, centre + Vec3(0f, 0f, 0.04f)); engine.run(400)
        sim.aimAt(HandSide.RIGHT, centre); engine.run(400)
        sim.pinch(HandSide.RIGHT, false)
        assertTrue(engine.run(300).clicks.isEmpty())
    }

    @Test fun aPinchHeldBeforeTheMenuAppearsDoesNotClick() {
        val engine = HandMenuEngine(farSelect = FarPointerConfig())
        // Find where button 1 will be, then start over with the right hand already aimed there and pinched.
        val (centre, _) = engine.menuUp(1)
        sim.hide(HandSide.LEFT); engine.run(1_500)
        sim.aimAt(HandSide.RIGHT, centre); sim.pinch(HandSide.RIGHT, true); engine.run(400)
        sim.palmUp(HandSide.LEFT)
        val shown = engine.run(900)
        assertTrue(shown.last.shown)
        assertTrue("never pressed", shown.states.none { s -> s.visuals.any { it.phase == PressPhase.PRESSED } })
        sim.pinch(HandSide.RIGHT, false)
        assertTrue(engine.run(300).clicks.isEmpty())
    }

    @Test fun hidingTheMenuDropsTheFarState() {
        val engine = HandMenuEngine(farSelect = FarPointerConfig())
        val (centre, _) = engine.menuUp(1)
        sim.aimAt(HandSide.RIGHT, centre); engine.run(400)
        sim.pinch(HandSide.RIGHT, true); engine.run(200)
        sim.hide(HandSide.LEFT)
        val hidden = engine.run(1_000).last
        assertTrue(!hidden.shown); assertNull(hidden.farRay)
    }
}
