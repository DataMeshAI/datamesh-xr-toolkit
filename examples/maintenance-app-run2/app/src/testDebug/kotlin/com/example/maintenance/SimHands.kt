// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.sim.SimulatedHandSource

/**
 * Simulated hands on a virtual clock driving a [HandMenuEngine], for tests: [step] moves time in 33 ms frames, so a
 * test never sleeps and gives the same result on every run.
 *
 * With [commands], each frame does what [MaintenanceApp] does: a disabled command's button cannot be pressed, and a
 * click runs the command. The list is read again every frame, as the app recomposes it. With [vice], every frame
 * also goes to the vice's manipulator, and the `vice_*` commands reach it. [head] is the simulated head: the toolkit's
 * default, or (as on Android XR) an eye estimated from the main panel.
 */
class SimHands(
    private val buttonCount: Int,
    private val commands: (() -> List<XrCommand>)? = null,
    private val vice: ViceManipulation? = null,
    val head: Pose3 = HeadPose.DEFAULT,
) {
    private var now = 0L
    val hands = SimulatedHandSource(headPose = { head }, AppSimHandConfig, clock = { now })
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
            val cmds = commands?.invoke()
            menu = engine.update(hands.frames.value, buttonCount, { cmds?.get(it)?.enabled ?: true }, MenuMetresPerDp)
            menu.clicked?.let { i ->
                clicks += i
                cmds?.getOrNull(i)?.onClick?.invoke()
            }
            vice?.update(hands.frames.value)
        }
    }
    // tutorial:k4-step end

    /** Runs an adb text command through the debug receiver's code. */
    fun command(text: String): Boolean = runSimCommand(text, hands, menu, buttonCount, vice?.box)
}
