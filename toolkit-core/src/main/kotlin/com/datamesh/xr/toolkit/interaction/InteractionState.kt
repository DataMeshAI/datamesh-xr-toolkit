// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.interaction

import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.PressVisual

/*
 * One state for every interactive control, whatever drives it: poke, hand ray and pinch, gaze dwell, voice or touch.
 * Each source contributes a state per control; merging the contributions gives what the control draws. PressVisual
 * (what the 0.1 components take) converts to and from it without loss, so existing APIs keep working.
 */

/**
 * What a control should draw and how it is being interacted with. Immutable; build it with the constructor, [copy] or
 * [merge].
 *
 * @property hoveredBy the interactors hovering the control (a fingertip near its face, a ray or gaze on it).
 * @property selectedBy the interactors selecting it right now (a poke pushed in, a pinch held, a completed dwell, a
 *   spoken command).
 * @property pressed whether the control is latched down: it clicks when released.
 * @property toggled whether the control is on (toggle buttons, checkboxes, switches, selected list items). Declared by
 *   the control, not by input sources.
 * @property disabled whether the control is disabled. Declared by the control, not by input sources.
 * @property selectedness 0..1, how far selection has progressed: poke depth, pinch, or dwell progress.
 * @property proximity 0..1, how close the nearest interactor is (1 = touching), for the near glow.
 */
public data class InteractionState(
    val hoveredBy: Set<Interactor> = emptySet(),
    val selectedBy: Set<Interactor> = emptySet(),
    val pressed: Boolean = false,
    val toggled: Boolean = false,
    val disabled: Boolean = false,
    val selectedness: Float = 0f,
    val proximity: Float = 0f,
) {
    /** Whether any interactor hovers the control. */
    public val hovered: Boolean get() = hoveredBy.isNotEmpty()

    /** Whether any interactor selects the control. */
    public val selected: Boolean get() = selectedBy.isNotEmpty()

    /** Whether a spoken command for the control is selecting it ([InteractorKind.VOICE] in [selectedBy]). */
    public val heard: Boolean get() = selectedBy.any { it.kind == InteractorKind.VOICE }

    /** Whether any interactor of [kind] hovers the control. */
    public fun hoveredBy(kind: InteractorKind): Boolean = hoveredBy.any { it.kind == kind }

    /** Whether any interactor of [kind] selects the control. */
    public fun selectedBy(kind: InteractorKind): Boolean = selectedBy.any { it.kind == kind }

    /**
     * This state combined with [other]: the union of the interactor sets, any of the flags, and the larger
     * [selectedness] and [proximity].
     */
    public fun merge(other: InteractionState): InteractionState = InteractionState(
        hoveredBy = hoveredBy + other.hoveredBy,
        selectedBy = selectedBy + other.selectedBy,
        pressed = pressed || other.pressed,
        toggled = toggled || other.toggled,
        disabled = disabled || other.disabled,
        selectedness = maxOf(selectedness, other.selectedness),
        proximity = maxOf(proximity, other.proximity),
    )

    /**
     * The [PressVisual] the 0.1 components draw: PRESSED when [pressed], NEAR when [hovered], IDLE otherwise, with
     * [proximity] and [selectedness] (as the depth) passed through unchanged. A [disabled] state gives
     * [PressVisual.IDLE].
     */
    public fun toPressVisual(): PressVisual = if (disabled) PressVisual.IDLE else PressVisual(
        phase = when {
            pressed -> PressPhase.PRESSED
            hovered -> PressPhase.NEAR
            else -> PressPhase.IDLE
        },
        proximity = proximity,
        depth = selectedness,
    )

    /** Constants and merging. */
    public companion object {
        /** Nothing hovers or selects the control; not toggled, not disabled. */
        public val IDLE: InteractionState = InteractionState()

        /** All [states] merged with [InteractionState.merge]; [IDLE] when there are none. */
        public fun merge(states: Iterable<InteractionState>): InteractionState = states.fold(IDLE) { a, b -> a.merge(b) }
    }
}

/**
 * This visual as the contribution of [interactor]: NEAR hovers, PRESSED hovers, selects and presses. [PressVisual.depth]
 * becomes [InteractionState.selectedness] and the proximity is kept, both unchanged, so
 * `toInteractionState(i).toPressVisual()` gives this visual back.
 */
public fun PressVisual.toInteractionState(interactor: Interactor): InteractionState {
    val by = setOf(interactor)
    return InteractionState(
        hoveredBy = if (phase == PressPhase.IDLE) emptySet() else by,
        selectedBy = if (phase == PressPhase.PRESSED) by else emptySet(),
        pressed = phase == PressPhase.PRESSED,
        selectedness = depth,
        proximity = proximity,
    )
}
