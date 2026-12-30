// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.content.res.Resources
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One step of a maintenance procedure. */
data class MaintenanceStep(val title: String, val instruction: String)

/** The bench vice service, from `R.array.step_titles` and `R.array.step_instructions`. */
fun benchViceSteps(res: Resources): List<MaintenanceStep> {
    val titles = res.getStringArray(R.array.step_titles)
    val instructions = res.getStringArray(R.array.step_instructions)
    require(titles.size == instructions.size) { "every step needs a title and an instruction" }
    return titles.zip(instructions) { t, i -> MaintenanceStep(t, i) }
}

/**
 * Where the wearer is in a procedure: the step shown and the steps confirmed. Next and Back move between steps;
 * Confirm marks the shown step done and moves on to the following one. Compose snapshot state, so the screen follows
 * it; plain calls, so tests drive it without a composition.
 *
 * Every action checks that it can run, so a command that is heard twice or pressed while disabled changes nothing.
 */
class MaintenanceProcedure(val steps: List<MaintenanceStep>) {
    init {
        require(steps.isNotEmpty()) { "a procedure has at least one step" }
    }

    /** The index of the step shown. */
    var current by mutableIntStateOf(0)
        private set

    /** The indexes of the steps confirmed so far. */
    var confirmed by mutableStateOf(emptySet<Int>())
        private set

    val step: MaintenanceStep get() = steps[current]
    val canNext: Boolean get() = current < steps.lastIndex
    val canBack: Boolean get() = current > 0
    val canConfirm: Boolean get() = current !in confirmed
    val complete: Boolean get() = confirmed.size == steps.size

    /** Shows the following step; false on the last one. */
    fun next(): Boolean {
        if (!canNext) return false
        current++
        return true
    }

    /** Shows the previous step; false on the first one. */
    fun back(): Boolean {
        if (!canBack) return false
        current--
        return true
    }

    /** Confirms the shown step and shows the following one; false when it was already confirmed. */
    fun confirm(): Boolean {
        if (!canConfirm) return false
        confirmed = confirmed + current
        if (canNext) current++
        return true
    }
}
