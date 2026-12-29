// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import androidx.xr.runtime.Session
import androidx.xr.scenecore.InputEvent
import androidx.xr.scenecore.InteractableComponent
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.math.Vec3

/**
 * Feeds one SceneCore [event] (from an `InteractableComponent` on the entity) to this input: its action, its ray and
 * its time. A [InputEvent.Pointer.LEFT] pointer is the left hand; [InputEvent.Pointer.RIGHT] and
 * [InputEvent.Pointer.DEFAULT] (a mouse, or gaze and pinch) the right. Returns false for an action it does not know.
 */
public fun SystemRayInput.onEvent(event: InputEvent): Boolean {
    val action = when (event.action) {
        InputEvent.Action.HOVER_ENTER -> SystemRayAction.HOVER_ENTER
        InputEvent.Action.HOVER_MOVE -> SystemRayAction.HOVER_MOVE
        InputEvent.Action.HOVER_EXIT -> SystemRayAction.HOVER_EXIT
        InputEvent.Action.DOWN -> SystemRayAction.DOWN
        InputEvent.Action.MOVE -> SystemRayAction.MOVE
        InputEvent.Action.UP -> SystemRayAction.UP
        InputEvent.Action.CANCEL -> SystemRayAction.CANCEL
        else -> return false
    }
    val side = if (event.pointerType == InputEvent.Pointer.LEFT) HandSide.LEFT else HandSide.RIGHT
    val o = event.origin
    val d = event.direction
    onEvent(side, action, Vec3(o.x, o.y, o.z), Vec3(d.x, d.y, d.z), event.timestamp)
    return true
}

/**
 * An `InteractableComponent` that feeds this input, to add to the entity the input is for
 * (`entity.addComponent(input.interactableComponent(session))`). It also makes the system's ray stop at the entity
 * instead of passing through it, and the system draws its cursor there. Makes this input [active][SystemRayInput.active]
 * at once ([SystemRayInput.activate]). [listener], when set, sees every event too (for example to log them). The events
 * arrive on the main thread.
 */
public fun SystemRayInput.interactableComponent(session: Session, listener: ((InputEvent) -> Unit)? = null): InteractableComponent =
    InteractableComponent.create(session) { e ->
        onEvent(e)
        listener?.invoke(e)
    }.also { activate() }
