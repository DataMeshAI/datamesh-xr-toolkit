// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.spec.XrUiLevel
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/*
 * Data: a UI description reads values only by opaque data IDs (`bind: "data:<id>"` and `{data:<id>}` placeholders in
 * text). The app's data source supplies them, already formatted: the toolkit never interprets, runs or passes back a
 * value. Text from elsewhere (a work order, an alarm) is only shown; an app that passes it to an AI must guard against
 * prompt injection itself.
 */

/**
 * One value as a view shows it.
 *
 * @property text the value as the wearer reads it, already formatted by the app (for example `86.4`); shown as plain
 *   text, never as Markdown or HTML.
 * @property level the value's status: a `value` node draws a warning or an alarm in the theme's warning or failure
 *   colour, with a marker shape so colour is not the only cue.
 * @property on the state of an on/off value, for a switch (`toggle.bind`); null for other values.
 */
public class XrUiDatum(
    public val text: String,
    public val level: XrUiLevel = XrUiLevel.NORMAL,
    public val on: Boolean? = null,
) {
    override fun equals(other: Any?): Boolean = other is XrUiDatum && other.text == text && other.level == level && other.on == on

    override fun hashCode(): Int = (text.hashCode() * 31 + level.hashCode()) * 31 + (on?.hashCode() ?: 0)

    override fun toString(): String = "XrUiDatum($text, $level${if (on != null) ", on=$on" else ""})"

    /** Factories. */
    public companion object {
        /** An on/off value for a switch; [text] is what a placeholder for it shows. */
        @JvmStatic
        public fun of(on: Boolean, text: String = ""): XrUiDatum = XrUiDatum(text, XrUiLevel.NORMAL, on)
    }
}

/**
 * Where a view's data comes from: the app's data provider, by data ID. A view reads each value it shows from
 * [observe] and redraws when it changes. A value that is missing (null) is drawn as a dash, never as stale or made-up
 * data.
 *
 * Implementations must be safe to call from any thread: a pre-display check may call [has] off the main thread.
 */
public interface XrUiData {
    /** True when the source knows [id] (it may still have no value yet). */
    public fun has(id: String): Boolean

    /** The value of [id] as it changes: null while there is none. Return the same flow for the same [id]. */
    public fun observe(id: String): StateFlow<XrUiDatum?>
}

/**
 * An [XrUiData] that the app fills by hand: [set] a value, and every view showing it redraws. An ID is known ([has])
 * once it has been set, until [remove].
 *
 * ```kotlin
 * val data = MutableXrUiData()
 * data.set("pump-b.temp", XrUiDatum("86.4", XrUiLevel.ALARM))
 * ```
 */
public class MutableXrUiData : XrUiData {
    private val flows = ConcurrentHashMap<String, MutableStateFlow<XrUiDatum?>>()
    private val known = ConcurrentHashMap.newKeySet<String>()

    override fun has(id: String): Boolean = id in known

    override fun observe(id: String): StateFlow<XrUiDatum?> = flow(id)

    /** Sets the value of [id] (null clears it but keeps [id] known). */
    public fun set(id: String, value: XrUiDatum?) {
        known += id
        flow(id).value = value
    }

    /** Sets [id] to [text] at [level]. */
    public fun set(id: String, text: String, level: XrUiLevel = XrUiLevel.NORMAL): Unit = set(id, XrUiDatum(text, level))

    /** Forgets [id]: it has no value and is no longer known. */
    public fun remove(id: String) {
        known -= id
        flows[id]?.value = null
    }

    private fun flow(id: String) = flows.getOrPut(id) { MutableStateFlow(null) }
}
