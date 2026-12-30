// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pump model (and the pad) stay small (binary assets are kept under 2 MB) and is a binary glTF 2.0 with PBR materials. */
class PumpModelTest {
    private val file = File("src/main/assets/${PumpLayout.Asset}")

    private val pad = File("src/main/assets/${PumpLayout.PadAsset}")

    @Test fun underTwoMegabytes() {
        assertTrue("${file.length()} bytes", file.length() in 1L until 2L * 1024 * 1024)
        assertTrue("${pad.length()} bytes", pad.length() in 1L until 256L * 1024)
    }

    @Test fun aGlb2WithTexturedPbrMaterials() {
        check(file)
        check(pad)
    }

    private fun check(file: File) {
        val bytes = file.readBytes()
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46546C67, b.getInt(0))   // "glTF"
        assertEquals(2, b.getInt(4))
        assertEquals(bytes.size, b.getInt(8))
        val jsonLength = b.getInt(12)
        val json = String(bytes, 20, jsonLength)
        assertTrue(json.contains("\"metallicRoughnessTexture\""))
        assertTrue(json.contains("\"normalTexture\""))
        assertTrue(json.contains("image/jpeg"))
    }
}
