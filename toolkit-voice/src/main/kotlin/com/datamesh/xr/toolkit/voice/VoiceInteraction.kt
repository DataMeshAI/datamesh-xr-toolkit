// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.voice

import com.datamesh.xr.toolkit.interaction.InteractionRegistry
import com.datamesh.xr.toolkit.interaction.InteractionState
import com.datamesh.xr.toolkit.interaction.Interactor
import com.datamesh.xr.toolkit.interaction.InteractorKind

/** The interactor [VoiceCommands] reports as: [InteractorKind.VOICE], no hand. */
public val VoiceInteractor: Interactor = Interactor(InteractorKind.VOICE)

/**
 * The [InteractorKind.VOICE] contribution for the command heard last: the control [keyOf] maps [heardLabel] to is
 * selected by voice, so its state reads [InteractionState.heard]. Empty when nothing is heard or [keyOf] returns null.
 */
public fun <K : Any> heardContribution(heardLabel: String?, keyOf: (String) -> K?): Map<K, InteractionState> {
    val key = heardLabel?.let(keyOf) ?: return emptyMap()
    return mapOf(key to InteractionState(selectedBy = setOf(VoiceInteractor)))
}

/**
 * Keeps [registry] told which control was heard: while [VoiceCommands.heard] names a command, the control [keyOf]
 * maps its label to is selected by [VoiceInteractor] (its state reads [InteractionState.heard]); when the mark clears,
 * so does the contribution. Runs until cancelled, for example in a `LaunchedEffect` next to [VoiceCommands.run]:
 *
 * ```kotlin
 * LaunchedEffect(voice) { voice.reportHeardTo(registry) { label -> label.takeIf { it in registeredLabels } } }
 * ```
 */
public suspend fun <K : Any> VoiceCommands.reportHeardTo(registry: InteractionRegistry<K>, keyOf: (String) -> K?): Nothing {
    try {
        heard.collect { label ->
            val contribution = heardContribution(label, keyOf)
            if (contribution.isEmpty()) registry.clear(this) else registry.report(this, contribution)
        }
    } finally {
        registry.clear(this)
    }
}
