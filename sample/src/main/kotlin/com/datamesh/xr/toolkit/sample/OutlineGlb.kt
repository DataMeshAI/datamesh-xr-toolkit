// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import com.datamesh.xr.toolkit.math.Vec3
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/**
 * Small glTF models made in code: the twelve edges of a box as thin bars, for drawing a model's bounds. A binary glTF
 * (GLB) with one mesh, flat normals and one unlit-looking material (its colour also emitted, so it reads on an additive
 * display). Pure Kotlin: the unit tests parse what it writes.
 */
internal object OutlineGlb {
    /**
     * The edges of a box of [halfExtents] (metres), centred on the origin, as bars [thicknessM] thick, coloured
     * [rgba] (0xRRGGBBAA).
     */
    fun box(halfExtents: Vec3, thicknessM: Float, rgba: Long): ByteArray {
        val h = halfExtents; val t = thicknessM / 2
        val bars = ArrayList<Pair<Vec3, Vec3>>(12) // centre, half size
        for (a in -1..1 step 2) for (b in -1..1 step 2) {
            bars += Vec3(0f, a * h.y, b * h.z) to Vec3(h.x + t, t, t) // along x
            bars += Vec3(a * h.x, 0f, b * h.z) to Vec3(t, h.y + t, t) // along y
            bars += Vec3(a * h.x, b * h.y, 0f) to Vec3(t, t, h.z + t) // along z
        }
        return cuboids(bars, rgba)
    }

    /**
     * A flat, nearly round dot 1 m across in the XY plane (an octagon made of three overlapping tiles, 2 % thick),
     * coloured [rgba], to be scaled to size: the sample's cursor on a 3D model. A glTF model, not a panel: the system's
     * ray passes through it (it has no `InteractableComponent`), so the cursor never catches the ray it marks.
     */
    fun dot(rgba: Long): ByteArray {
        val r = 0.5f; val t = 0.01f; val s = 0.2071f // half the octagon's side, for a radius of 0.5
        return cuboids(listOf(Vec3.ZERO to Vec3(r, s, t), Vec3.ZERO to Vec3(s, r, t), Vec3.ZERO to Vec3(0.354f, 0.354f, t)), rgba)
    }

    /** One mesh of axis-aligned cuboids (centre, half size), each face with its own four vertices and normal. */
    fun cuboids(boxes: List<Pair<Vec3, Vec3>>, rgba: Long): ByteArray {
        val positions = ArrayList<Float>(); val normals = ArrayList<Float>(); val indices = ArrayList<Int>()
        for ((c, s) in boxes) for (axis in 0..2) for (sign in -1..1 step 2) {
            // The face's normal along [axis]; u and v span it, counter-clockwise seen from outside.
            val n = FloatArray(3).also { it[axis] = sign.toFloat() }
            val u = FloatArray(3).also { it[(axis + 1) % 3] = 1f }
            val v = FloatArray(3).also { it[(axis + 2) % 3] = 1f }
            val base = positions.size / 3
            for ((du, dv) in listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)) {
                val p = FloatArray(3) { i -> n[i] + u[i] * du + v[i] * dv }
                positions += c.x + p[0] * s.x; positions += c.y + p[1] * s.y; positions += c.z + p[2] * s.z
                normals += n[0]; normals += n[1]; normals += n[2]
            }
            // u x v = +n, so (0, 1, 2) winds counter-clockwise from outside on the + face; the - face is reversed.
            if (sign > 0) indices += listOf(base, base + 1, base + 2, base, base + 2, base + 3)
            else indices += listOf(base, base + 2, base + 1, base, base + 3, base + 2)
        }
        return glb(positions.toFloatArray(), normals.toFloatArray(), indices.toIntArray(), rgba)
    }

    private fun glb(positions: FloatArray, normals: FloatArray, indices: IntArray, rgba: Long): ByteArray {
        val count = positions.size / 3
        val bin = ByteBuffer.allocate(positions.size * 4 + normals.size * 4 + pad4(indices.size * 2)).order(ByteOrder.LITTLE_ENDIAN)
        positions.forEach { bin.putFloat(it) }
        normals.forEach { bin.putFloat(it) }
        indices.forEach { bin.putShort(it.toShort()) }
        while (bin.position() < bin.capacity()) bin.put(0)
        val min = FloatArray(3) { i -> (0 until count).minOf { positions[it * 3 + i] } }
        val max = FloatArray(3) { i -> (0 until count).maxOf { positions[it * 3 + i] } }
        val r = ((rgba shr 24) and 0xFF) / 255f; val g = ((rgba shr 16) and 0xFF) / 255f
        val b = ((rgba shr 8) and 0xFF) / 255f; val a = (rgba and 0xFF) / 255f
        fun f(x: Float) = String.format(Locale.ROOT, "%.6f", x)
        val pBytes = positions.size * 4; val nBytes = normals.size * 4; val iBytes = indices.size * 2
        val json = """{"asset":{"version":"2.0","generator":"datamesh-xr-toolkit sample"},"scene":0,"scenes":[{"nodes":[0]}],""" +
            """"nodes":[{"mesh":0}],"meshes":[{"primitives":[{"attributes":{"POSITION":0,"NORMAL":1},"indices":2,"material":0}]}],""" +
            """"materials":[{"pbrMetallicRoughness":{"baseColorFactor":[${f(r)},${f(g)},${f(b)},${f(a)}],"metallicFactor":0,"roughnessFactor":1},""" +
            """"emissiveFactor":[${f(r)},${f(g)},${f(b)}]${if (a < 1f) ""","alphaMode":"BLEND"""" else ""}}],""" +
            """"buffers":[{"byteLength":${bin.capacity()}}],"bufferViews":[""" +
            """{"buffer":0,"byteOffset":0,"byteLength":$pBytes,"target":34962},""" +
            """{"buffer":0,"byteOffset":$pBytes,"byteLength":$nBytes,"target":34962},""" +
            """{"buffer":0,"byteOffset":${pBytes + nBytes},"byteLength":$iBytes,"target":34963}],"accessors":[""" +
            """{"bufferView":0,"componentType":5126,"count":$count,"type":"VEC3","min":[${f(min[0])},${f(min[1])},${f(min[2])}],"max":[${f(max[0])},${f(max[1])},${f(max[2])}]},""" +
            """{"bufferView":1,"componentType":5126,"count":$count,"type":"VEC3"},""" +
            """{"bufferView":2,"componentType":5123,"count":${indices.size},"type":"SCALAR"}]}"""
        val jsonBytes = json.toByteArray(Charsets.UTF_8).let { j -> j + ByteArray(pad4(j.size) - j.size) { ' '.code.toByte() } }
        val out = ByteArrayOutputStream()
        fun u32(v: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        u32(0x46546C67); u32(2); u32(12 + 8 + jsonBytes.size + 8 + bin.capacity()) // "glTF", version 2, length
        u32(jsonBytes.size); u32(0x4E4F534A); out.write(jsonBytes) // "JSON"
        u32(bin.capacity()); u32(0x004E4942); out.write(bin.array()) // "BIN"
        return out.toByteArray()
    }

    private fun pad4(n: Int) = (n + 3) / 4 * 4
}
