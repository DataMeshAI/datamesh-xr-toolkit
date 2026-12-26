// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sim

import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.math.Vec3

/**
 * A simulated-hand command as text, for example from an adb broadcast extra (your app owns the receiver). Grammar
 * (side = left | right; points in ActivitySpace metres; offsets in head-frame metres):
 *
 *     palm_up:<side>               palm_away:<side>
 *     hide:<side>                  hide:all
 *     pointer:<side>               (pointing at the default spot ahead)
 *     point:<side>:x,y,z           poke:<side>:x,y,z:<ms>
 *     nudge:<side>:dx,dy,dz        poke_button:<side>:<index>[:<ms>]
 *     aim:<side>                   (aiming the ray at the default spot ahead)
 *     aim:<side>:x,y,z             (aiming the ray at a point)
 *     pinch:<side>                 release:<side>
 *
 * [PokeButton] needs your app (it knows where button <index> of the shown menu is): [apply] leaves it to the caller.
 */
public sealed interface SimCommand {
    /**
     * `palm_up:<side>`: [side]'s hand open, palm toward the eye.
     *
     * @property side the hand.
     */
    public data class PalmUp(val side: HandSide) : SimCommand

    /**
     * `palm_away:<side>`: [side]'s hand in the palm-up place, palm turned away.
     *
     * @property side the hand.
     */
    public data class PalmAway(val side: HandSide) : SimCommand

    /**
     * `hide:<side>` or `hide:all` ([side] null).
     *
     * @property side the hand, or null for both.
     */
    public data class Hide(val side: HandSide?) : SimCommand

    /**
     * `pointer:<side>`: pointing at the default spot ahead.
     *
     * @property side the hand.
     */
    public data class Pointer(val side: HandSide) : SimCommand

    /**
     * `point:<side>:x,y,z`: pointing with the index tip at [at].
     *
     * @property side the hand.
     * @property at the index tip's target, ActivitySpace metres.
     */
    public data class Point(val side: HandSide, val at: Vec3) : SimCommand

    /**
     * `poke:<side>:x,y,z:<ms>`: moving the index tip to [at] over [durationMs].
     *
     * @property side the hand.
     * @property at the index tip's target, ActivitySpace metres.
     * @property durationMs how long the move takes.
     */
    public data class Poke(val side: HandSide, val at: Vec3, val durationMs: Long) : SimCommand

    /**
     * `nudge:<side>:dx,dy,dz`: moving the hand by [delta] in the head frame.
     *
     * @property side the hand.
     * @property delta the move, head-frame metres.
     */
    public data class Nudge(val side: HandSide, val delta: Vec3) : SimCommand

    /**
     * `poke_button:<side>:<index>[:<ms>]`: press button [index] of the shown hand menu (your app resolves it, then
     * calls [SimulatedHandSource.press]), taking [durationMs] in all, or the press's default when null.
     *
     * @property side the pressing hand.
     * @property index the button index.
     * @property durationMs the whole press's duration, or null for the default.
     */
    public data class PokeButton(val side: HandSide, val index: Int, val durationMs: Long? = null) : SimCommand

    /**
     * `aim:<side>` or `aim:<side>:x,y,z`: [side]'s hand aiming its ray at [at], or at the default spot ahead when null.
     *
     * @property side the hand.
     * @property at the aimed point, ActivitySpace metres, or null for the default.
     */
    public data class Aim(val side: HandSide, val at: Vec3? = null) : SimCommand

    /**
     * `pinch:<side>` ([down] true) or `release:<side>` ([down] false): [side]'s thumb closing on or leaving the index tip.
     *
     * @property side the hand.
     * @property down true to pinch, false to release.
     */
    public data class Pinch(val side: HandSide, val down: Boolean) : SimCommand

    /** Runs this command on [source]; false for [PokeButton], which your app must resolve. */
    public fun apply(source: SimulatedHandSource): Boolean {
        when (this) {
            is PalmUp -> source.palmUp(side)
            is PalmAway -> source.palmAway(side)
            is Hide -> if (side == null) source.hideAll() else source.hide(side)
            is Pointer -> source.pointer(side)
            is Point -> source.pointerAt(side, at)
            is Poke -> source.pokeTo(side, at, durationMs)
            is Nudge -> source.nudge(side, delta.x, delta.y, delta.z)
            is PokeButton -> return false
            is Aim -> if (at == null) source.aim(side) else source.aimAt(side, at)
            is Pinch -> source.pinch(side, down)
        }
        return true
    }

    /** Parsing. */
    public companion object {
        /** The command in [text], or null when it does not parse. Case and surrounding spaces are ignored. */
        public fun parse(text: String): SimCommand? {
            val parts = text.trim().lowercase().split(':').map { it.trim() }
            val name = parts.getOrNull(0) ?: return null
            val sideText = parts.getOrNull(1) ?: return null
            if (name == "hide" && sideText == "all" && parts.size == 2) return Hide(null)
            val side = when (sideText) { "left", "l" -> HandSide.LEFT; "right", "r" -> HandSide.RIGHT; else -> return null }
            fun vec(i: Int): Vec3? = parts.getOrNull(i)?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }
                ?.takeIf { it.size == 3 && it.all(Float::isFinite) }?.let { Vec3(it[0], it[1], it[2]) }
            return when {
                name == "palm_up" && parts.size == 2 -> PalmUp(side)
                name == "palm_away" && parts.size == 2 -> PalmAway(side)
                name == "hide" && parts.size == 2 -> Hide(side)
                name == "pointer" && parts.size == 2 -> Pointer(side)
                name == "point" && parts.size == 3 -> vec(2)?.let { Point(side, it) }
                name == "poke" && parts.size == 4 -> {
                    val at = vec(2) ?: return null
                    val ms = parts[3].toLongOrNull()?.takeIf { it >= 0 } ?: return null
                    Poke(side, at, ms)
                }
                name == "aim" && parts.size == 2 -> Aim(side)
                name == "aim" && parts.size == 3 -> vec(2)?.let { Aim(side, it) }
                name == "pinch" && parts.size == 2 -> Pinch(side, true)
                name == "release" && parts.size == 2 -> Pinch(side, false)
                name == "nudge" && parts.size == 3 -> vec(2)?.let { Nudge(side, it) }
                name == "poke_button" && (parts.size == 3 || parts.size == 4) -> {
                    val index = parts[2].toIntOrNull()?.takeIf { it >= 0 } ?: return null
                    val ms = if (parts.size == 4) parts[3].toLongOrNull()?.takeIf { it > 0 } ?: return null else null
                    PokeButton(side, index, ms)
                }
                else -> null
            }
        }
    }
}
