// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.coach

import com.datamesh.xr.toolkit.input.HandShape
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.cos
import kotlin.math.sin

/** A gesture the hand coach can show, as a short loop. */
public enum class HandCoachGesture {
    /** An open hand turning its palm toward the user (opens a hand menu). */
    PALM_UP,

    /** Thumb and index tip closing and opening (far select with the hand ray). */
    PINCH,

    /** The index finger pushing forward and back (pressing a button directly). */
    POKE,
}

/** A coach frame: the PALM joint's pose in the coach's view frame (x right, y up, +z toward the user) and the shape. */
internal data class CoachPose(val palm: Pose3, val shape: HandShape)

/** 0 before [a], 1 after [b], smooth in between. */
private fun ramp(t: Float, a: Float, b: Float): Float {
    val x = ((t - a) / (b - a)).coerceIn(0f, 1f)
    return x * x * (3 - 2 * x)
}

/** 0 -> 1 between [a] and [b], held, then 1 -> 0 between [c] and [d]. */
private fun pulse(t: Float, a: Float, b: Float, c: Float, d: Float): Float = ramp(t, a, b) - ramp(t, c, d)

/** Where the palm sits so the drawn hand is centred: about 5 cm below the middle of the frame. */
private val PalmAt = Vec3(0f, -0.05f, 0f)

/** The palm rotation with the fingers along [fingers] and the back of the hand toward [back]. */
private fun palm(fingers: Vec3, back: Vec3): Quat = Quat.lookRotation(fingers, back)

/**
 * The coach hand at [phase] (0..1, one loop) of [gesture]. Pure, so the loops are tested without an animation clock.
 * The loops hold, move, hold and return, so the start and end of a loop meet.
 */
internal fun coachPose(gesture: HandCoachGesture, phase: Float): CoachPose {
    val t = phase - kotlin.math.floor(phase)
    return when (gesture) {
        HandCoachGesture.PALM_UP -> {
            // The hand turns about its fingers from the back of the hand toward the user to the palm toward the user.
            val a = (Math.PI * pulse(t, 0.2f, 0.45f, 0.8f, 0.95f)).toFloat()
            val fingers = Vec3(0f, 1f, -0.25f).normalized()
            CoachPose(Pose3(PalmAt, palm(fingers, Vec3(sin(a), 0f, cos(a)))), HandShape.OPEN)
        }
        HandCoachGesture.PINCH -> {
            val fingers = Vec3(0.15f, 1f, -0.35f).normalized()
            val shape = HandShape.AIMING.copy(pinch = pulse(t, 0.3f, 0.45f, 0.7f, 0.85f))
            CoachPose(Pose3(PalmAt, palm(fingers, Vec3(0.3f, 0f, 1f).normalized())), shape)
        }
        HandCoachGesture.POKE -> {
            val push = pulse(t, 0.25f, 0.45f, 0.6f, 0.8f)
            val fingers = Vec3(0f, 1f, -0.45f).normalized()
            val at = PalmAt + Vec3(0f, 0.02f * push, -0.08f * push)
            CoachPose(Pose3(at, palm(fingers, Vec3(0f, 0.6f, 0.5f).normalized())), HandShape.POINTING)
        }
    }
}

/** How far into the press a POKE loop is at [phase]: 1 while the fingertip is at its deepest. */
internal fun pokeDepth(phase: Float): Float {
    val t = phase - kotlin.math.floor(phase)
    return pulse(t, 0.25f, 0.45f, 0.6f, 0.8f)
}
