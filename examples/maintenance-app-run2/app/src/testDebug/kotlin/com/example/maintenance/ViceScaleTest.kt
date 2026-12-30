// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Grab, move and two-hand scale of the bench vice, with simulated hands on a virtual clock and the adb commands of
 * the README: the app's [ViceManipulation] (its constraints and scale limits) takes every frame.
 */
class ViceScaleTest {
    private val vice = ViceManipulation()
    private val sim = SimHands(buttonCount = 3, vice = vice)
    private val start = Assembly.Bounds.transformOf(Assembly.pose(sim.head), 1f)

    init {
        vice.place(start, Assembly.Bounds)
    }

    private fun run(vararg commands: String, ms: Long = 600) = commands.forEach {
        assertTrue("$it runs", sim.command(it))
        sim.step(ms)
    }

    /** Where the [side] hand pinches: between its thumb and index tips. */
    private fun pinchPoint(side: HandSide) = sim.hands.frames.value.hand(side)!!.let { h ->
        (h[HandJoint.THUMB_TIP]!!.position + h[HandJoint.INDEX_TIP]!!.position) * 0.5f
    }

    private fun handGap() = pinchPoint(HandSide.LEFT).distanceTo(pinchPoint(HandSide.RIGHT))

    /** Both rays on the vice, both hands pinching: held with two hands. */
    private fun holdWithBothHands() {
        run("vice_aim:left", "vice_aim:right")
        run("pinch:left")
        assertEquals("one hand holds it", ManipulationPhase.FAR, vice.state?.phase)
        run("pinch:right")
        assertEquals(ManipulationPhase.TWO_HANDED, vice.state?.phase)
        assertEquals("grabbing alone barely scales it (the second pinch moves that hand a little)", 1f, vice.state!!.transform.scale, 0.1f)
    }

    // tutorial:two-hand-scale begin
    @Test fun spreadingBothHandsScalesTheVice() {
        holdWithBothHands()
        val gap0 = handGap()

        run("nudge:left:-0.06,0,0", "nudge:right:0.06,0,0")
        val state = vice.state!!
        assertEquals("still held by both hands", ManipulationPhase.TWO_HANDED, state.phase)
        val spread = handGap() / gap0
        assertTrue("the hands moved apart (x$spread)", spread > 1.5f)
        assertTrue("the vice grew (x${state.transform.scale})", state.transform.scale > 1.5f)
        assertEquals("it grows about as the hands spread", spread, state.transform.scale, spread * 0.15f)
        assertEquals("its box grew with it",
            Assembly.Bounds.halfExtents.x * state.transform.scale, vice.box!!.halfExtents.x, 1e-3f)

        val held = state.transform.scale
        run("release:left", "release:right")
        assertEquals(ManipulationPhase.IDLE, vice.state?.phase)
        assertEquals("let go, it keeps its size", held, vice.transform.value!!.scale, held * 0.1f)
    }
    // tutorial:two-hand-scale end

    @Test fun bringingTheHandsTogetherShrinksIt() {
        holdWithBothHands()
        run("nudge:left:0.02,0,0", "nudge:right:-0.02,0,0")
        val scale = vice.state!!.transform.scale
        assertTrue("shrank (x$scale)", scale < 0.9f)
        assertTrue("not below its limit", scale >= ViceManipulation.MinScale - 1e-3f)
    }

    @Test fun theScaleStopsAtItsLimits() {
        holdWithBothHands()
        repeat(3) { run("nudge:left:-0.15,0,0", "nudge:right:0.15,0,0") }
        assertEquals(ViceManipulation.MaxScale, vice.state!!.transform.scale, 1e-3f)
    }

    @Test fun twoHandsKeepItUpright() {
        holdWithBothHands()
        run("nudge:left:0,0.08,0", "nudge:right:0,-0.08,0") // tilt the line between the hands
        assertEquals(1f, vice.state!!.transform.pose.up.y, 1e-3f)
    }

    @Test fun aSecondGrabStartsFromTheNewSize() {
        holdWithBothHands()
        run("nudge:left:-0.06,0,0", "nudge:right:0.06,0,0")
        run("release:left", "release:right")
        val kept = vice.transform.value!!.scale
        run("vice_aim:right", "pinch:right")
        assertEquals("no jump back to the old size", kept, vice.state!!.transform.scale, 0.01f)
    }

    @Test fun oneHandGrabsAndMovesItFromAfar() {
        run("vice_aim:right", "pinch:right")
        assertEquals(ManipulationPhase.FAR, vice.state?.phase)
        run("nudge:right:0.1,0,0")
        val moved = vice.state!!.transform.pose.position
        assertTrue("moved to the right: $moved", moved.x > start.pose.position.x + 0.05f)
        assertEquals("one hand does not scale", 1f, vice.state!!.transform.scale, 1e-3f)
        run("release:right")
        assertEquals(ManipulationPhase.IDLE, vice.state?.phase)
    }

    @Test fun withoutTheViceThereIsNothingToAimAt() {
        val bare = SimHands(buttonCount = 3)
        assertFalse(bare.command("vice_aim:left"))
        assertFalse(SimHands(buttonCount = 3, vice = vice).command("vice_aim:sideways"))
    }
}
