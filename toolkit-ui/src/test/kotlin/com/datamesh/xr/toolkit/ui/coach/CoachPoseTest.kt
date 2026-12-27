// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.coach

import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandShapeModel
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The coach loops ([coachPose]) and their projection. */
class CoachPoseTest {
    private fun backOfHand(g: HandCoachGesture, t: Float): Vec3 = coachPose(g, t).palm.rotation.rotate(Vec3.UP)

    @Test fun loopsStartWhereTheyEnd() {
        for (g in HandCoachGesture.entries) assertEquals(coachPose(g, 0f), coachPose(g, 1f))
    }

    @Test fun palmUpTurnsThePalmTowardTheUser() {
        assertTrue("back of the hand toward the user first", backOfHand(HandCoachGesture.PALM_UP, 0.1f).z > 0.9f)
        assertTrue("palm toward the user in the middle", backOfHand(HandCoachGesture.PALM_UP, 0.6f).z < -0.9f)
    }

    @Test fun pinchClosesInTheMiddleOfTheLoop() {
        assertEquals(0f, coachPose(HandCoachGesture.PINCH, 0.1f).shape.pinch, 1e-6f)
        assertEquals(1f, coachPose(HandCoachGesture.PINCH, 0.55f).shape.pinch, 1e-6f)
    }

    @Test fun pokePushesTheHandAway() {
        val rest = coachPose(HandCoachGesture.POKE, 0.1f).palm.position.z
        val deep = coachPose(HandCoachGesture.POKE, 0.5f).palm.position.z
        assertTrue(deep < rest - 0.05f)
        assertEquals(1f, pokeDepth(0.5f), 1e-6f)
        assertEquals(0f, pokeDepth(0.1f), 1e-6f)
    }

    @Test fun theHandFitsTheDrawing() {
        for (g in HandCoachGesture.entries) for (i in 0..20) {
            val pose = coachPose(g, i / 20f)
            val pts = projectCoach(HandShapeModel.joints(HandSide.RIGHT, pose.palm, pose.shape))
            for ((j, p) in pts) assertTrue("$g $i $j $p", p.x in 0.02f..0.98f && p.y in 0.02f..0.98f)
        }
    }

    @Test fun projectionIsCentredAndYDown() {
        val pose = coachPose(HandCoachGesture.PALM_UP, 0f)
        val pts = projectCoach(HandShapeModel.joints(HandSide.RIGHT, pose.palm, pose.shape))
        assertTrue("fingertips above the wrist", pts.getValue(HandJoint.MIDDLE_TIP).y < pts.getValue(HandJoint.WRIST).y)
    }
}
