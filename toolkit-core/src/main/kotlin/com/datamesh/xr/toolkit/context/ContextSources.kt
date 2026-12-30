// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.context

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Which entity the wearer looks at now: the context a generated view needs to know what "this" means. The app or a
 * connector implements it (from a head-gaze or pointer hit test, or eye tracking where the device has it); the toolkit
 * only defines the interface and ships [FixedGazeTargetSource].
 *
 * Entities are opaque IDs (the same IDs as an `EntityLocator`'s): the toolkit never interprets them.
 */
public interface GazeTargetSource {
    /** What kind of source this is, for logs and audit only (for example "head", "eye", "pointer"). */
    public val kind: String

    /** The entity the gaze is on, or null when it is on none (or the source does not know). */
    public val target: StateFlow<String?>
}

/**
 * A recogniser's guess at which part the wearer is dealing with: an opaque ID and the recogniser's own score.
 *
 * A plain class, not a data class, so fields can be added later. Two guesses are equal when all their values are.
 *
 * @property part the part's opaque ID; the toolkit never interprets it. Not empty.
 * @property confidence the recogniser's own score, from 0 to 1. It is not calibrated, not a probability and not a
 *   measurement: compare it only with other scores from the same source.
 * @property timeMs when the source made this guess, on the caller's clock (milliseconds).
 */
public class PartGuess(
    public val part: String,
    public val confidence: Float,
    public val timeMs: Long,
) {
    init {
        require(part.isNotEmpty()) { "part must not be empty" }
        require(confidence in 0f..1f) { "confidence must be from 0 to 1, got $confidence" }
    }

    override fun equals(other: Any?): Boolean =
        other is PartGuess && part == other.part && confidence == other.confidence && timeMs == other.timeMs

    override fun hashCode(): Int = (part.hashCode() * 31 + confidence.hashCode()) * 31 + timeMs.hashCode()

    override fun toString(): String = "PartGuess(part=$part, confidence=$confidence, timeMs=$timeMs)"
}

/**
 * Which part the wearer is dealing with, as a connector's recogniser guesses it. The toolkit ships no recognition: it
 * only defines the interface, ships [FixedRecognisedPartSource], and passes the guess on as it is.
 */
public interface RecognisedPartSource {
    /** What kind of source this is, for logs and audit only (for example "visual", "barcode", "manual"). */
    public val kind: String

    /** The latest guess, or null when there is none now. */
    public val part: StateFlow<PartGuess?>
}

/**
 * Which step of a task the wearer is on, as the app or a connector (a work order, a checklist) knows it. The toolkit
 * only defines the interface and ships [FixedTaskStepSource]; it never interprets the step.
 */
public interface TaskStepSource {
    /** What kind of source this is, for logs and audit only (for example "checklist", "work-order"). */
    public val kind: String

    /** The current step's opaque ID, or null when no task is running. */
    public val step: StateFlow<String?>
}

/**
 * A [GazeTargetSource] whose target the caller sets: for samples, tests, an emulator, or an app that already knows
 * what is looked at. Thread-safe: [set] may be called from any thread.
 *
 * @param target the starting target.
 * @property kind for logs; "fixed" by default.
 */
public class FixedGazeTargetSource(target: String? = null, override val kind: String = "fixed") : GazeTargetSource {
    private val state = MutableStateFlow(target)

    override val target: StateFlow<String?> = state.asStateFlow()

    /** Sets the target (null for none); collectors see it unless it is unchanged. */
    public fun set(target: String?) {
        state.value = target
    }
}

/**
 * A [RecognisedPartSource] whose guess the caller sets: for samples, tests and an emulator. It recognises nothing.
 * Thread-safe: [set] may be called from any thread.
 *
 * @param part the starting guess.
 * @property kind for logs; "fixed" by default.
 */
public class FixedRecognisedPartSource(part: PartGuess? = null, override val kind: String = "fixed") : RecognisedPartSource {
    private val state = MutableStateFlow(part)

    override val part: StateFlow<PartGuess?> = state.asStateFlow()

    /** Sets the guess (null for none); collectors see it unless it is equal to the current one. */
    public fun set(part: PartGuess?) {
        state.value = part
    }
}

/**
 * A [TaskStepSource] whose step the caller sets: for samples, tests, or an app that runs its own steps.
 * Thread-safe: [set] may be called from any thread.
 *
 * @param step the starting step.
 * @property kind for logs; "fixed" by default.
 */
public class FixedTaskStepSource(step: String? = null, override val kind: String = "fixed") : TaskStepSource {
    private val state = MutableStateFlow(step)

    override val step: StateFlow<String?> = state.asStateFlow()

    /** Sets the step (null when no task is running); collectors see it unless it is unchanged. */
    public fun set(step: String?) {
        state.value = step
    }
}
