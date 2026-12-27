// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.interaction

import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame

/*
 * One owner per hand across independent engines (the hand menu, a FarPointer over app panels, an ObjectManipulator),
 * so one pinch never presses or grabs in two of them. The engines decide presses inside their update and cannot be
 * asked first, so the arbiter decides before the frame and hides the hand from every engine but its owner (frameFor),
 * which every engine treats as the hand being lost: a press is cancelled, a grab let go. What an engine pressed or held
 * is known only from its previous result, so the arbiter is one frame behind there. Optional: without it every engine
 * sees every hand, as before.
 */

/**
 * Gives each hand to at most one owner, across engines that would otherwise all react to it. Owners are any objects
 * you choose (usually the engines themselves), compared with `equals`.
 *
 * Rules:
 *  - A free hand goes to the first claim.
 *  - A claim by another owner takes the hand when it has a higher priority, or the same priority and a shorter
 *    distance. So a hand menu (a higher priority) wins over an object behind it, and of two overlapping panels the
 *    nearer one wins.
 *  - An owner that claims with `engaged = true` keeps the hand against every claim until it releases it or claims
 *    again with `engaged = false`.
 *
 * Each frame, before the engines' updates:
 *  1. Work out each engine's candidate hit from geometry on the whole frame (for example `FarPointer.hitTest` on the
 *     hand ray), not from the engine's own last result: an engine that does not own the hand sees no hand and so
 *     reports no hit.
 *  2. Handle the current [owner] first: claim with `engaged` true while its last result pressed or held with the hand,
 *     or while the hand pinches (so a later owner never gets a pinch it did not see start); release when it has
 *     neither a hit nor an engagement.
 *  3. Then claim for every other engine with a hit, and release for those without.
 *  4. Feed each engine [frameFor] it.
 *
 * Call it from one thread. It keeps its state in arrays and allocates only in [frameFor], when a hand is taken away.
 */
public class InputArbiter {
    private val owners = arrayOfNulls<Any>(2)
    private val priorities = IntArray(2)
    private val distances = FloatArray(2)
    private val engaged = BooleanArray(2)

    /**
     * Asks for the hand on [side] for [owner]. Returns whether [owner] owns it afterwards.
     *
     * @param priority higher wins over lower, whatever the distance (for example the hand menu over app content).
     * @param distanceM how far along the ray (or from the fingertip) [owner]'s hit is, metres; nearer wins at equal
     *   priority.
     * @param engaged [owner] is pressing or holding with the hand: it keeps the hand against every other claim.
     */
    public fun claim(side: HandSide, owner: Any, priority: Int, distanceM: Float, engaged: Boolean = false): Boolean {
        val i = side.ordinal
        val current = owners[i]
        val wins = current == null || current == owner ||
            (!this.engaged[i] && (priority > priorities[i] || (priority == priorities[i] && distanceM < distances[i])))
        if (!wins) return false
        owners[i] = owner
        priorities[i] = priority
        distances[i] = distanceM
        this.engaged[i] = engaged
        return true
    }

    /** Frees the hand on [side] if [owner] owns it; otherwise does nothing. */
    public fun release(side: HandSide, owner: Any) {
        val i = side.ordinal
        if (owners[i] != owner) return
        owners[i] = null
        engaged[i] = false
    }

    /** The owner of the hand on [side], or null when it is free. */
    public fun owner(side: HandSide): Any? = owners[side.ordinal]

    /**
     * [frame] as [owner] should see it: without the hands that another owner has. Free hands and [owner]'s own stay.
     * The same instance when nothing is taken away.
     */
    public fun frameFor(owner: Any, frame: HandsFrame): HandsFrame {
        val l = owners[HandSide.LEFT.ordinal]
        val r = owners[HandSide.RIGHT.ordinal]
        val dropLeft = frame.left != null && l != null && l != owner
        val dropRight = frame.right != null && r != null && r != owner
        if (!dropLeft && !dropRight) return frame
        return frame.copy(left = if (dropLeft) null else frame.left, right = if (dropRight) null else frame.right)
    }

    /** Frees both hands. */
    public fun reset() {
        owners.fill(null)
        engaged.fill(false)
    }
}
