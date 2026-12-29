// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3

/** What a system pointer event says, as SceneCore's `InputEvent.Action` does. */
public enum class SystemRayAction {
    /** The system's ray started to point at the entity. */
    HOVER_ENTER,

    /** The system's ray moved while pointing at the entity. */
    HOVER_MOVE,

    /** The system's ray stopped pointing at the entity. */
    HOVER_EXIT,

    /** The wearer pinched (or pressed) while the system's ray was on the entity. */
    DOWN,

    /** The ray moved while pressed. The system keeps sending these to the entity pressed, also off it. */
    MOVE,

    /** The pinch (or press) ended. */
    UP,

    /** The system ended the press without a release (for example when it took the input for itself). */
    CANCEL,
}

/**
 * Tuning for [SystemRayInput]. Starting points to tune on a device.
 *
 * @property hoverHoldMs the entity still counts as hovered this long after a [SystemRayAction.HOVER_EXIT],
 *   milliseconds. On an XREAL Aura the system sends an exit and a new enter within a millisecond or so as its ray moves
 *   over a model; this keeps the hover (and its highlight) steady.
 * @property pressTimeoutMs a press with no event for this long counts as released, milliseconds, in case its
 *   [SystemRayAction.UP] never arrives. 0 never times out.
 * @property drawCursor whether [ManipulationState.rayHits] reports where the system's ray meets the object, for an
 *   app's own cursor there. False (the default): the system draws its own cursor on an entity with an
 *   `InteractableComponent` (as on an XREAL Aura), so an app that draws a dot at every `rayHits` entry adds none and
 *   the wearer sees one pointer. True: for comparing the two, or a system that draws none.
 */
public data class SystemRayConfig(
    val hoverHoldMs: Long = 100L,
    val pressTimeoutMs: Long = 0L,
    val drawCursor: Boolean = false,
)

/**
 * The system's own pointer on one entity, for [ObjectManipulator.systemRay]: on an Android XR device, far grabs then
 * follow the system's hand ray and pinch, the ray whose cursor the wearer sees, instead of the toolkit's own `HandRay`,
 * which points somewhere slightly different.
 *
 * Feed it the events of an `InteractableComponent` on the entity: [interactableComponent] makes one, and
 * `onEvent(InputEvent)` maps a SceneCore event by hand. Or call [onEvent] with the event's parts. Call it on the thread
 * that calls [ObjectManipulator.update] (the main thread: an `InteractableComponent`'s listener runs there by default),
 * with times on the frames' clock (`SystemClock.uptimeMillis`, as SceneCore's event timestamps are).
 *
 * Until it is [active] (its first event, or [activate], which [interactableComponent] calls) the manipulator uses the
 * toolkit's ray as before: with simulated hands, or where no component is attached, nothing changes. Once active far
 * grabs and far hover come only from these events, the toolkit's ray no longer grabs from afar, and near grabs and the second hand of a two-handed grab still
 * come from the toolkit's hand tracking. Use one per entity. Pure state, no Android types.
 *
 * @param config the hover hold, press timeout and cursor setting.
 */
public class SystemRayInput(
    /** The hover hold, press timeout and cursor setting; may be changed at any time. */
    public var config: SystemRayConfig = SystemRayConfig(),
) {
    internal class Pointer {
        var hovering = false
        var exitMs = 0L
        /** Whether the last hover ended with an exit (or a release) at [exitMs]. */
        var exited = false
        var pressed = false
        /** A press not yet taken by a manipulator. */
        var pendingDown = false
        var lastMs = 0L
        var ray: Ray3? = null
    }

    // Left, then right: a pointer with no hand (a mouse, or gaze and pinch) counts as the right.
    internal val pointers: Array<Pointer> = arrayOf(Pointer(), Pointer())

    /**
     * Whether the system's pointer serves this entity: an event has arrived, or [activate] was called, since this was
     * made or [clear]ed.
     */
    public var active: Boolean = false
        private set

    /**
     * Makes this [active] before any event, so the toolkit's own ray never grabs or marks the entity from afar, not
     * even before the system's pointer first reaches it. [interactableComponent] calls it: once the component is
     * attached, the system's pointer is the one the wearer sees on the entity.
     */
    public fun activate() {
        active = true
    }

    /**
     * One system pointer event for [side]'s hand: its [action], the ray's [origin] and [direction] (ActivitySpace, as
     * the hand frames are; the direction is normalised here), at [timeMs] on the frames' clock.
     */
    public fun onEvent(side: HandSide, action: SystemRayAction, origin: Vec3, direction: Vec3, timeMs: Long) {
        val p = pointers[if (side == HandSide.LEFT) 0 else 1]
        active = true
        p.lastMs = timeMs
        val d = direction.normalized()
        if (d != Vec3.ZERO) p.ray = Ray3(origin, d)
        when (action) {
            SystemRayAction.HOVER_ENTER, SystemRayAction.HOVER_MOVE -> { p.hovering = true; p.exited = false }
            SystemRayAction.HOVER_EXIT -> { if (p.hovering) { p.exitMs = timeMs; p.exited = true }; p.hovering = false }
            SystemRayAction.DOWN -> { p.pressed = true; p.pendingDown = true; p.hovering = true; p.exited = false }
            SystemRayAction.MOVE -> p.pressed = true
            // After a release the system sends a new hover enter if its ray is still on the entity.
            SystemRayAction.UP, SystemRayAction.CANCEL -> { p.pressed = false; p.hovering = false; p.exited = false }
        }
    }

    /** Forgets every pointer and becomes inactive again (the toolkit's ray serves far grabs until the next event). */
    public fun clear() {
        for (p in pointers) {
            p.hovering = false; p.exited = false; p.pressed = false; p.pendingDown = false; p.ray = null
        }
        active = false
    }

    /** The last ray the system reported for [side]'s hand, or null before one. */
    public fun ray(side: HandSide): Ray3? = pointers[if (side == HandSide.LEFT) 0 else 1].ray

    /** Whether [side]'s system pointer is pressed at [timeMs] (within [SystemRayConfig.pressTimeoutMs]). */
    public fun isPressed(side: HandSide, timeMs: Long): Boolean = pressed(pointers[if (side == HandSide.LEFT) 0 else 1], timeMs)

    /** Whether [side]'s system pointer is on the entity at [timeMs], counting [SystemRayConfig.hoverHoldMs]. */
    public fun isHovering(side: HandSide, timeMs: Long): Boolean = hovering(pointers[if (side == HandSide.LEFT) 0 else 1], timeMs)

    internal fun pressed(p: Pointer, timeMs: Long): Boolean {
        if (!p.pressed) return false
        val timeout = config.pressTimeoutMs
        return timeout <= 0L || timeMs - p.lastMs <= timeout
    }

    internal fun hovering(p: Pointer, timeMs: Long): Boolean =
        p.hovering || pressed(p, timeMs) || (p.exited && timeMs - p.exitMs in 0L..config.hoverHoldMs)

    /** Takes [p]'s press, if one is waiting: true once per [SystemRayAction.DOWN]. */
    internal fun takeDown(p: Pointer): Boolean {
        if (!p.pendingDown) return false
        p.pendingDown = false
        return true
    }
}
