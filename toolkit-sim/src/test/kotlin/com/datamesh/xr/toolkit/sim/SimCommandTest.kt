// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sim

import android.view.KeyEvent
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.math.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SimCommandTest {
    @Test fun parsesEveryCommand() {
        assertEquals(SimCommand.PalmUp(HandSide.LEFT), SimCommand.parse("palm_up:left"))
        assertEquals(SimCommand.PalmAway(HandSide.RIGHT), SimCommand.parse(" Palm_Away:RIGHT "))
        assertEquals(SimCommand.Hide(HandSide.LEFT), SimCommand.parse("hide:left"))
        assertEquals(SimCommand.Hide(null), SimCommand.parse("hide:all"))
        assertEquals(SimCommand.Pointer(HandSide.RIGHT), SimCommand.parse("pointer:right"))
        assertEquals(SimCommand.Point(HandSide.RIGHT, Vec3(0.1f, 1.5f, -0.6f)), SimCommand.parse("point:right:0.1,1.5,-0.6"))
        assertEquals(SimCommand.Poke(HandSide.RIGHT, Vec3(0f, 1.4f, -0.5f), 400), SimCommand.parse("poke:right:0, 1.4, -0.5:400"))
        assertEquals(SimCommand.Nudge(HandSide.RIGHT, Vec3(0.01f, 0f, -0.002f)), SimCommand.parse("nudge:right:0.01,0,-0.002"))
        assertEquals(SimCommand.PokeButton(HandSide.RIGHT, 3), SimCommand.parse("poke_button:right:3"))
        assertEquals(SimCommand.PokeButton(HandSide.RIGHT, 0, 3000), SimCommand.parse("poke_button:right:0:3000"))
    }

    @Test fun rejectsBadInput() {
        for (bad in listOf("", "palm_up", "palm_up:middle", "palm_up:left:1", "point:right", "point:right:1,2", "point:right:a,b,c",
            "point:right:NaN,0,0", "poke:right:0,0,0", "poke:right:0,0,0:-5", "poke_button:right:-1", "poke_button:right:x", "poke_button:right:0:0",
            "poke_button:right:0:x", "poke_button:right:0:100:1", "wave:left", "hide:all:now"))
            assertNull(bad, SimCommand.parse(bad))
    }

    @Test fun appliesToTheSource() {
        val s = SimulatedHandSource({ null }, SimHandConfig(animationMs = 0), clock = { 0L })
        assertTrue(SimCommand.parse("palm_up:left")!!.apply(s))
        assertEquals(SimulatedHandSource.Gesture.PALM_UP, s.gesture(HandSide.LEFT))
        assertTrue(SimCommand.parse("point:right:0.1,1.5,-0.6")!!.apply(s))
        assertTrue(Vec3(0.1f, 1.5f, -0.6f).distanceTo(s.frames.value.right!![HandJoint.INDEX_TIP]!!.position) < 1e-4f)
        assertFalse(SimCommand.parse("poke_button:right:0")!!.apply(s))
        assertTrue(SimCommand.parse("hide:all")!!.apply(s))
        assertFalse(s.frames.value.anyTracked)
    }

    @Test fun keyboard() {
        val s = SimulatedHandSource({ null }, SimHandConfig(animationMs = 0), clock = { 0L })
        assertTrue(SimKeyboard.handle(KeyEvent.KEYCODE_H, s))
        assertEquals(SimulatedHandSource.Gesture.PALM_UP, s.gesture(HandSide.LEFT))
        SimKeyboard.handle(KeyEvent.KEYCODE_H, s)
        assertEquals(SimulatedHandSource.Gesture.PALM_AWAY, s.gesture(HandSide.LEFT))
        SimKeyboard.handle(KeyEvent.KEYCODE_J, s)
        val tip0 = s.frames.value.right!![HandJoint.INDEX_TIP]!!.position
        SimKeyboard.handle(KeyEvent.KEYCODE_DPAD_RIGHT, s); SimKeyboard.handle(KeyEvent.KEYCODE_I, s)
        val tip1 = s.frames.value.right!![HandJoint.INDEX_TIP]!!.position
        assertTrue((tip1 - tip0 - Vec3(0.01f, 0f, -0.01f)).length < 1e-4f) // default head looks along −Z
        SimKeyboard.handle(KeyEvent.KEYCODE_J, s)
        assertFalse(s.frames.value.right!!.tracked)
        SimKeyboard.handle(KeyEvent.KEYCODE_0, s)
        assertFalse(s.frames.value.anyTracked)
        assertFalse(SimKeyboard.handle(KeyEvent.KEYCODE_Z, s))
    }
}
