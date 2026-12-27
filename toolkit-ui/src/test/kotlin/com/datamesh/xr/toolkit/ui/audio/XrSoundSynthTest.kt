// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.audio

import kotlin.math.abs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XrSoundSynthTest {
    private val rate = 48_000

    @Test fun lengthsFollowTheDurations() {
        for (s in XrSound.entries) {
            val pcm = XrSoundSynth.pcm(s, rate)
            assertEquals(s.name, XrSoundSynth.durationMs(s) * rate / 1000, pcm.size)
            assertTrue("$s is short", XrSoundSynth.durationMs(s) in 20..200)
        }
    }

    @Test fun soundsStartAndEndSilentAndNeverClip() {
        for (s in XrSound.entries) {
            val pcm = XrSoundSynth.pcm(s, rate)
            assertTrue("$s starts silent", abs(pcm.first().toInt()) < 200)
            assertTrue("$s ends silent", abs(pcm.last().toInt()) < 200)
            val peak = pcm.maxOf { abs(it.toInt()) }
            assertTrue("$s audible: $peak", peak > 3_000)
            assertTrue("$s headroom: $peak", peak < Short.MAX_VALUE * 0.7)
        }
    }

    @Test fun deterministic() {
        for (s in XrSound.entries) assertArrayEquals(XrSoundSynth.pcm(s, rate), XrSoundSynth.pcm(s, rate))
    }

    /** Zero crossings per sample over [from, to): twice the frequency over the sample rate. */
    private fun crossings(pcm: ShortArray, from: Int, to: Int): Float =
        (from + 1 until to).count { (pcm[it - 1] < 0) != (pcm[it] < 0) }.toFloat() / (to - from)

    @Test fun toggleOnRisesAndToggleOffFalls() {
        val on = XrSoundSynth.pcm(XrSound.TOGGLE_ON, rate)
        val split = 55 * rate / 1000
        assertTrue(crossings(on, split, on.size) > crossings(on, 0, split) * 1.3f)
        val off = XrSoundSynth.pcm(XrSound.TOGGLE_OFF, rate)
        assertTrue(crossings(off, 0, split) > crossings(off, split, off.size) * 1.3f)
    }

    @Test fun pressIsLowerThanRelease() {
        val press = XrSoundSynth.pcm(XrSound.PRESS, rate)
        val release = XrSoundSynth.pcm(XrSound.RELEASE, rate)
        assertTrue(crossings(press, 0, press.size) < crossings(release, 0, release.size))
    }
}
