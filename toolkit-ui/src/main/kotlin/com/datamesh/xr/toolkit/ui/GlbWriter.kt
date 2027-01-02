// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/**
 * A minimal glTF 2.0 binary (glb) writer (pure): one node, one mesh, one primitive per [Part], each with its own unlit
 * material (`KHR_materials_unlit`). Positions only, triangles, no textures: enough for flat coloured geometry such as a
 * highlight's line, written at run time so nothing binary ships with the library.
 */
internal object GlbWriter {
    /**
     * A primitive: [positions] (x, y, z per vertex, metres), [indices] (three per triangle, counter-clockwise seen
     * from the front), and its colour in linear RGB with [alpha] (blended when below 1). Double-sided.
     */
    class Part(val positions: FloatArray, val indices: IntArray, val red: Float, val green: Float, val blue: Float, val alpha: Float) {
        val vertexCount: Int get() = positions.size / 3
    }

    /** The glb of [parts]; parts without a triangle are left out. Null when none is left. */
    fun write(parts: List<Part>): ByteArray? {
        val kept = parts.filter { it.indices.size >= 3 && it.positions.size >= 9 }
        if (kept.isEmpty()) return null
        val bin = ArrayList<ByteArray>()
        val views = StringBuilder()
        val accessors = StringBuilder()
        val primitives = StringBuilder()
        val materials = StringBuilder()
        var offset = 0
        fun view(bytes: ByteArray, target: Int): Int {
            val i = bin.size
            if (views.isNotEmpty()) views.append(',')
            views.append("""{"buffer":0,"byteOffset":$offset,"byteLength":${bytes.size},"target":$target}""")
            bin += bytes
            offset += bytes.size
            return i
        }
        for ((p, part) in kept.withIndex()) {
            val pos = ByteBuffer.allocate(part.positions.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            part.positions.forEach { pos.putFloat(it) }
            val min = FloatArray(3) { Float.MAX_VALUE }
            val max = FloatArray(3) { -Float.MAX_VALUE }
            for (v in 0 until part.vertexCount) for (k in 0..2) {
                val c = part.positions[v * 3 + k]
                if (c < min[k]) min[k] = c
                if (c > max[k]) max[k] = c
            }
            val wide = part.vertexCount > 0xFFFF
            val idx = ByteBuffer.allocate(part.indices.size * (if (wide) 4 else 2)).order(ByteOrder.LITTLE_ENDIAN)
            part.indices.forEach { if (wide) idx.putInt(it) else idx.putShort(it.toShort()) }
            // Each view is a multiple of 4 bytes: floats always are, 16-bit indices are padded.
            val idxBytes = idx.array().let { it + ByteArray((4 - it.size % 4) % 4) }
            val pv = view(pos.array(), 34962)
            val iv = view(idxBytes, 34963)
            if (accessors.isNotEmpty()) accessors.append(',')
            accessors.append("""{"bufferView":$pv,"componentType":5126,"count":${part.vertexCount},"type":"VEC3",""")
            accessors.append(""""min":[${num(min[0])},${num(min[1])},${num(min[2])}],"max":[${num(max[0])},${num(max[1])},${num(max[2])}]},""")
            accessors.append("""{"bufferView":$iv,"componentType":${if (wide) 5125 else 5123},"count":${part.indices.size},"type":"SCALAR"}""")
            if (primitives.isNotEmpty()) primitives.append(',')
            primitives.append("""{"attributes":{"POSITION":${p * 2}},"indices":${p * 2 + 1},"material":$p}""")
            if (materials.isNotEmpty()) materials.append(',')
            val blend = if (part.alpha < 1f) ""","alphaMode":"BLEND"""" else ""
            materials.append("""{"pbrMetallicRoughness":{"baseColorFactor":[${num(part.red)},${num(part.green)},${num(part.blue)},${num(part.alpha)}],""")
            materials.append(""""metallicFactor":0,"roughnessFactor":1},"doubleSided":true$blend,"extensions":{"KHR_materials_unlit":{}}}""")
        }
        val json = """{"asset":{"version":"2.0","generator":"datamesh-xr-toolkit"},"extensionsUsed":["KHR_materials_unlit"],""" +
            """"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],"meshes":[{"primitives":[$primitives]}],""" +
            """"materials":[$materials],"buffers":[{"byteLength":$offset}],"bufferViews":[$views],"accessors":[$accessors]}"""
        val jsonBytes = json.toByteArray(Charsets.UTF_8).let { it + ByteArray((4 - it.size % 4) % 4) { 0x20 } }
        val total = 12 + 8 + jsonBytes.size + 8 + offset
        return ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(Magic); putInt(2); putInt(total)
            putInt(jsonBytes.size); putInt(JsonChunk); put(jsonBytes)
            putInt(offset); putInt(BinChunk); bin.forEach { put(it) }
        }.array()
    }

    private fun num(f: Float): String = if (f == f.toLong().toFloat() && kotlin.math.abs(f) < 1e7f) f.toLong().toString() else String.format(Locale.ROOT, "%.6g", f)

    const val Magic: Int = 0x46546C67
    const val JsonChunk: Int = 0x4E4F534A
    const val BinChunk: Int = 0x004E4942
}
