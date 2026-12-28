// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.RenderedPanel
import kotlin.math.abs
import kotlin.math.atan2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [SceneLayout] with a main panel like the Android XR emulator's: opened 1.28 m wide as reported and drawn 1.75 times
 * that, then sized to the card (about 0.6 m reported).
 */
class SceneLayoutTest {
    private val home = panel(Vec3(0f, 1.2f, -1.6f), 2.24f, 1.4f)
    private val half = Vec3(ModelSizeM / 2, 0.126f, 0.089f) // the vice drawn at ModelSizeM
    private val frame = SceneLayout.upright(home.pose)

    private fun panel(at: Vec3, w: Float, h: Float) = RenderedPanel(Pose3(at, Quat.IDENTITY), w, h, 1.75f)

    /** A point in home's upright frame: x right, y up, z toward the viewer, from home's centre. */
    private fun local(p: Vec3) = frame.inverseTransformPoint(p)

    @Test fun theEyeIsInFrontOfHomeLookingAtIt() {
        val eye = SceneLayout.eye(home)
        assertEquals(SceneLayout.DefaultEyeM, local(eye.position).z, 1e-4f)
        assertEquals(0f, local(eye.position).x, 1e-4f)
        // The system puts a panel 5 degrees below the eye: 0.15 m at 1.75 m.
        assertEquals(0.153f, local(eye.position).y, 1e-3f)
        assertTrue("it looks toward the panel, level", eye.forward.dot(Vec3(0f, 0f, -1f)) > 0.999f)
    }

    @Test fun aHeadInFrontIsUsedAndOneBehindIsNot() {
        val inFront = home.pose.position + Vec3(0.3f, 0.1f, 1.2f)
        assertEquals(inFront, SceneLayout.eye(home, inFront).position)
        val behind = home.pose.position + Vec3(0f, 0f, -1f)
        assertEquals(SceneLayout.DefaultEyeM, local(SceneLayout.eye(home, behind).position).z, 1e-4f)
    }

    @Test fun theSizedPanelAndTheModelAreCentredInsideHome() {
        val w = 1.06f
        val shift = SceneLayout.panelShiftM(home, w, ModelSizeM)
        assertTrue("the panel moves left", shift < 0f)
        val sized = panel(frame.transformPoint(Vec3(shift, 0f, 0f)), w, 0.8f)
        val model = local(SceneLayout.modelPose(home, sized, half).position)

        val panelLeft = shift - w / 2
        val panelRight = shift + w / 2
        val modelLeft = model.x - half.x
        val modelRight = model.x + half.x
        assertEquals("the model is beside the panel", panelRight + SceneLayout.GapM, modelLeft, 1e-4f)
        assertEquals("the two are centred on home", 0f, (panelLeft + modelRight) / 2, 1e-4f)
        assertTrue("inside home's width", modelRight <= home.widthM / 2 && panelLeft >= -home.widthM / 2)
        assertEquals("level with the panel", 0f, model.y, 1e-4f)
        assertEquals("nearer the eye", SceneLayout.ModelNearerM, model.z, 1e-4f)
    }

    @Test fun nextToAPanelThatWasNotSizedTheModelStaysInsideHome() {
        val model = local(SceneLayout.modelPose(home, home, half).position)
        assertTrue("its right edge is inside home", model.x + half.x <= home.widthM / 2 * SceneLayout.HomeFill + 1e-4f)
    }

    @Test fun seenFromTheEyeEverythingIsWithinHomesOutline() {
        val eye = SceneLayout.eye(home)
        fun degRight(p: Vec3): Double = local(p).let { q ->
            val e = local(eye.position)
            Math.toDegrees(atan2((q.x - e.x).toDouble(), (e.z - q.z).toDouble()))
        }
        val homeEdge = degRight(frame.transformPoint(Vec3(home.widthM / 2, 0f, 0f)))
        val w = 1.06f
        val shift = SceneLayout.panelShiftM(home, w, ModelSizeM)
        val sized = panel(frame.transformPoint(Vec3(shift, 0f, 0f)), w, 0.8f)
        val model = SceneLayout.modelPose(home, sized, half).position
        val modelRight = degRight(frame.transformPoint(local(model) + Vec3(half.x, 0f, 0f)))
        val panelLeft = degRight(frame.transformPoint(Vec3(shift - w / 2, 0f, 0f)))
        assertTrue("the model's right edge ($modelRight°) is inside home's ($homeEdge°)", modelRight < homeEdge)
        assertTrue("the panel's left edge ($panelLeft°) is inside home's", abs(panelLeft) < homeEdge)
    }
}
