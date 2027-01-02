// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.ui.graphics.Color
import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.EntityHighlight
import com.datamesh.xr.toolkit.solvers.HighlightFrame
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A highlight's line as a glTF model ([xrHighlightGlb]) and its captions on panels of their own ([xrHighlightCaptions]). */
class HighlightModelTest {
    private val eye = Vec3(0f, 1.6f, 0f)
    private val red = Color(0xFFE5484D)

    private fun fix(distanceM: Float, extentM: Float, confidence: FixConfidence = FixConfidence.LOCKED) =
        EntityFix(Pose3(Vec3(0f, 1.0f, -distanceM)), Vec3(extentM, extentM * 0.66f, extentM * 0.6f), confidence, 0L)

    private fun frame(f: EntityFix) = HighlightFrame.of(eye, f)!!

    /** The rounded rectangle's signed distance (negative inside) at (x, y), for a frame [w] x [h] with corners [r]. */
    private fun sdf(x: Float, y: Float, w: Float, h: Float, r: Float): Float {
        val qx = abs(x) - (w / 2 - r)
        val qy = abs(y) - (h / 2 - r)
        val outside = hypot(max(qx, 0f), max(qy, 0f))
        return outside + min(max(qx, qy), 0f) - r
    }

    /** The glb's JSON chunk and its binary chunk, after checking the header. */
    private fun chunks(glb: ByteArray): Pair<String, ByteBuffer> {
        val b = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(GlbWriter.Magic, b.int)
        assertEquals(2, b.int)
        assertEquals(glb.size, b.int)
        val jsonLen = b.int
        assertEquals(GlbWriter.JsonChunk, b.int)
        assertEquals(0, jsonLen % 4)
        val json = String(glb, 20, jsonLen, Charsets.UTF_8)
        b.position(20 + jsonLen)
        val binLen = b.int
        assertEquals(GlbWriter.BinChunk, b.int)
        assertEquals(glb.size, 28 + jsonLen + binLen)
        val bin = ByteBuffer.wrap(glb, 28 + jsonLen, binLen).slice().order(ByteOrder.LITTLE_ENDIAN)
        return json to bin
    }

    @Test fun theGlbIsWellFormedAndItsIndicesInRange() {
        val h = EntityHighlight.of(HighlightStyle.GLOW, fix(5f, 1.3f))
        val glb = xrHighlightGlb(h, frame(fix(5f, 1.3f)), red)!!
        val (json, bin) = chunks(glb)
        assertTrue(json.contains("\"KHR_materials_unlit\""))
        assertEquals("three bands for a glow", 3, Regex("\"POSITION\"").findAll(json).count())
        assertEquals("the faint ones blended", 2, Regex("\"alphaMode\":\"BLEND\"").findAll(json).count())
        // Every index accessor points inside its position accessor.
        val counts = Regex("\"count\":(\\d+)").findAll(json).map { it.groupValues[1].toInt() }.toList()
        val offsets = Regex("\"byteOffset\":(\\d+)").findAll(json).map { it.groupValues[1].toInt() }.toList()
        for (p in 0 until 3) {
            val vertices = counts[2 * p]
            val indices = counts[2 * p + 1]
            assertEquals(0, indices % 3)
            for (k in 0 until indices) {
                val i = bin.getShort(offsets[2 * p + 1] + 2 * k).toInt() and 0xFFFF
                assertTrue("index $i of $vertices", i < vertices)
            }
        }
    }

    @Test fun theLineRunsAlongTheFrameAtHalfItsWidth() {
        val f = fix(5f, 1.3f)
        val fr = frame(f)
        val h = EntityHighlight.of(HighlightStyle.OUTLINE, f)
        val parts = highlightParts(h, fr, red, DefaultStrokeDeg, DefaultCornerDeg)
        assertEquals(1, parts.size)
        val half = fr.sizeForAngleM(DefaultStrokeDeg) / 2
        val r = min(fr.sizeForAngleM(DefaultCornerDeg), min(fr.widthM, fr.heightM) / 2)
        val p = parts[0].positions
        for (v in 0 until parts[0].vertexCount) {
            val d = abs(sdf(p[3 * v], p[3 * v + 1], fr.widthM, fr.heightM, r))
            // On the frame, half the line's width either side (a mitre at a corner's steps a hair more).
            assertEquals("vertex $v", half, d, half * 0.02f)
            assertEquals(0f, p[3 * v + 2], 0f)
        }
        // The colour is the linear form of the sRGB one.
        assertTrue(parts[0].red > 0.7f && parts[0].green < 0.1f)
    }

    @Test fun aGlowIsThreeBandsTheLineOnTop() {
        val f = fix(5f, 1.3f)
        val parts = highlightParts(EntityHighlight.of(HighlightStyle.GLOW, f), frame(f), red, DefaultStrokeDeg, DefaultCornerDeg)
        assertEquals(listOf(0.12f, 0.25f, 1f), parts.map { it.alpha })
        // Each band nearer the eye than the one under it, and wider ones under narrower ones.
        val z = parts.map { it.positions[2] }
        assertTrue(z[0] < z[1] && z[1] < z[2])
        val widths = parts.map { part -> (0 until part.vertexCount).maxOf { abs(part.positions[3 * it]) } }
        assertTrue("$widths", widths[0] > widths[1] && widths[1] > widths[2])
    }

    @Test fun anApproximateFixIsDashedRoundTheWholeFrame() {
        val f = fix(5f, 1.3f, FixConfidence.APPROXIMATE)
        val fr = frame(f)
        val parts = highlightParts(EntityHighlight.of(HighlightStyle.OUTLINE, f), fr, red, DefaultStrokeDeg, DefaultCornerDeg)
        val solid = highlightParts(EntityHighlight.of(HighlightStyle.OUTLINE, fix(5f, 1.3f)), fr, red, DefaultStrokeDeg, DefaultCornerDeg)
        // Dashes: separate runs of quads, at least eight, covering about on / (on + off) of the line.
        val quads = parts[0].indices.size / 6
        val runs = countRuns(parts[0])
        assertTrue("$runs dashes", runs >= 8)
        val covered = area(parts[0]) / area(solid[0])
        assertTrue("$covered of the line drawn", covered in 0.5f..0.7f)
        assertTrue(quads > runs)
    }

    @Test fun nothingIsDrawnForALostFixOrNoStyle() {
        val f = fix(5f, 1.3f)
        assertNull(xrHighlightGlb(EntityHighlight.of(HighlightStyle.NONE, f), frame(f), red))
        assertNull(xrHighlightGlb(EntityHighlight.of(HighlightStyle.OUTLINE, fix(5f, 1.3f, FixConfidence.LOST)), frame(f), red))
    }

    @Test fun aSmallPartsLineStaysASmallRoundedRectangle() {
        // A sensor 0.1 m across at 6 m: the corners are never rounder than half the frame, and the line is on it.
        val f = fix(6f, 0.1f)
        val fr = frame(f)
        val parts = highlightParts(EntityHighlight.of(HighlightStyle.GLOW, f), fr, red, DefaultStrokeDeg, DefaultCornerDeg)
        val reach = HighlightGeometry(fr, EntityHighlight.of(HighlightStyle.GLOW, f), DefaultStrokeDeg, DefaultCaptionDeg).haloM
        for (part in parts) for (v in 0 until part.vertexCount) {
            assertTrue(abs(part.positions[3 * v]) <= fr.widthM / 2 + reach * 1.2f)
            assertTrue(abs(part.positions[3 * v + 1]) <= fr.heightM / 2 + reach * 1.2f)
        }
    }

    @Test fun anApproximateCaptionSitsBelowTheLineInsideALargeFrame() {
        val f = fix(5f, 1.3f, FixConfidence.APPROXIMATE)
        val h = EntityHighlight.of(HighlightStyle.OUTLINE, f)
        val panel = xrHighlightPanel(frame(f), h)
        val caps = xrHighlightCaptions(panel, h)
        assertEquals(1, caps.size)
        val c = caps[0]
        assertTrue(c.below)
        val dy = c.pose.position.y - panel.pose.position.y
        assertTrue("below the centre", dy < 0f)
        assertTrue("inside the frame", -dy + c.heightM / 2 < panel.frame.heightM / 2)
        assertTrue("narrower than the frame", c.widthM < panel.frame.widthM)
        assertEquals(panel.frame.sizeForAngleM(DefaultCaptionDeg), c.textM, 1e-6f)
    }

    @Test fun aSmallPartsCaptionsGoOutsideItsFrame() {
        val f = fix(6f, 0.1f, FixConfidence.APPROXIMATE)
        val h = EntityHighlight.of(HighlightStyle.OUTLINE, f)
        val panel = xrHighlightPanel(frame(f), h, topCaption = "Cutaway model, not to scale")
        assertTrue(panel.captionsOutside)
        val caps = xrHighlightCaptions(panel, h, topCaption = "Cutaway model, not to scale")
        assertEquals(2, caps.size)
        val below = caps.single { it.below }
        val above = caps.single { !it.below }
        val half = panel.frame.heightM / 2
        assertTrue(panel.pose.position.y - below.pose.position.y - below.heightM / 2 > half)
        assertTrue(above.pose.position.y - panel.pose.position.y - above.heightM / 2 > half)
        // Both within the panel xrHighlightPanel sized for them.
        for (c in caps) assertTrue(abs(c.pose.position.y - panel.pose.position.y) + c.heightM / 2 <= panel.heightM / 2 + 1e-5f)
    }

    @Test fun aLockedFixWithoutATopCaptionHasNoCaptionPanel() {
        val f = fix(5f, 1.3f)
        val h = EntityHighlight.of(HighlightStyle.GLOW, f)
        assertTrue(xrHighlightCaptions(xrHighlightPanel(frame(f), h), h).isEmpty())
    }

    /** The number of separate runs of quads (dashes) in [part]: a run breaks where a quad does not share an edge with the last. */
    private fun countRuns(part: GlbWriter.Part): Int {
        val idx = part.indices
        var runs = 0
        var lastEnd = -1
        for (q in 0 until idx.size / 6) {
            val a = idx[6 * q]
            if (a != lastEnd) runs++
            lastEnd = a + 2
        }
        return runs
    }

    /** The area of [part]'s triangles. */
    private fun area(part: GlbWriter.Part): Float {
        val p = part.positions
        var sum = 0.0
        for (t in 0 until part.indices.size / 3) {
            val (a, b, c) = Triple(part.indices[3 * t], part.indices[3 * t + 1], part.indices[3 * t + 2])
            val ux = p[3 * b] - p[3 * a]; val uy = p[3 * b + 1] - p[3 * a + 1]
            val vx = p[3 * c] - p[3 * a]; val vy = p[3 * c + 1] - p[3 * a + 1]
            sum += abs(ux * vy - uy * vx) / 2.0
        }
        return sqrt(sum * sum).toFloat()
    }
}
