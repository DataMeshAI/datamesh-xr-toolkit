// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import com.datamesh.xr.toolkit.render.XrAction
import com.datamesh.xr.toolkit.render.XrActionCall
import com.datamesh.xr.toolkit.render.XrActionRegistry
import com.datamesh.xr.toolkit.spec.XrUiConfirm

/** The actions the views' buttons name, and what the app does for each. */
object PumpActions {
    const val ViewOverview = "view.overview"
    const val ViewDetails = "view.details"
    const val ViewSensor = "view.sensor"
    const val ViewRecord = "view.record"
    const val ViewNote = "view.note"

    /** Submits the inspection record. It has a consequence, so the app registers it as held to confirm. */
    const val RecordSubmit = "record.submit"

    /** The view each navigation action shows. */
    val views: Map<String, String> = mapOf(
        ViewOverview to PumpViews.Overview,
        ViewDetails to PumpViews.Details,
        ViewSensor to PumpViews.Sensor,
        ViewRecord to PumpViews.Record,
        ViewNote to PumpViews.Note,
    )

    /**
     * The registry. Moving between views changes only what is shown, so it runs without a confirmation
     * ([XrUiConfirm.NONE]); submitting the record is held to confirm ([XrUiConfirm.HOLD]). The app decides that, not
     * the description, which can only make a confirmation stronger. [onInvoke] gets every call (for the audit log);
     * [navigate] the view to show; [submit] the record's fields.
     */
    fun registry(
        onInvoke: (XrActionCall) -> Unit = {},
        navigate: (String) -> Unit = {},
        submit: (Map<String, String>) -> Unit = {},
    ): XrActionRegistry {
        val registry = XrActionRegistry()
        for ((id, view) in views) registry.register(XrAction(id, XrUiConfirm.NONE) { call -> onInvoke(call); navigate(view) })
        registry.register(XrAction(RecordSubmit, XrUiConfirm.HOLD) { call -> onInvoke(call); submit(call.fields) })
        return registry
    }

    /**
     * What the app says after a submit with [fields]. The record's fields are kit nodes (a spoken observation, a
     * confirmed number); without the industrial kit they fall back to hints and arrive empty, and an empty record is
     * never submitted.
     */
    fun submitMessage(fields: Map<String, String>): String =
        if (fields.values.all { it.isBlank() }) "Not submitted: the record is empty (its fields need the industrial kit)"
        else "Record submitted"
}
