// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationPhase
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationTransform
import com.datamesh.xr.toolkit.solvers.manipulation.ModelBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bench vice's grab, move and two-hand scale ([AssemblyManipulation]), on simulated hands with a virtual clock:
 * near grabs, the hands inside the model (on a device, the wearer reaches into it). The model is the vice's real
 * bounds (from bench_vice.glb), drawn at the app's [ModelSizeM].
 *
 * The simulator's pinch takes a hand to its pinch pose, wherever it pointed before, so the model is put where the two
 * hands pinch ([pinchPoints]), and the scale is checked against the measured distance between them. For far grabs
 * (aim the ray, then pinch), as on the emulator, see AdbSequencesTest.
 */
class TwoHandScaleTest {
    private var now = 0L
    private val hands = SimulatedHandSource(headPose = { HeadPose.DEFAULT }, clock = { now })

    // bench_vice.glb: 0.17 x 0.1225 x 0.0861 m, origin at the base.
    private val bounds = ModelBounds(Vec3(0f, 0.06125f, 0f), Vec3(0.085f, 0.06125f, 0.04306f))
    private val scale = scaleFor(bounds)
    private val centre = pinchPoints().let { (l, r) -> (l + r) * 0.5f }
    private val model = AssemblyManipulation(bounds.halfExtents, ManipulationTransform(Pose3(centre, Quat.IDENTITY), scale))

    /** Where the left and right hands pinch, from a separate simulator with the same head. */
    private fun pinchPoints(): Pair<Vec3, Vec3> {
        var t = 0L
        val dry = SimulatedHandSource(headPose = { HeadPose.DEFAULT }, clock = { t })
        dry.pinch(HandSide.LEFT, true)
        dry.pinch(HandSide.RIGHT, true)
        repeat(30) { t += 33; dry.tick() }
        return tip(dry, HandSide.LEFT) to tip(dry, HandSide.RIGHT)
    }

    private fun tip(source: SimulatedHandSource, side: HandSide): Vec3 =
        source.frames.value.hand(side)!![HandJoint.INDEX_TIP]!!.position

    private fun handsApartM(): Float = tip(hands, HandSide.LEFT).distanceTo(tip(hands, HandSide.RIGHT))

    private fun step(ms: Long) {
        val end = now + ms
        while (now < end) {
            now += 33
            hands.tick()
            model.update(hands.frames.value)
        }
    }

    /** Both hands pinch inside the model. */
    private fun grabWithBothHands() {
        hands.pinch(HandSide.LEFT, true)
        hands.pinch(HandSide.RIGHT, true)
        step(1_000)
        assertEquals("both hands hold the model", ManipulationPhase.TWO_HANDED, model.state?.phase)
    }

    @Test fun pullingBothHandsApartScalesTheModelUp() {
        assertEquals(ModelSizeM / 0.17f, scale, 1e-4f)
        grabWithBothHands()
        val held = model.transform.scale
        val before = handsApartM()
        // Closing a pinch moves the pinch point a little (thumb onto index), so the grab itself may change it slightly.
        assertEquals("grabbing alone hardly scales it", scale, held, scale * 0.05f)

        hands.nudge(HandSide.LEFT, -0.025f, 0f, 0f)
        hands.nudge(HandSide.RIGHT, 0.025f, 0f, 0f)
        step(600)

        // The model grows by the ratio of the hands' distances, as measured.
        val expected = handsApartM() / before
        val ratio = model.transform.scale / held
        assertTrue("the hands moved apart ($before m -> ${handsApartM()} m)", expected > 1.2f)
        assertEquals("scale follows the distance between the hands", expected, ratio, expected * 0.03f)
        assertTrue("it stays centred between the hands", model.transform.pose.position.distanceTo(centre) < 0.02f)

        hands.pinch(HandSide.LEFT, false)
        hands.pinch(HandSide.RIGHT, false)
        step(400)
        assertEquals(ManipulationPhase.IDLE, model.state?.phase)
        // As at the grab, opening the pinch moves the pinch points before the release counts (about 4 % here).
        val kept = model.transform.scale
        assertEquals("letting go keeps about the new size", ratio * held, kept, ratio * held * 0.05f)
        step(600)
        assertEquals("and it stays that size", kept, model.transform.scale, 1e-4f)
    }

    @Test fun twoHandScaleStopsAtTheLimit() {
        grabWithBothHands()
        val before = handsApartM()
        hands.nudge(HandSide.LEFT, -0.25f, 0f, 0f)
        hands.nudge(HandSide.RIGHT, 0.25f, 0f, 0f)
        step(800)
        assertTrue("the hands moved far enough apart to pass the limit", handsApartM() / before > AssemblyManipulation.MaxScaleFactor)
        assertEquals("no larger than the limit", scale * AssemblyManipulation.MaxScaleFactor, model.transform.scale, 1e-3f)
    }

    @Test fun oneHandMovesWithoutScaling() {
        hands.pinch(HandSide.RIGHT, true)
        step(1_000)
        assertEquals(ManipulationPhase.NEAR, model.state?.phase)
        hands.nudge(HandSide.RIGHT, 0.1f, 0f, 0f)
        step(600)
        val moved = model.transform.pose.position - centre
        assertEquals("it follows the hand", 0.1f, moved.x, 0.02f)
        assertEquals("one hand does not scale it", scale, model.transform.scale, 1e-4f)
    }
}
