// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The 3D model's asset and where it is placed. SceneCore itself needs a headset, so this checks the inputs. */
class AssemblyTest {
    private val bounds = Assembly.Bounds

    @Test fun theAssetIsABinaryGltf2() {
        val file = File("src/main/assets/${Assembly.Asset}")
        assertTrue("${file.absolutePath} is missing", file.isFile)
        val header = ByteBuffer.wrap(file.readBytes(), 0, 12).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("magic", 0x46546C67, header.int) // "glTF"
        assertEquals("version", 2, header.int)
        assertEquals("length", file.length(), header.int.toLong())
    }

    @Test fun theModelIsWithinReachBesideTheLineOfSightAndUpright() {
        val head = Pose3(Vec3(0.3f, 1.6f, -0.2f), Quat.axisAngle(Vec3.UP, 0.7f)) // turned left, not at the origin
        val pose = Assembly.pose(head, bounds)
        val centre = pose.transformPoint(bounds.centre)

        val local = head.inverseTransformPoint(centre)
        assertTrue("in front: $local", local.z < 0f)
        assertTrue("to the right: $local", local.x > 0f)
        assertTrue("below the eye: $local", centre.y < head.position.y)
        val reach = centre.distanceTo(head.position)
        assertTrue("about arm's reach: $reach m", reach in 0.5f..0.75f)
        assertEquals("upright", 1f, pose.up.dot(Vec3.UP), 1e-4f)
    }

    @Test fun aLookDownDoesNotTiltOrSinkTheModel() {
        val level = Pose3(Vec3(0f, 1.6f, 0f))
        val down = Pose3(Vec3(0f, 1.6f, 0f), Quat.axisAngle(Vec3.RIGHT, -0.6f))
        val a = Assembly.pose(level, bounds)
        val b = Assembly.pose(down, bounds)
        assertEquals(0f, a.position.distanceTo(b.position), 1e-4f)
        assertEquals(1f, b.up.dot(Vec3.UP), 1e-4f)
    }

    @Test fun theBoundsAreTheVicesBox() {
        assertEquals(0.17f, bounds.halfExtents.x * 2, 1e-3f)
        assertEquals("the origin is at the bottom of the base", bounds.halfExtents.y, bounds.centre.y, 1e-4f)
    }
}
