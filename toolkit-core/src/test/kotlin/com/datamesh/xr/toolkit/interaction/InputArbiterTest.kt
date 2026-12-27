// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.interaction

import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** [InputArbiter]: priority then distance, engaged owners keep the hand, and the frames each owner gets. */
class InputArbiterTest {
    private val menu = "hand menu"
    private val obj = "object"
    private val near = "near panel"
    private val far = "far panel"
    private val frame = HandsFrame(HandFrame(HandSide.LEFT, true, emptyMap()), HandFrame(HandSide.RIGHT, true, emptyMap()), timeMs = 1L)

    @Test fun handMenuInFrontOfAnObjectTakesTheHand() {
        val a = InputArbiter()
        // The object was hovered first.
        assertTrue(a.claim(HandSide.RIGHT, obj, priority = 0, distanceM = 1.5f))
        // The menu, with a higher priority, takes the hand, whatever the distances.
        assertTrue(a.claim(HandSide.RIGHT, menu, priority = 10, distanceM = 2.0f))
        assertEquals(menu, a.owner(HandSide.RIGHT))
        assertFalse(a.claim(HandSide.RIGHT, obj, priority = 0, distanceM = 0.1f))
        // The object's engine no longer sees the right hand; the left is free and stays.
        val forObject = a.frameFor(obj, frame)
        assertNull(forObject.right)
        assertSame(frame.left, forObject.left)
        assertSame(frame, a.frameFor(menu, frame))
    }

    @Test fun ofTwoOverlappingTargetsTheNearerWins() {
        val a = InputArbiter()
        assertTrue(a.claim(HandSide.LEFT, far, 0, 2.0f))
        assertTrue(a.claim(HandSide.LEFT, near, 0, 1.2f))
        assertFalse(a.claim(HandSide.LEFT, far, 0, 2.0f))
        // A tie keeps the current owner.
        assertFalse(a.claim(HandSide.LEFT, far, 0, 1.2f))
        assertEquals(near, a.owner(HandSide.LEFT))
        assertNull(a.frameFor(far, frame).left)
    }

    @Test fun anEngagedOwnerKeepsTheHandUntilItReleases() {
        val a = InputArbiter()
        assertTrue(a.claim(HandSide.RIGHT, obj, 0, 1.5f, engaged = true))
        // The menu opens while the object is held: the object keeps the hand.
        assertFalse(a.claim(HandSide.RIGHT, menu, 10, 0.3f))
        assertNull(a.frameFor(menu, frame).right)
        // Still held next frame.
        assertTrue(a.claim(HandSide.RIGHT, obj, 0, 1.5f, engaged = true))
        assertFalse(a.claim(HandSide.RIGHT, menu, 10, 0.3f))
        // Let go: no longer engaged, so the menu takes it.
        assertTrue(a.claim(HandSide.RIGHT, obj, 0, 1.5f, engaged = false))
        assertTrue(a.claim(HandSide.RIGHT, menu, 10, 0.3f))
        assertEquals(menu, a.owner(HandSide.RIGHT))
    }

    @Test fun releaseFreesOnlyTheOwnersHand() {
        val a = InputArbiter()
        a.claim(HandSide.RIGHT, obj, 0, 1f, engaged = true)
        a.release(HandSide.RIGHT, menu)
        assertEquals(obj, a.owner(HandSide.RIGHT))
        a.release(HandSide.RIGHT, obj)
        assertNull(a.owner(HandSide.RIGHT))
        assertTrue(a.claim(HandSide.RIGHT, menu, -5, 9f))
        // Each hand has its own owner.
        assertTrue(a.claim(HandSide.LEFT, obj, 0, 1f))
        val forObject = a.frameFor(obj, frame)
        assertNull(forObject.right)
        assertSame(frame.left, forObject.left)
        a.reset()
        assertNull(a.owner(HandSide.LEFT))
        assertNull(a.owner(HandSide.RIGHT))
        assertSame(frame, a.frameFor(obj, frame))
    }

    @Test fun aMissingHandIsNotCopied() {
        val a = InputArbiter()
        a.claim(HandSide.LEFT, menu, 0, 1f)
        val rightOnly = HandsFrame(right = frame.right, timeMs = 2L)
        assertSame(rightOnly, a.frameFor(obj, rightOnly))
    }
}
