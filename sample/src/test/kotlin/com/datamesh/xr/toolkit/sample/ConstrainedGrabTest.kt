// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.sim.SimHandConfig
import com.datamesh.xr.toolkit.sim.SimulatedHandSource
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationPhase
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationTransform
import com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulator
import com.datamesh.xr.toolkit.solvers.manipulation.TransformConstraints
import com.datamesh.xr.toolkit.ui.feedback.XrAnnouncer
import com.datamesh.xr.toolkit.ui.feedback.XrAnnouncerHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A constrained grab that TalkBack hears: the simulated right hand far-grabs a cube that may only slide at its height
 * and always faces the wearer ([TransformConstraints]), and an [XrAnnouncer] says when it is grabbed and released.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConstrainedGrabTest {
    @get:Rule val activities = ShotActivities()
    @get:Rule val rule = createEmptyComposeRule()

    private var now = 0L
    private val sim = SimulatedHandSource({ HeadPose.DEFAULT }, SimHandConfig(animationMs = 0), clock = { now })
    private val centre = Vec3(0.1f, 1.3f, -0.7f)

    // tutorial:k5-setup begin
    // A 12 cm cube that slides at its height (no lifting) and keeps its face to the wearer. Each manipulator gets its
    // own constraint instances: they remember the start of the grab.
    private val cube = ObjectManipulator(ManipulationTransform(Pose3(centre)), Vec3(0.06f, 0.06f, 0.06f)).apply {
        transformConstraints = listOf(
            TransformConstraints.moveAxes(x = true, y = false, z = true),
            TransformConstraints.faceUser(),
        )
    }
    private val announcer = XrAnnouncer()
    // tutorial:k5-setup end
    private var phase = ManipulationPhase.IDLE

    // tutorial:k5-frame begin
    /** One 16 ms frame: the manipulator reads the hands; grab and release are announced (your strings). */
    private fun frame() {
        sim.tick()
        val state = cube.update(sim.frames.value)
        if (state.started) announcer.announce("Cube grabbed")
        if (state.ended) announcer.announce("Cube released")
        phase = state.phase
        now += 16
    }
    // tutorial:k5-frame end

    private fun frames(n: Int) = rule.runOnIdle { repeat(n) { frame() } }

    private fun announced(text: String) =
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite) and hasContentDescription(text))

    // tutorial:k5-test begin
    @Test fun theCubeSlidesAtItsHeightAndTalkBackHearsTheGrab() {
        activities.launch().setContent { XrAnnouncerHost(announcer) } // in an app: inside any panel
        sim.aimAt(HandSide.RIGHT, centre, durationMs = 0)
        frames(10)
        sim.pinch(HandSide.RIGHT, down = true)
        frames(10)
        assertEquals(ManipulationPhase.FAR, phase)
        announced("Cube grabbed").assertExists()

        sim.nudge(HandSide.RIGHT, 0.1f, 0.1f, 0f) // right and up
        frames(30)
        val moved = cube.transform.pose.position
        assertTrue("it slid sideways", moved.x - centre.x > 0.02f)
        assertEquals("but kept its height", centre.y, moved.y, 1e-3f)
        val face = cube.transform.pose.rotation.rotate(Vec3(0f, 0f, 1f))
        val toEye = (HeadPose.DEFAULT.position - moved).let { Vec3(it.x, 0f, it.z).normalized() }
        assertTrue("and faces the wearer", face.distanceTo(toEye) < 0.05f)

        sim.pinch(HandSide.RIGHT, down = false)
        frames(10)
        announced("Cube released").assertExists()
    }
    // tutorial:k5-test end
}
