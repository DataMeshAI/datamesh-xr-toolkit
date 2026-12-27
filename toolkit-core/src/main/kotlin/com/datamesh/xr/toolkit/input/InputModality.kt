// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.interaction.Interactor
import com.datamesh.xr.toolkit.interaction.InteractorKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/*
 * Which way the user is interacting right now, so hints and presenters can follow it: for example the dock instead of
 * the hand menu while a controller or mouse is in use. The names follow the Android XR Interaction Framework's
 * interaction and pointer types where it has one. The rule is deliberately simple and testable: the latest input that
 * keeps coming wins, after a hold time. Apps report each effective input; nothing here reads a device.
 */

/** A way of interacting with the app. */
public enum class InputModality {
    /** A fingertip pushing on a control. */
    HAND_POKE,

    /** A hand ray, selecting with a pinch. */
    HAND_RAYCAST,

    /** Gaze (the head, until eye tracking is available) aims, a pinch selects. */
    GAZE_PINCH,

    /** A motion controller's ray and buttons. */
    CONTROLLER,

    /** A mouse, for example on a desk or in the emulator. */
    MOUSE,

    /** A touch on a flat touch screen. */
    SURFACE_TOUCH,

    /** Keyboard, D-pad or touchpad focus. */
    FOCUS,

    /** Spoken commands. */
    VOICE,

    /** The head's gaze resting on a control until a dwell time completes. */
    GAZE_DWELL,
}

/**
 * Settings for [InputModalityTracker]. The defaults are starting points; tune them on a device.
 *
 * @property enabled the modalities the tracker may switch to; reports of the others are ignored.
 * @property useHeadForGaze whether the gaze modalities ([InputModality.GAZE_PINCH], [InputModality.GAZE_DWELL]) aim with
 *   the head (true, the only option until eye tracking is available to apps) rather than the eyes. The tracker does
 *   not use it; it is there for the code that turns gaze into input and reads the same settings.
 * @property holdMs how long a new modality must keep being reported before it becomes active, milliseconds. 0 switches
 *   on the first report.
 */
public data class ModalityConfig(
    val enabled: Set<InputModality> = InputModality.entries.toSet(),
    val useHeadForGaze: Boolean = true,
    val holdMs: Long = 800L,
) {
    init {
        require(holdMs >= 0L) { "holdMs must not be negative: $holdMs" }
    }
}

/**
 * Follows the modality the user is interacting with: [active], from the inputs your app [report]s.
 *
 * The rule: the first reported modality becomes active at once. Another modality becomes active when it is reported
 * again at least [ModalityConfig.holdMs] after its first report, with no report of the active modality in between (a
 * report of the active one cancels the change). So a stray event does not flip the UI, and two inputs used at once
 * keep the one already active. A modality reported only once (a single voice command) does not take over; use
 * [override] to switch at once. Reports of modalities not in [ModalityConfig.enabled] are ignored.
 *
 * Call it from one thread (usually the main thread). A report of the active modality (the usual case, every frame)
 * neither reads the clock nor allocates.
 *
 * @param config the settings.
 * @param clock the current time in milliseconds, for example `SystemClock::uptimeMillis`; tests pass a virtual clock.
 */
public class InputModalityTracker(
    private val config: ModalityConfig = ModalityConfig(),
    private val clock: () -> Long,
) {
    private val state = MutableStateFlow<InputModality?>(null)

    /** The automatic choice, which [active] shows unless overridden. */
    private var automatic: InputModality? = null
    private var overridden: InputModality? = null
    private var isOverridden = false
    private var candidate: InputModality? = null
    private var candidateSinceMs = 0L

    /** The modality in use: null until the first report, or as set by [override]. */
    public val active: StateFlow<InputModality?> = state.asStateFlow()

    /**
     * Reports one effective input in [modality]: a hover, press, key, pointer event or recognised command. Call it for
     * every such input (every frame for a hand that is hovering or pressing). While [override] is in force the report
     * still updates the automatic choice, which takes over again when the override ends.
     */
    public fun report(modality: InputModality) {
        if (modality !in config.enabled) return
        val current = automatic
        when {
            current == null -> switchTo(modality)
            modality == current -> candidate = null
            candidate != modality -> {
                if (config.holdMs == 0L) switchTo(modality) else { candidate = modality; candidateSinceMs = clock() }
            }
            clock() - candidateSinceMs >= config.holdMs -> switchTo(modality)
        }
    }

    /**
     * Sets [active] to [modality] until called again, whatever is reported, for example from a settings switch; null
     * goes back to the automatic choice.
     */
    public fun override(modality: InputModality?) {
        isOverridden = modality != null
        overridden = modality
        state.value = if (isOverridden) modality else automatic
    }

    private fun switchTo(modality: InputModality) {
        automatic = modality
        candidate = null
        if (!isOverridden) state.value = modality
    }
}

/**
 * The modality of a toolkit interactor: [InteractorKind.POKE] is [InputModality.HAND_POKE], [InteractorKind.FAR_RAY]
 * [InputModality.HAND_RAYCAST] (the toolkit's far rays come from hands; for a SceneCore input event, which also
 * covers controllers and mice, use its source), [InteractorKind.GAZE_DWELL], [InteractorKind.VOICE] and
 * [InteractorKind.FOCUS] the modality of the same name. [InteractorKind.TOUCH] is null: it may be a finger on a screen
 * or the system's pointer on a panel, so it says nothing certain.
 */
public fun Interactor.toInputModality(): InputModality? = when (kind) {
    InteractorKind.POKE -> InputModality.HAND_POKE
    InteractorKind.FAR_RAY -> InputModality.HAND_RAYCAST
    InteractorKind.GAZE_DWELL -> InputModality.GAZE_DWELL
    InteractorKind.VOICE -> InputModality.VOICE
    InteractorKind.FOCUS -> InputModality.FOCUS
    InteractorKind.TOUCH -> null
}
