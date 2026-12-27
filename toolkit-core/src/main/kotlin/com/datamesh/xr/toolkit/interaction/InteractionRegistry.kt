// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.interaction

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Merges what several input sources report about an app's own controls into one [InteractionState] per control.
 *
 * Controls are registered by key (any stable value with `equals`, such as a string or an enum constant) and declare
 * whether they are toggled or disabled. Each source (a poke state machine, a far pointer, a dwell timer, voice) calls
 * [report] once per frame with its contribution per control key; a report replaces that source's previous one, so a
 * control a source no longer mentions stops being hovered by it. [states] is the merged result:
 *  - the contributions of every source, merged with [InteractionState.merge];
 *  - [InteractionState.toggled] and [InteractionState.disabled] from the control's declaration (contributions' flags are
 *    ignored);
 *  - a disabled control is never hovered, selected or pressed: only its toggled flag is kept.
 *
 * Contributions for keys that are not registered are ignored until the key is registered. Thread-safe: sources may
 * report from any thread.
 *
 * @param K the control key type.
 */
public class InteractionRegistry<K : Any> {
    private val lock = Any()
    private val controls = LinkedHashMap<K, Declaration>()
    private val reports = LinkedHashMap<Any, Map<K, InteractionState>>()
    private val _states = MutableStateFlow<Map<K, InteractionState>>(emptyMap())

    /** The merged state of every registered control, in registration order. A new map on every change. */
    public val states: StateFlow<Map<K, InteractionState>> = _states.asStateFlow()

    /** The merged state of the control [key], or [InteractionState.IDLE] when it is not registered. */
    public fun state(key: K): InteractionState = _states.value[key] ?: InteractionState.IDLE

    /** Registers the control [key] (or updates its declaration if registered). */
    public fun register(key: K, toggled: Boolean = false, disabled: Boolean = false): Unit = change {
        controls[key] = Declaration(toggled, disabled)
    }

    /** Removes the control [key]; its state disappears from [states]. */
    public fun unregister(key: K): Unit = change { controls.remove(key) }

    /** Declares whether the registered control [key] is on. Does nothing for an unregistered key. */
    public fun setToggled(key: K, toggled: Boolean): Unit = change {
        controls[key]?.let { controls[key] = it.copy(toggled = toggled) }
    }

    /** Declares whether the registered control [key] is disabled. Does nothing for an unregistered key. */
    public fun setDisabled(key: K, disabled: Boolean): Unit = change {
        controls[key]?.let { controls[key] = it.copy(disabled = disabled) }
    }

    /**
     * Replaces the contributions of [source] (any stable identity, for example an [Interactor] or the object doing the
     * reporting) with [contributions], by control key. Report an empty map, or call [clear], when the source sees
     * nothing.
     */
    public fun report(source: Any, contributions: Map<K, InteractionState>): Unit = synchronized(lock) {
        // The same contributions as last time: nothing to merge, nothing new in [states].
        val previous = reports[source]
        if (if (contributions.isEmpty()) previous == null else previous == contributions) return
        change { if (contributions.isEmpty()) reports.remove(source) else reports[source] = contributions.toMap() }
    }

    /** Drops every contribution of [source], for example when it stops or loses tracking. */
    public fun clear(source: Any): Unit = change { reports.remove(source) }

    private inline fun change(block: () -> Unit) {
        synchronized(lock) {
            block()
            _states.value = controls.mapValues { (key, declaration) ->
                val merged = InteractionState.merge(reports.values.mapNotNull { it[key] })
                if (declaration.disabled) InteractionState(toggled = declaration.toggled, disabled = true)
                else merged.copy(toggled = declaration.toggled, disabled = false)
            }
        }
    }

    private data class Declaration(val toggled: Boolean, val disabled: Boolean)
}
