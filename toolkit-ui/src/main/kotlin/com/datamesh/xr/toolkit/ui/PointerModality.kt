// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import androidx.compose.ui.input.pointer.PointerType
import com.datamesh.xr.toolkit.input.InputModality

/**
 * The modality of a Compose pointer event on a 2D panel, for
 * [com.datamesh.xr.toolkit.input.InputModalityTracker]: [PointerType.Mouse] is [InputModality.MOUSE],
 * [PointerType.Touch] is [InputModality.SURFACE_TOUCH], and anything else (stylus, eraser, unknown) is null. A pointer
 * type does not tell a hand ray or a controller apart from other input on a panel; to learn the real source of input on
 * a `SpatialPanel`, read `SpatialInputEvent.source` from its `interactionPolicy` (see the toolkit-solvers mapping).
 */
public fun PointerType.toInputModality(): InputModality? = when (this) {
    PointerType.Mouse -> InputModality.MOUSE
    PointerType.Touch -> InputModality.SURFACE_TOUCH
    else -> null
}
