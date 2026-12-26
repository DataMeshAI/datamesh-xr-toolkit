// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import com.datamesh.xr.toolkit.input.PressPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PokeStateMachineTest {
    // Two buttons side by side, 3 cm square, 1 cm apart.
    private val buttons = listOf(PokeButton(RectM(-0.035f, -0.015f, -0.005f, 0.015f)), PokeButton(RectM(0.005f, -0.015f, 0.035f, 0.015f)))
    private val a = Vec3(-0.02f, 0f, 0f)
    private val b = Vec3(0.02f, 0f, 0f)
    private fun at(p: Vec3, z: Float) = Vec3(p.x, p.y, z)

    /** Runs [zs] over button [p] 20 ms apart from [t0]; returns the clicks seen and the last result. */
    private fun PokeStateMachine.run(p: Vec3, zs: List<Float>, t0: Long = 0, bs: List<PokeButton> = buttons): Pair<List<Int>, PokeResult> {
        val clicks = mutableListOf<Int>(); var last: PokeResult? = null
        zs.forEachIndexed { i, z -> last = update(at(p, z), bs, t0 + i * 20L).also { r -> r.clicked?.let(clicks::add) } }
        return clicks to last!!
    }

    private val press = listOf(0.08f, 0.04f, 0.01f, -0.004f, -0.01f, -0.012f, -0.006f, -0.002f, 0.01f)

    @Test fun nearGlowsWithProximity() {
        val m = PokeStateMachine()
        assertEquals(PressPhase.IDLE, m.update(at(a, 0.08f), buttons, 0).visuals[0].phase)
        val v = m.update(at(a, 0.02f), buttons, 20).visuals
        assertEquals(PressPhase.NEAR, v[0].phase); assertEquals(0.6f, v[0].proximity, 1e-4f); assertEquals(0f, v[0].depth)
        assertEquals(PressPhase.IDLE, v[1].phase)
    }

    @Test fun pressThenReleaseClicksOnce() {
        val m = PokeStateMachine()
        val seen = mutableListOf<PressPhase>(); val clicks = mutableListOf<Int>()
        press.forEachIndexed { i, z ->
            val r = m.update(at(a, z), buttons, i * 20L)
            seen += r.visuals[0].phase; r.clicked?.let(clicks::add)
            if (z == -0.004f) assertEquals(1f / 3, r.visuals[0].depth, 1e-4f)
        }
        assertEquals(listOf(0), clicks)
        // Latched at depth ≥ 0.6 (z = −0.01), still pressed at depth 0.5 (z = −0.006), clicked at depth 0.17 (z = −0.002).
        assertEquals(PressPhase.PRESSED, seen[4]); assertEquals(PressPhase.PRESSED, seen[6]); assertEquals(PressPhase.NEAR, seen[7])
    }

    @Test fun clickComesOnReleaseNotOnPress() {
        val m = PokeStateMachine()
        val (clicks, last) = m.run(a, listOf(0.02f, -0.012f, -0.012f, -0.012f))
        assertEquals(emptyList<Int>(), clicks); assertEquals(PressPhase.PRESSED, last.visuals[0].phase)
        assertEquals(0, m.update(at(a, 0.01f), buttons, 200).clicked)
    }

    @Test fun shallowPushDoesNotClick() {
        val (clicks, _) = PokeStateMachine().run(a, listOf(0.02f, -0.005f, -0.006f, 0.01f))
        assertEquals(emptyList<Int>(), clicks)
    }

    @Test fun slidingOffWhilePressedCancels() {
        val m = PokeStateMachine()
        m.run(a, listOf(0.02f, -0.012f))
        // Slides sideways onto button b still pushed in, then backs out: no click anywhere.
        val r1 = m.update(at(b, -0.012f), buttons, 100)
        assertNull(r1.clicked); assertEquals(PressPhase.IDLE, r1.visuals[0].phase); assertEquals(PressPhase.IDLE, r1.visuals[1].phase)
        assertNull(m.update(at(b, 0.01f), buttons, 120).clicked)
    }

    @Test fun losingTheFingerCancels() {
        val m = PokeStateMachine()
        m.run(a, listOf(0.02f, -0.012f))
        assertNull(m.update(null, buttons, 100).clicked)
        assertNull(m.update(at(a, 0.01f), buttons, 120).clicked)
    }

    @Test fun entryFromBehindIsIgnored() {
        val m = PokeStateMachine()
        // First seen inside the rect already behind the face (came through the panel from behind or the side).
        val (clicks, last) = m.run(a, listOf(-0.012f, -0.012f, -0.004f))
        assertEquals(emptyList<Int>(), clicks); assertEquals(PressPhase.IDLE, last.visuals[0].phase)
        // Coming out in front arms it; backing out does not click (it never latched).
        assertNull(m.update(at(a, 0.01f), buttons, 100).clicked)
        // A proper front press now works.
        assertEquals(listOf(0), m.run(a, listOf(0.01f, -0.012f, 0.01f), t0 = 200).first)
    }

    @Test fun entryFromTheSideBehindTheFaceIsIgnored() {
        val m = PokeStateMachine()
        m.update(Vec3(0f, 0f, -0.012f), buttons, 0) // in the gap, behind the face
        val (clicks, last) = m.run(a, listOf(-0.012f, 0.01f), t0 = 20)
        assertEquals(emptyList<Int>(), clicks); assertEquals(PressPhase.NEAR, last.visuals[0].phase)
    }

    @Test fun disabledButtonNeverReactsOrClicks() {
        val bs = listOf(buttons[0].copy(enabled = false), buttons[1])
        val m = PokeStateMachine()
        val clicks = mutableListOf<Int>()
        press.forEachIndexed { i, z ->
            val r = m.update(at(a, z), bs, i * 20L)
            assertEquals(PressPhase.IDLE, r.visuals[0].phase); r.clicked?.let(clicks::add)
        }
        assertEquals(emptyList<Int>(), clicks)
    }

    @Test fun debounceAfterAClick() {
        val m = PokeStateMachine()
        val quick = listOf(0.01f, -0.012f, 0.01f)
        assertEquals(listOf(0), m.run(a, quick, t0 = 0).first) // clicks at t = 40
        assertEquals(emptyList<Int>(), m.run(a, quick, t0 = 60).first) // latches at 80, inside 250 ms
        assertEquals(listOf(0), m.run(a, quick, t0 = 300).first)
    }

    @Test fun changedButtonsCancel() {
        val m = PokeStateMachine()
        m.run(a, listOf(0.02f, -0.012f))
        val moved = buttons.map { it.copy(enabled = true, rect = it.rect.copy(top = 0.016f)) }
        assertNull(m.update(at(a, 0.01f), moved, 100).clicked)
    }

    @Test fun panelMappingConvertsTheLayout() {
        val n = 4
        val frame = PanelMapping(HandMenuLayout.width(n), HandMenuLayout.height(n), metresPerDp = 0.001f)
        val rects = HandMenuLayout.buttons(n)
        val bs = frame.buttons(rects) { it != 3 }
        // Button 0 is top-left: left of centre, above it.
        val r0 = bs[0].rect
        assertEquals((HandMenuLayout.PaddingDp - frame.widthDp / 2) * 0.001f, r0.left, 1e-6f)
        assertEquals((frame.heightDp / 2 - HandMenuLayout.PaddingDp) * 0.001f, r0.top, 1e-6f)
        assertEquals(HandMenuLayout.ButtonDp * 0.001f, r0.top - r0.bottom, 1e-6f)
        assertEquals(false, bs[3].enabled)
        // A dp point maps into the button drawn there.
        for (i in rects.indices) {
            val c = frame.toLocal(rects[i].centerX, rects[i].centerY)
            assertEquals(i, bs.indexOfFirst { it.rect.contains(c.x, c.y) })
        }
    }
}
