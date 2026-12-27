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

/** Bounds handles, their hit tests and the scale and rotate drags. */
class BoundsControlTest {
    private val transform = ManipulationTransform(Pose3(Vec3(0f, 1.2f, -0.6f)), 1f)
    private val box = OrientedBox.of(transform, Vec3(0.1f, 0.1f, 0.1f))

    @Test fun eightCornersAndTwelveEdges() {
        val all = BoundsControl().handles(box)
        assertEquals(8, all.count { it.kind == BoundsHandleKind.SCALE })
        assertEquals(12, all.count { it.kind == BoundsHandleKind.ROTATE })
        assertEquals((0..19).toList(), all.map { it.index })
        all.filter { it.kind == BoundsHandleKind.ROTATE }.forEach { assertEquals(0.1f * 1.4142f, it.position.distanceTo(box.centre), 1e-3f) }
    }

    @Test fun constraintsRemoveHandles() {
        val b = BoundsControl()
        val upright = b.handles(box, ManipulationConstraints(keepUpright = true)).filter { it.kind == BoundsHandleKind.ROTATE }
        assertEquals(4, upright.size)
        upright.forEach { assertVec(Vec3.UP, it.axis) }
        assertTrue(b.handles(box, ManipulationConstraints(allowScale = false)).none { it.kind == BoundsHandleKind.SCALE })
        assertTrue(b.handles(box, ManipulationConstraints(allowRotate = false)).none { it.kind == BoundsHandleKind.ROTATE })
        assertEquals(12, BoundsControl(BoundsControlConfig(scaleHandles = false)).handles(box).size)
    }

    @Test fun hitTestsFindTheNearestHandle() {
        val b = BoundsControl()
        val corner = box.corners[7]
        assertEquals(7, b.hitTest(box, corner + Vec3(0.01f, 0f, 0f))!!.index)
        assertNull(b.hitTest(box, box.centre))
        val ray = Ray3.of(Vec3(corner.x, corner.y, 0f), Vec3.FORWARD)
        val (h, t) = b.hitTest(box, ray)!!
        assertEquals(7, h.index) // corner 7 is the nearest along the ray (+z face)
        assertEquals(-corner.z, t, 1e-4f)
    }

    @Test fun cornerDragScalesAboutTheCentre() {
        val c = box.centre
        val corner = box.corners[7]
        assertEquals(2f, BoundsControl.scaleDrag(c, corner, c + (corner - c) * 2f, 1f), 1e-4f)
        assertEquals(4f, BoundsControl.scaleDrag(c, corner, c + (corner - c) * 10f, 1f), 1e-4f)
        assertEquals(0.25f, BoundsControl.scaleDrag(c, corner, c + (corner - c) * 0.01f, 1f), 1e-4f)
    }

    @Test fun edgeDragTurnsAboutTheAxis() {
        val c = Vec3.ZERO
        val turn = BoundsControl.rotateDrag(c, Vec3.UP, Vec3(1f, 0.3f, 0f), Vec3(0f, -0.2f, -1f))
        // From +X to -Z about +Y is a quarter turn to the left.
        assertSameRotation(Quat.axisAngle(Vec3.UP, deg(90f)), turn)
    }

    @Test fun dragRunsFromBeginToEnd() {
        val b = BoundsControl().apply { visible = true }
        val handle = b.handles(box).first { it.index == 7 }
        b.begin(handle, handle.position, transform)
        val c = box.centre
        val t = b.drag(c + (handle.position - c) * 1.5f)
        assertEquals(1.5f, t.scale, 1e-4f)
        assertVec(transform.pose.position, t.pose.position)
        b.end()
        assertNull(b.active)

        val edge = b.handles(box).first { it.kind == BoundsHandleKind.ROTATE && it.axis.y > 0.9f }
        b.begin(edge, edge.position, transform)
        val from = edge.position - c
        val turned = b.drag(c + Quat.axisAngle(Vec3.UP, deg(30f)).rotate(from))
        assertSameRotation(Quat.axisAngle(Vec3.UP, deg(30f)), turned.pose.rotation)
        assertEquals(1f, turned.scale)
    }
}
