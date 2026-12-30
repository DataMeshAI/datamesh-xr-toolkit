// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.util.Log
import com.datamesh.xr.toolkit.render.XrActionCall

/**
 * The example's audit log: every action a view runs, with the view and the confirmation it was given, to logcat
 * (tag `PumpAlarm`) and to [entries]. A real app keeps this in its own audit store; the rule profile for industrial
 * glasses accepts consequential actions only when there is one.
 */
class PumpAudit {
    /** The calls so far, oldest first. */
    val entries: List<String> get() = synchronized(log) { log.toList() }

    private val log = ArrayList<String>()

    /** Records [call] at [timeMs]. */
    fun record(call: XrActionCall, timeMs: Long) {
        val line = "$timeMs ${call.actionId} view=${call.viewId} confirmedBy=${call.confirmedBy}"
        synchronized(log) { log += line }
        runCatching { Log.i(PumpDevice.LogTag, "audit: $line") }
    }
}
