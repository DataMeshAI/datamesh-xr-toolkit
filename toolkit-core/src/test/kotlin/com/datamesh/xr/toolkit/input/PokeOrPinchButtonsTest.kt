// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PokeOrPinchButtonsTest {
    private val panel = Pose3(Vec3(0f, 1.2f, -0.4f))
    private val buttons = listOf(PokeButton(RectM(-0.06f, -0.02f, -0.02f, 0.02f)), PokeButton(RectM(0.02f, -0.02f, 0.06f, 0.02f)))

    /** Index tip at [tip] (panel-local), thumb tip [gap] further out along +z. */
    private fun hand(tip: Vec3, gap: Float, tracked: Boolean = true) = HandFrame(HandSide.RIGHT, tracked, mapOf(
        HandJoint.INDEX_TIP to Pose3(panel.transformPoint(tip)), HandJoint.THUMB_TIP to Pose3(panel.transformPoint(tip + Vec3(0f, 0f, gap))),
    ))

    @Test fun pinchAtAButtonPressesAndClicksOnRelease() {
        val b = PokeOrPinchButtons()
        val aim = b.update(hand(Vec3(0.04f, 0f, 0.03f), 0.05f), panel, buttons, 0)
        assertEquals(1, aim.aimed); assertNull(aim.pressed)
        val down = b.update(hand(Vec3(0.04f, 0f, 0.03f), 0.01f), panel, buttons, 16)
        assertEquals(1, down.pressed); assertEquals(PressPhase.PRESSED, down.visuals[1].phase); assertNull(down.clicked)
        val up = b.update(hand(Vec3(0.04f, 0f, 0.03f), 0.05f), panel, buttons, 32)
        assertEquals(1, up.clicked); assertNull(up.pressed)
    }

    @Test fun aimGraceCoversAPinchMadeJustAfterAiming() {
        for ((pinchAt, expected) in listOf(150L to 0, 250L to null)) {
            val b = PokeOrPinchButtons()
            b.update(hand(Vec3(-0.04f, 0f, 0.03f), 0.05f), panel, buttons, 0)
            assertNull(b.update(hand(Vec3(-0.04f, 0.2f, 0.03f), 0.05f), panel, buttons, 100).aimed)
            assertEquals(expected, b.update(hand(Vec3(-0.04f, 0.2f, 0.03f), 0.01f), panel, buttons, pinchAt).pressed)
        }
    }

    @Test fun lostHandCancelsAPinchPress() {
        val b = PokeOrPinchButtons()
        b.update(hand(Vec3(0.04f, 0f, 0.03f), 0.01f), panel, buttons, 0)
        val lost = b.update(hand(Vec3(0.04f, 0f, 0.03f), 0.01f, tracked = false), panel, buttons, 16)
        assertNull(lost.pressed); assertNull(lost.aimed)
        assertNull(b.update(hand(Vec3(0.04f, 0f, 0.03f), 0.05f), panel, buttons, 32).clicked)
    }

    @Test fun pokeStillWorks() {
        val b = PokeOrPinchButtons()
        val clicks = listOf(0.03f, 0.01f, -0.01f, 0.01f, 0.03f).mapIndexed { i, z ->
            b.update(hand(Vec3(-0.04f, 0f, z), 0.09f), panel, buttons, i * 16L).clicked
        }
        assertEquals(listOf(null, null, null, 0, null), clicks)
    }
}
