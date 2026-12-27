// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.interaction

import com.datamesh.xr.toolkit.input.DwellResult
import com.datamesh.xr.toolkit.input.DwellTimer

/*
 * Head-gaze dwell as a GAZE_DWELL source of InteractionState: the control looked at is hovered with proximity 1 and
 * selectedness = dwell progress; on the update that selects it, it is also selected. Dwell never latches a press.
 */

/** The gaze-dwell interactor (no hand). */
public val GazeDwellInteractor: Interactor = Interactor(InteractorKind.GAZE_DWELL)

/** The contribution of [interactor] for the key this dwell [DwellTimer.State] is on (IDLE when it is on nothing). */
public fun DwellTimer.State.toInteractionState(interactor: Interactor = GazeDwellInteractor): InteractionState {
    if (key == null) return InteractionState.IDLE
    val by = setOf(interactor)
    return InteractionState(hoveredBy = by, selectedBy = if (fired) by else emptySet(), selectedness = progress, proximity = 1f)
}

/** The contribution of [interactor] to each button, by target index then button index. */
public fun DwellResult.toInteractionStates(interactor: Interactor = GazeDwellInteractor): List<List<InteractionState>> {
    val by = setOf(interactor)
    return targets.mapIndexed { t, r ->
        List(r.visuals.size) { b ->
            if (dwelling != (t to b)) InteractionState.IDLE
            else InteractionState(hoveredBy = by, selectedBy = if (r.clicked == b) by else emptySet(), selectedness = progress, proximity = 1f)
        }
    }
}
