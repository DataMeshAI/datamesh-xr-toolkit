// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.content.res.AssetManager
import com.datamesh.xr.toolkit.render.XrActionRegistry
import com.datamesh.xr.toolkit.render.XrUiPreDisplayCheck
import com.datamesh.xr.toolkit.render.XrUiData
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.XrUiValidator

/**
 * The views of the example, as UI descriptions in `assets/views/`. In a real app they could come from a generator
 * (an AI, a server); here they are fixed files, checked like any other description before they are shown.
 */
object PumpViews {
    /** The alarm overview: one row below the line of sight, pump B's alarm and temperature, Details, Fill in record. */
    const val Overview = "views/pump-overview.json"

    /** Pump B's details beside it: the temperature, its trend (the kit's chart, or its fallback text), Sensor location. */
    const val Details = "views/pump-details.json"

    /** Where the temperature sensor is: the cutaway (or its fallback) and a card beside the sensor. */
    const val Sensor = "views/pump-sensor.json"

    /** The inspection record: the gauge reading, then Submit (held to confirm), Add note or Back. */
    const val Record = "views/pump-record.json"

    /** A note to the record, spoken: Done goes back to the record. */
    const val Note = "views/pump-note.json"

    /** Every view of the example. */
    val all: List<String> = listOf(Overview, Details, Sensor, Record, Note)

    /** The JSON text of [path] in [assets]. */
    fun load(assets: AssetManager, path: String): String = assets.open(path).use { it.readBytes().decodeToString() }

    /**
     * The validator for [limits] (rule profile and device profile), answering from [actions] and [data] as the
     * renderer will, as [check] does. No kit is installed, so the trend node is checked as its fallback; the app keeps
     * an audit log; the theme draws no light fills (Additive).
     */
    fun validator(limits: LayoutLimits, actions: XrActionRegistry, data: XrUiData): XrUiValidator = XrUiValidator(
        limits,
        actions = actions.ids.mapNotNull { id -> actions.consequenceOf(id)?.let { id to it } }.toMap(),
        data = { id -> data.has(id) },
        audit = true,
        kits = emptyList(),
        lightFills = false,
    )

    /**
     * The host's pre-display check: the validator, then the geometry probe ([XrUiPreDisplayCheck]). Any error
     * refuses the view, which is then not shown at all. The app keeps an audit log ([PumpAudit]), so consequential
     * actions are allowed; the theme draws no light fills (Additive). On glasses the card's buttons are pressed with
     * the system's pointer: the probe reports them as not probed.
     */
    fun check(): XrUiPreDisplayCheck = XrUiPreDisplayCheck(audit = true, lightFills = false)
}
