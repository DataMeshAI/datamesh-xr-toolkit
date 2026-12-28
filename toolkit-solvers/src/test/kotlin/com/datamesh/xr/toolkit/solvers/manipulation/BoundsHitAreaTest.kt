// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The handle a ray or pinch grabs is the one drawn where it aims, on a flat card at every scale: a regression test for
 * a corner drag that grabbed a side (rotate) handle and turned the card instead of scaling it.
 */
class BoundsHitAreaTest {
    /** A card about 17 x 10 cm and 2 cm deep, upright, half a metre ahead of a hand ray's origin. */
    private val half = Vec3(0.083f, 0.052f, 0.01f)
    private val upright = ManipulationConstraints(keepUpright = true)
    private val origins = listOf(Vec3(0.05f, 1.55f, 0.1f), Vec3(-0.2f, 1.3f, 0f), Vec3(0.3f, 1.7f, -0.1f))
    private val turns = listOf(0f, 0.4f, -0.6f)
    private val scales = listOf(0.25f, 0.5f, 1f, 2f, 4f)

    private fun box(scale: Float, turn: Float) =
        OrientedBox.of(ManipulationTransform(Pose3(Vec3(0f, 1.5f, -0.5f), Quat.axisAngle(Vec3.UP, turn)), scale), half)

    @Test fun aRayAtACornerOrJustInsideItGrabsThatCorner() {
        val b = BoundsControl()
        for (scale in scales) for (turn in turns) for (eye in origins) {
            val box = box(scale, turn)
            for (i in 4..7) { // the front corners, where a card's corner handles are drawn
                val corner = box.corners[i]
                val local = box.pose.inverseTransformPoint(corner)
                val inward = box.pose.rotation.rotate(Vec3(-local.x, -local.y, 0f).normalized())
                for (inset in listOf(0f, 0.005f, b.farRadius(box) * 0.3f)) {
                    val aim = corner + inward * inset
                    val hit = b.hitTest(box, Ray3.of(eye, (aim - eye).normalized()), upright)
                    assertEquals("scale $scale turn $turn eye $eye corner $i inset $inset", BoundsHandleKind.SCALE, hit?.first?.kind)
                    assertTrue("scale $scale corner $i: got ${hit?.first?.index}", hit!!.first.index == i || hit.first.index == i - 4)
                }
            }
        }
    }

    @Test fun aRayAtTheMiddleGrabsNoHandleAtAnyScale() {
        val b = BoundsControl()
        // Seen within about 45 degrees of face on (a card seen nearly edge on has its handles drawn close together).
        for (scale in scales) for (turn in turns) for (eye in origins) {
            val box = box(scale, turn)
            val normal = box.pose.rotation.rotate(Vec3(0f, 0f, 1f))
            if (((eye - box.centre).normalized() dot normal) < 0.7f) continue
            assertNull("scale $scale turn $turn", b.hitTest(box, Ray3.of(eye, (box.centre - eye).normalized()), upright))
            assertNull("scale $scale turn $turn", b.hitTest(box, box.centre + box.pose.rotation.rotate(Vec3(0f, 0f, half.z * scale)), upright))
        }
    }

    @Test fun reachIsCappedByTheObjectsMiddleSide() {
        val b = BoundsControl()
        // At full size the configured radii apply; a small card's reach shrinks with it.
        assertEquals(BoundsControlConfig().farRadiusM, b.farRadius(box(2f, 0f)), 1e-6f)
        assertEquals(BoundsControlConfig().nearRadiusM, b.nearRadius(box(1f, 0f)), 1e-6f)
        val small = box(0.25f, 0f)
        assertEquals(2 * half.y * 0.25f * BoundsControl.MaxRadiusFraction, b.farRadius(small), 1e-6f)
        assertEquals(2 * half.y * 0.25f * BoundsControl.MaxRadiusFraction, b.nearRadius(small), 1e-6f)
    }
}
