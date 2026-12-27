// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input.recording

import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import java.io.StringReader
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Synthetic frames shared by the recording tests: every joint at a different, non-round pose. */
internal object Frames {
    fun hand(side: HandSide, tracked: Boolean = true, seed: Float = 0f): HandFrame =
        HandFrame(side, tracked, HandJoint.entries.associateWith { j ->
            val k = j.ordinal + seed
            Pose3(
                Vec3(0.1234567f + k * 0.0071f, 1.2f - k * 0.0033f, -0.35f - k * 0.0011f),
                Quat.axisAngle(Vec3(0.3f, 1f, -0.2f + k * 0.01f), 0.1f * k),
            )
        })

    fun frame(timeMs: Long, seed: Float = 0f): HandsFrame = HandsFrame(
        left = hand(HandSide.LEFT, seed = seed),
        right = hand(HandSide.RIGHT, tracked = false, seed = seed + 0.5f),
        head = Pose3(Vec3(0.01f, 1.6f, 0.02f), Quat.axisAngle(Vec3.UP, 0.2f + seed * 0.01f)),
        timeMs = timeMs,
    )
}

class HandRecordingTest {
    private fun assertPose(what: String, a: Pose3?, b: Pose3?) {
        if (a == null || b == null) { assertEquals(what, a, b); return }
        val dp = a.position.distanceTo(b.position)
        assertTrue("$what position off by $dp m", dp <= 0.0001f)
        val q = listOf(a.rotation.x - b.rotation.x, a.rotation.y - b.rotation.y, a.rotation.z - b.rotation.z, a.rotation.w - b.rotation.w)
        assertTrue("$what rotation off by $q", q.all { abs(it) <= 0.00006f })
    }

    private fun assertFrame(a: HandsFrame, b: HandsFrame) {
        assertEquals(a.timeMs, b.timeMs)
        assertPose("head", a.head, b.head)
        for (side in HandSide.entries) {
            val ha = a.hand(side); val hb = b.hand(side)
            if (ha == null || hb == null) { assertEquals(ha, hb); continue }
            assertEquals(ha.tracked, hb.tracked)
            assertEquals(ha.joints.keys, hb.joints.keys)
            for (j in ha.joints.keys) assertPose("$side $j", ha[j], hb[j])
        }
    }

    @Test fun roundTripKeepsFramesToTheStatedPrecision() {
        val rec = HandRecording(listOf(Frames.frame(0), Frames.frame(33, 1f), Frames.frame(66, 2f)))
        val back = HandRecording.parse(rec.toText())
        assertEquals(3, back.frames.size)
        rec.frames.zip(back.frames).forEach { (a, b) -> assertFrame(a, b) }
    }

    @Test fun writingWhatWasReadGivesTheSameText() {
        val text = HandRecording(listOf(Frames.frame(0), Frames.frame(40, 3f))).toText()
        assertEquals(text, HandRecording.parse(text).toText())
        assertEquals(text, HandRecording.read(StringReader(text)).toText())
    }

    @Test fun formatIsOneHeaderAndOneLinePerFrame() {
        val text = HandRecording(listOf(Frames.frame(0), Frames.frame(33))).toText()
        val lines = text.trimEnd().lines()
        assertEquals(3, lines.size)
        assertEquals("""{"format":"datamesh-xr-hands","version":1,"position":"mm","rotation":"xyzw"}""", lines[0])
        assertTrue(lines[1], lines[1].startsWith("""{"t":0,"head":[10,1600,20,0,0.0998,0,0.995],"left":{"tracked":true,"joints":[[123.5,1200,-350,"""))
        assertTrue(lines[2], """"right":{"tracked":false,"joints":[[""" in lines[2])
    }

    @Test fun absentHandsHeadAndJointsRoundTrip() {
        val partial = HandFrame(HandSide.RIGHT, true, mapOf(HandJoint.INDEX_TIP to Pose3(Vec3(0f, 1f, -0.3f))))
        val rec = HandRecording(listOf(
            HandsFrame(timeMs = 5),
            HandsFrame(left = HandFrame(HandSide.LEFT, false, emptyMap()), right = partial, timeMs = 10),
        ))
        val text = rec.toText()
        assertTrue(text, """{"t":5,"head":null,"left":null,"right":null}""" in text)
        assertTrue(text, """"left":{"tracked":false,"joints":[]}""" in text)
        val back = HandRecording.parse(text)
        assertNull(back.frames[0].left)
        assertNull(back.frames[0].head)
        assertEquals(emptyMap<HandJoint, Pose3>(), back.frames[1].left!!.joints)
        assertEquals(setOf(HandJoint.INDEX_TIP), back.frames[1].right!!.joints.keys)
    }

    @Test fun negativeAndSmallNumbersAreWrittenWithoutLocaleOrExponent() {
        val f = HandsFrame(head = Pose3(Vec3(-0.00004f, -0.00006f, 0.0000001f), Quat(-0.00004f, -0.12346f, 0.5f, 1f)))
        val line = HandRecording(listOf(f)).toText().lines()[1]
        assertTrue(line, line.startsWith("""{"t":0,"head":[0,-0.1,0,0,-0.1235,0.5,1]"""))
    }

    @Test fun blankLinesAndUnknownKeysAreIgnored() {
        val text = """
            {"format":"datamesh-xr-hands","version":1,"position":"mm","rotation":"xyzw","note":"x"}

            {"t":7,"head":null,"left":null,"right":null,"extra":[1,{"a":true}]}
        """.trimIndent()
        assertEquals(7L, HandRecording.parse(text).frames.single().timeMs)
    }

    @Test fun badInputNamesTheLine() {
        fun expect(text: String, fragment: String) {
            try { HandRecording.parse(text); fail("parsed: $text") } catch (e: IllegalArgumentException) {
                assertTrue("${e.message} should mention $fragment", fragment in e.message!!)
            }
        }
        val header = """{"format":"datamesh-xr-hands","version":1}"""
        expect("", "no header")
        expect("""{"format":"other","version":1}""", "not a hand recording")
        expect("""{"format":"datamesh-xr-hands","version":2}""", "newer")
        expect("$header\n{\"t\":1,\"left\":{\"tracked\":true,\"joints\":[[1,2,3]]}}", "line 2")
        expect("$header\n{\"t\":1,\"head\":[1,2,3,0,0,0]}", "7")
        expect("$header\n{\"head\":null}", "time")
        expect("$header\n{\"t\":1", "line 2")
        expect("$header\n{\"t\":5}\n{\"t\":4}", "back in time")
    }

    @Test fun frameAtHoldsTheLastFrameAtOrBeforeTheTime() {
        val rec = HandRecording(listOf(Frames.frame(100), Frames.frame(133, 1f), Frames.frame(166, 2f)))
        assertEquals(66L, rec.durationMs)
        assertSame(rec.frames[0], rec.frameAt(-10))
        assertSame(rec.frames[0], rec.frameAt(0))
        assertSame(rec.frames[0], rec.frameAt(32))
        assertSame(rec.frames[1], rec.frameAt(33))
        assertSame(rec.frames[2], rec.frameAt(66))
        assertSame(rec.frames[2], rec.frameAt(10_000))
    }

    @Test fun frameAtWrapsWhenLooping() {
        val rec = HandRecording(listOf(Frames.frame(0), Frames.frame(30, 1f), Frames.frame(60, 2f)))
        assertEquals(90L, rec.loopPeriodMs)
        assertSame(rec.frames[2], rec.frameAt(89, loop = true))
        assertSame(rec.frames[0], rec.frameAt(90, loop = true))
        assertSame(rec.frames[1], rec.frameAt(125, loop = true))
        assertSame(rec.frames[2], rec.frameAt(-1, loop = true))
    }

    @Test fun emptyRecordingGivesEmptyFrames() {
        val rec = HandRecording.parse(HandRecording(emptyList()).toText())
        assertEquals(0, rec.frames.size)
        assertEquals(HandsFrame.EMPTY, rec.frameAt(50, loop = true))
    }
}
