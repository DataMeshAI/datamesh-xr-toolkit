// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.xrstarter

import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.sim.SimulatedHandSource

/**
 * Simulated hands on a virtual clock driving a [HandMenuEngine], for tests: [step] moves time in 33 ms frames, so a
 * test never sleeps and gives the same result on every run.
 */
class SimHands(private val buttonCount: Int) {
    private var now = 0L
    val hands = SimulatedHandSource(headPose = { HeadPose.DEFAULT }, clock = { now })
    private val engine = HandMenuEngine()

    /** The engine's latest state. */
    var menu = HandMenuEngine.HandMenuState()
        private set

    /** Every button index clicked so far. */
    val clicks = mutableListOf<Int>()

    // tutorial:k4-step begin
    /** Advances the clock by [ms], feeding each frame to the engine. */
    fun step(ms: Long) {
        val end = now + ms
        while (now < end) {
            now += 33
            hands.tick()
            menu = engine.update(hands.frames.value, buttonCount, { true }, MenuMetresPerDp)
            menu.clicked?.let { clicks += it }
        }
    }
    // tutorial:k4-step end

    /** Runs an adb text command through the debug receiver's code. */
    fun command(text: String): Boolean = runSimCommand(text, hands, menu, buttonCount)
}
