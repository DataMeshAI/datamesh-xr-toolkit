// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.interaction

import com.datamesh.xr.toolkit.input.FarPointerResult
import com.datamesh.xr.toolkit.input.PokeResult

/*
 * Pure conversions from the input state machines' results to InteractionState contributions. Clicks are events, not
 * state: read them from PokeResult.clicked and FarPointerResult.clicked as before.
 */

/** The contribution of [interactor] to each button, by button index (see [toInteractionState]). */
public fun PokeResult.toInteractionStates(interactor: Interactor): List<InteractionState> =
    visuals.map { it.toInteractionState(interactor) }

/** The contribution of [interactor] to each button, by target index then button index. */
public fun FarPointerResult.toInteractionStates(interactor: Interactor): List<List<InteractionState>> =
    targets.map { it.toInteractionStates(interactor) }
