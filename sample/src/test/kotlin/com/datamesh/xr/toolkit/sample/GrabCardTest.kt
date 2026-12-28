// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.manipulation.BoundsControl
import com.datamesh.xr.toolkit.solvers.manipulation.BoundsHandleKind
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationTransform
import com.datamesh.xr.toolkit.solvers.manipulation.OrientedBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Device-mode grab card's handles in Adjust: each is drawn (as its own panel) where the toolkit's hit test looks,
 * at the card's corners and sides at every scale it allows, and a ray at a drawn corner grabs that corner.
 */
class GrabCardTest {
    private val scales = listOf(ObjConstraints.minScale, 1f, ObjConstraints.maxScale)
    private fun card(scale: Float) = ManipulationTransform(Pose3(Vec3(0.3f, 1.4f, -0.5f), Quat.axisAngle(Vec3.UP, 0.4f)), scale)

    @Test fun handlesAreAtTheCardsCornersAndSides() {
        val b = BoundsControl()
        for (scale in scales) {
            val t = card(scale)
            val front = frontHandles(b, OrientedBox.of(t, ObjHalfExtents))
            assertEquals(6, front.size)
            val spots = front.map { cardDp(t, it.position) }.map { (x, y) -> Math.round(x) to Math.round(y) }.toSet()
            val w = ObjWidthDp.toInt(); val h = ObjHeightDp.toInt()
            assertEquals("scale $scale", setOf(0 to 0, w to 0, 0 to h, w to h, 0 to h / 2, w to h / 2), spots)
            // The handle's panel is turned like the card and centred on the handle.
            front.forEach { assertEquals(it.position, handlePose(t, it).position) }
        }
    }

    @Test fun aRayAtADrawnCornerGrabsIt() {
        val b = BoundsControl()
        val eye = Vec3(0f, 1.6f, 0.1f)
        for (scale in scales) {
            val t = card(scale)
            val box = OrientedBox.of(t, ObjHalfExtents)
            frontHandles(b, box).filter { it.kind == BoundsHandleKind.SCALE }.forEach { h ->
                // At the drawn handle, and a quarter of a handle's width inside the card.
                for (inset in listOf(0f, HandleDp / 4 * ObjMetresPerDp)) {
                    val inward = (box.centre - h.position).normalized()
                    val aim = h.position + inward * inset
                    val hit = b.hitTest(box, Ray3.of(eye, (aim - eye).normalized()), ObjConstraints)
                    assertEquals("scale $scale handle ${h.index}", h.index, hit?.first?.index)
                }
            }
            val middle = b.hitTest(box, Ray3.of(eye, (box.centre - eye).normalized()), ObjConstraints)
            assertTrue("scale $scale: the middle grabs a handle", middle == null)
        }
    }
}
