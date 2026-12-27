// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Velocity tracking, decay and overscroll of [FlickScroller] on a virtual clock. */
class FlickScrollerTest {
    /** Drags from [from] by [perStep] px every 16 ms for [steps] steps, stepping the scroller too; returns the scroll. */
    private fun FlickScroller.dragBy(from: Float, perStep: Float, steps: Int, t0: Long = 0L, back: Boolean = true, fwd: Boolean = true): Pair<Float, Long> {
        var t = t0; var y = from; var total = 0f
        press(y, t); step(t, back, fwd)
        repeat(steps) { t += 16; y += perStep; drag(y, t); total += step(t, back, fwd) }
        return total to t
    }

    private fun FlickScroller.glide(from: Long, back: Boolean = true, fwd: Boolean = true): Pair<Float, Long> {
        var t = from; var total = 0f
        while (moving && t < from + 10_000) { t += 16; total += step(t, back, fwd) }
        return total to t
    }

    @Test fun dragScrollsOppositeToThePointer() {
        val f = FlickScroller()
        val (scrolled, _) = f.dragBy(500f, -10f, 10)
        assertEquals(100f, scrolled, 1e-3f)
    }

    @Test fun releaseVelocityComesFromTheLastSamples() {
        val f = FlickScroller()
        val (_, t) = f.dragBy(500f, -16f, 10) // 1000 px/s upward pointer: content scrolls forward
        f.release(t)
        assertEquals(1000f, f.velocity, 1f)
        assertTrue(f.moving)
    }

    @Test fun glideDecaysExponentiallyAndStops() {
        val cfg = FlickConfig(decayHalfLifeMs = 100f)
        val f = FlickScroller(cfg)
        val (_, t) = f.dragBy(500f, -16f, 10)
        f.release(t)
        f.step(t)
        val v0 = f.velocity
        f.step(t + 100)
        assertEquals(v0 / 2f, f.velocity, v0 * 0.02f)
        val (distance, end) = f.glide(t + 100)
        // The rest of the glide covers about v * halfLife / ln 2.
        assertEquals(v0 / 2f * 0.1f / 0.693f, distance, 15f)
        assertFalse(f.moving)
        assertTrue(end < t + 2_000)
    }

    @Test fun slowReleaseDoesNotGlide() {
        val f = FlickScroller()
        val (_, t) = f.dragBy(500f, -1f, 10) // about 60 px/s
        f.release(t)
        assertEquals(0f, f.velocity)
        assertFalse(f.moving)
    }

    @Test fun pauseBeforeReleaseKillsTheFlick() {
        val f = FlickScroller()
        val (_, t) = f.dragBy(500f, -16f, 10)
        f.drag(340f, t + 300) // held still for 300 ms
        f.release(t + 300)
        assertEquals(0f, f.velocity)
    }

    @Test fun releaseSpeedIsCapped() {
        val f = FlickScroller(FlickConfig(maxFlickVelocity = 2_000f))
        val (_, t) = f.dragBy(500f, -200f, 5)
        f.release(t)
        assertEquals(2_000f, f.velocity, 1e-3f)
    }

    @Test fun dragPastTheEndOverscrollsWithResistanceAndSpringsBack() {
        val f = FlickScroller(FlickConfig(maxOverscroll = 80f))
        val (scrolled, t) = f.dragBy(500f, -20f, 20, fwd = false)
        assertEquals(0f, scrolled)
        assertTrue(f.overscroll > 40f)
        assertTrue(f.overscroll <= 80f)
        f.release(t)
        f.glide(t, fwd = false)
        assertEquals(0f, f.overscroll)
    }

    @Test fun glideStopsAtTheEnd() {
        val f = FlickScroller()
        val (_, t) = f.dragBy(500f, -16f, 10)
        f.release(t)
        f.step(t + 16, canScrollBack = true, canScrollForward = false)
        assertEquals(0f, f.velocity)
    }

    @Test fun stopEndsEverything() {
        val f = FlickScroller()
        val (_, t) = f.dragBy(500f, -16f, 10)
        f.release(t)
        f.stop()
        assertFalse(f.moving)
        assertEquals(0f, f.step(t + 16))
    }
}
