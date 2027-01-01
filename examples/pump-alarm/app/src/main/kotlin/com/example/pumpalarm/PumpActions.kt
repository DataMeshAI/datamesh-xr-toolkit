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

    /**
     * What the wearer confirms when holding Submit: the app's name for [RecordSubmit], shown beside the button and in
     * every confirmation prompt. A view's label is written by whoever made the view (a model, here a file); this name
     * is the app's, so a view cannot make the wearer confirm a submit labelled as something else.
     */
    const val RecordSubmitName = "Submit record"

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
     * ([XrUiConfirm.NONE]); submitting the record is held to confirm ([XrUiConfirm.HOLD]), with its name
     * ([RecordSubmitName]). The app decides that, not the description, which can only make a confirmation stronger. [onInvoke] gets every call (for the audit log);
     * [navigate] the view to show; [submit] the record's fields (it decides, with [submittable], whether to keep them).
     */
    fun registry(
        onInvoke: (XrActionCall) -> Unit = {},
        navigate: (String) -> Unit = {},
        submit: (Map<String, String>) -> Unit = {},
    ): XrActionRegistry {
        val registry = XrActionRegistry()
        for ((id, view) in views) registry.register(XrAction(id, XrUiConfirm.NONE) { call -> onInvoke(call); navigate(view) })
        registry.register(XrAction(RecordSubmit, XrUiConfirm.HOLD, RecordSubmitName) { call -> onInvoke(call); submit(call.fields) })
        return registry
    }

    /** The record's fields: the gauge reading (`industrial.numberConfirm`) and the observation (`industrial.voiceField`). */
    const val GaugeReading = "gaugeReading"
    const val Observation = "observation"

    /** Whether a record with [fields] can be submitted: only with at least one confirmed, non-blank field. */
    fun submittable(fields: Map<String, String>): Boolean = fields.values.any { it.isNotBlank() }

    /**
     * How a run of [actionId] with [fields] ended, for the audit log: for [RecordSubmit], `submitted` or
     * `refused: empty record` (the action runs once the hold completes, and the app then refuses an empty record);
     * null for the other actions, which cannot be refused.
     */
    fun outcome(actionId: String, fields: Map<String, String>): String? = when {
        actionId != RecordSubmit -> null
        submittable(fields) -> "submitted"
        else -> "refused: empty record"
    }

    /**
     * What the app says after a submit with [fields]. The fields are set only once the wearer has confirmed them (the
     * reading digit by digit, the note by "Done"); without the industrial kit they fall back to hints and arrive empty.
     * An empty record is never submitted.
     */
    fun submitMessage(fields: Map<String, String>): String = when {
        !submittable(fields) -> "Not submitted: confirm a reading or a note first"
        else -> "Record submitted: " + listOfNotNull(
            "reading".takeIf { !fields[GaugeReading].isNullOrBlank() },
            "note".takeIf { !fields[Observation].isNullOrBlank() },
        ).joinToString(" and ")
    }
}
