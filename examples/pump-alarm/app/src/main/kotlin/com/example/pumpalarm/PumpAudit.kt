// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.util.Log
import com.datamesh.xr.toolkit.render.XrActionCall

/**
 * The example's audit log: every action a view runs, with the view and how the wearer confirmed it (a pointer or
 * key hold, TalkBack or voice: [XrActionCall.confirmedWith]; `none` for a tap), to logcat
 * (tag `PumpAlarm`) and to [entries]. A real app keeps this in its own audit store; the rule profile for industrial
 * glasses accepts consequential actions only when there is one.
 */
class PumpAudit {
    /** The calls so far, oldest first. */
    val entries: List<String> get() = synchronized(log) { log.toList() }

    private val log = ArrayList<String>()

    /**
     * Records [call] at [timeMs], with its [outcome] when the action can end more than one way (a submit that was
     * refused is logged as refused, not as if it went through; [PumpActions.outcome]).
     */
    fun record(call: XrActionCall, timeMs: Long, outcome: String? = null) {
        // confirmedBy is only the strength (HOLD for every confirmation); confirmedWith is how it was given.
        val line = line(timeMs, call.actionId, call.viewId, call.confirmedBy.name, call.confirmedWith?.name, outcome)
        synchronized(log) { log += line }
        runCatching { Log.i(PumpDevice.LogTag, "audit: $line") }
    }

    companion object {
        /** One audit line: `outcome=` is added only when there is one. */
        fun line(timeMs: Long, actionId: String, viewId: String?, confirmedBy: String, confirmedWith: String?, outcome: String?): String =
            "$timeMs $actionId view=$viewId confirmedBy=$confirmedBy confirmedWith=${confirmedWith ?: "none"}" +
                (outcome?.let { " outcome=$it" } ?: "")
    }
}
