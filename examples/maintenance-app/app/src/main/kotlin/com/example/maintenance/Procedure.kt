// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

/**
 * Where the wearer is in a maintenance procedure of [stepCount] steps: the step shown ([index]) and the steps
 * confirmed ([done]). Immutable: [next], [back] and [confirm] return the new state, and do nothing at the ends.
 * The step texts are the `procedure_steps` string array.
 */
data class Procedure(val stepCount: Int, val index: Int = 0, val done: Set<Int> = emptySet()) {
    init {
        require(stepCount > 0) { "a procedure has at least one step" }
        require(index in 0 until stepCount) { "step $index is not in 0 until $stepCount" }
    }

    val canGoBack: Boolean get() = index > 0
    val canGoNext: Boolean get() = index < stepCount - 1

    /** True when the shown step is confirmed. */
    val currentDone: Boolean get() = index in done

    /** True when every step is confirmed. */
    val finished: Boolean get() = done.size == stepCount

    fun next(): Procedure = if (canGoNext) copy(index = index + 1) else this

    fun back(): Procedure = if (canGoBack) copy(index = index - 1) else this

    /** Marks the shown step done and moves to the next one; on the last step it stays there. */
    fun confirm(): Procedure = copy(done = done + index).next()
}
