// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui

import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.interaction.InteractionState

/*
 * How the InteractionState overloads reuse the PressVisual drawing: the state's hover and press become a PressVisual,
 * and its disabled and heard flags fold into the command. The drawing code itself is shared, so both forms look the same.
 */

/** This command, disabled when [state] is, and heard when [state] is. */
internal fun XrCommand.withState(state: InteractionState): XrCommand =
    if (!state.disabled && !state.heard) this else copy(enabled = enabled && !state.disabled, heard = heard || state.heard)

/** Each command with its state, by index. */
internal fun List<XrCommand>.withStates(states: List<InteractionState>): List<XrCommand> = mapIndexed { i, c -> c.withState(states[i]) }
