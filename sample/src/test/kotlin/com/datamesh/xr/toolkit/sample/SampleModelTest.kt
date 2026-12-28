// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationTransform
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The sample's 3D model asset and the glTF made in code, read back as glTF: the bounds the pages lay out with are the
 * asset's own, the asset stays small, and the outline is a valid GLB of the box it was asked for. (Robolectric only
 * for org.json.)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SampleModelTest {
    /** A GLB's JSON chunk and binary chunk. */
    private fun read(bytes: ByteArray): Pair<JSONObject, ByteBuffer> {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("magic", 0x46546C67, b.getInt(0))
        assertEquals("version", 2, b.getInt(4))
        assertEquals("length", bytes.size, b.getInt(8))
        val jsonLength = b.getInt(12)
        assertEquals("JSON chunk", 0x4E4F534A, b.getInt(16))
        assertEquals("chunks are 4-byte aligned", 0, jsonLength % 4)
        val json = JSONObject(String(bytes, 20, jsonLength, Charsets.UTF_8))
        val binAt = 20 + jsonLength
        assertEquals("BIN chunk", 0x004E4942, b.getInt(binAt + 4))
        val bin = ByteBuffer.wrap(bytes, binAt + 8, b.getInt(binAt)).slice().order(ByteOrder.LITTLE_ENDIAN)
        return json to bin
    }

    /** The union of every POSITION accessor's min and max (nodes without transforms). */
    private fun positionBounds(json: JSONObject): Pair<Vec3, Vec3> {
        val nodes = json.getJSONArray("nodes")
        for (i in 0 until nodes.length()) {
            val n = nodes.getJSONObject(i)
            assertTrue("node $i has no transform", listOf("matrix", "translation", "rotation", "scale").none(n::has))
        }
        val lo = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
        val hi = floatArrayOf(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        val meshes = json.getJSONArray("meshes")
        val accessors = json.getJSONArray("accessors")
        for (m in 0 until meshes.length()) {
            val prims = meshes.getJSONObject(m).getJSONArray("primitives")
            for (p in 0 until prims.length()) {
                val a = accessors.getJSONObject(prims.getJSONObject(p).getJSONObject("attributes").getInt("POSITION"))
                for (i in 0..2) {
                    lo[i] = minOf(lo[i], a.getJSONArray("min").getDouble(i).toFloat())
                    hi[i] = maxOf(hi[i], a.getJSONArray("max").getDouble(i).toFloat())
                }
            }
        }
        return Vec3(lo[0], lo[1], lo[2]) to Vec3(hi[0], hi[1], hi[2])
    }

    private val asset = File("src/main/assets/${SampleModel.Asset}")

    @Test fun theAssetIsSmall() {
        assertTrue("${asset.length()} bytes", asset.length() in 1..2_000_000)
    }

    @Test fun theKnownBoundsAreTheAssets() {
        val (json, _) = read(asset.readBytes())
        val (lo, hi) = positionBounds(json)
        val b = SampleModel.Bounds
        assertVec(b.centre - b.halfExtents, lo)
        assertVec(b.centre + b.halfExtents, hi)
        // The origin is the middle of the base: the model stands where it is placed.
        assertEquals(0f, lo.y, 1e-4f)
        assertEquals(0f, b.centre.x, 1e-4f)
        assertEquals(0f, b.centre.z, 1e-4f)
        // No skin or animation: the bounds do not move.
        assertTrue(!json.has("skins") && !json.has("animations"))
    }

    @Test fun theOutlineIsAValidGlbOfTheBox() {
        val half = Vec3(0.085f, 0.061f, 0.043f)
        val t = 0.002f
        val (json, bin) = read(OutlineGlb.box(half, t, 0xFFC857FFL))
        val (lo, hi) = positionBounds(json)
        assertVec(Vec3(-half.x - t / 2, -half.y - t / 2, -half.z - t / 2), lo)
        assertVec(Vec3(half.x + t / 2, half.y + t / 2, half.z + t / 2), hi)
        val accessors = json.getJSONArray("accessors")
        val vertices = accessors.getJSONObject(0).getInt("count")
        assertEquals("12 bars, 6 faces of 4 vertices", 12 * 24, vertices)
        val indices = accessors.getJSONObject(2)
        assertEquals(12 * 36, indices.getInt("count"))
        val views = json.getJSONArray("bufferViews")
        val iView = views.getJSONObject(2)
        for (i in 0 until indices.getInt("count")) {
            val v = bin.getShort(iView.getInt("byteOffset") + 2 * i).toInt() and 0xFFFF
            assertTrue("index $i in range", v < vertices)
        }
        assertEquals(bin.capacity(), json.getJSONArray("buffers").getJSONObject(0).getInt("byteLength"))
        val color = json.getJSONArray("materials").getJSONObject(0).getJSONObject("pbrMetallicRoughness").getJSONArray("baseColorFactor")
        assertEquals(0xC8 / 255.0, color.getDouble(1), 1e-4)
    }

    @Test fun theOutlineFollowsTheModelsBounds() {
        // Drawn at the manipulated transform (the centre of the bounds), the outline's corners are the model's.
        val t = ManipulationTransform(Pose3(Vec3(0.3f, 1.2f, -0.6f), ModelTurn), 1.5f)
        val box = SampleModel.Bounds.box(t)
        val entity = SampleModel.Bounds.entityPose(t)
        val b = SampleModel.Bounds
        val lo = b.centre - b.halfExtents
        assertVec(entity.transformPoint(lo * t.scale), box.corners[0])
    }

    private fun assertVec(expected: Vec3, actual: Vec3) {
        assertEquals("x", expected.x, actual.x, 1e-4f)
        assertEquals("y", expected.y, actual.y, 1e-4f)
        assertEquals("z", expected.z, actual.z, 1e-4f)
    }
}
