// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.content.res.AssetManager
import com.datamesh.xr.toolkit.kit.industrial.IndustrialKit
import com.datamesh.xr.toolkit.kit.industrial.IndustrialSizes
import com.datamesh.xr.toolkit.render.XrActionRegistry
import com.datamesh.xr.toolkit.entity.FixedPoseLocator
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.render.XrUiPreDisplayCheck
import com.datamesh.xr.toolkit.render.XrUiPreDisplayReport
import com.datamesh.xr.toolkit.render.XrUiProbeConfig
import com.datamesh.xr.toolkit.render.XrUiProbeScene
import com.datamesh.xr.toolkit.spec.XrUiRules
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

    /** The inspection record: the gauge reading, then Submit (held to confirm, the app's name beside it), Add note or Back. */
    const val Record = "views/pump-record.json"

    /** A note to the record, spoken: Save note goes back to the record. */
    const val Note = "views/pump-note.json"

    /**
     * The view "Swap view in 2 s (test)" swaps to from [view] (device check D5): the overview and the details swap
     * with each other, their buttons in the same row below the line of sight; any other view goes to the overview.
     */
    fun swapTarget(view: String): String = if (view == Overview) Details else Overview

    /** Every view of the example. */
    val all: List<String> = listOf(Overview, Details, Sensor, Record, Note)

    /** The JSON text of [path] in [assets]. */
    fun load(assets: AssetManager, path: String): String = assets.open(path).use { it.readBytes().decodeToString() }

    /** The kit the app installs, as a description declares it: `industrial/1.0`. */
    val Kit: String = "${IndustrialKit.NAME}/1.0"

    /**
     * The validator for [limits] (rule profile and device profile), answering from [actions] and [data] as the
     * renderer will, as [check] does: with the industrial kit installed ([withKit], the app's case), its nodes sized by
     * the kit's own estimate; without it, as a host without the kit sees the views (each kit node as its fallback).
     * The app keeps an audit log; the theme draws no light fills (Additive).
     */
    fun validator(limits: LayoutLimits, actions: XrActionRegistry, data: XrUiData, withKit: Boolean = true): XrUiValidator = XrUiValidator(
        limits,
        actions = actions.ids.mapNotNull { id -> actions.consequenceOf(id)?.let { id to it } }.toMap(),
        names = actions.ids.mapNotNull { id -> actions.nameOf(id)?.let { id to it } }.toMap(),
        data = { id -> data.has(id) },
        audit = true,
        kits = if (withKit) listOf(Kit) else emptyList(),
        lightFills = false,
        kitSizes = if (withKit) IndustrialSizes() else null,
    )

    /**
     * The host's pre-display check: the validator, then the geometry probe ([XrUiPreDisplayCheck]). Any error
     * refuses the view, which is then not shown at all. The app keeps an audit log ([PumpAudit]), so consequential
     * actions are allowed; the theme draws no light fills (Additive). On glasses the card's buttons are pressed with
     * the system's pointer: the probe reports them as not probed.
     *
     * [scene] is what the probe's rough cover check reads, once per view on the check's worker: the head pose the
     * cards are placed from and the pumps' fixes ([scene] of a head and a locator). With it the probe reports a card
     * that may cover a pump (`probe.cover`) and the validator a view without an anchor (`V-ANCHOR-001`), both
     * warnings: the view is still shown, and [onReport] gets them ([warnings]).
     */
    fun check(
        scene: () -> XrUiProbeScene? = { null },
        onReport: (XrUiPreDisplayReport) -> Unit = {},
    ): XrUiPreDisplayCheck = XrUiPreDisplayCheck(audit = true, lightFills = false, probe = XrUiProbeConfig(scene = scene), onReport = onReport)

    /** The entities of the scene: the three pumps and pump B's temperature sensor. */
    val sceneEntities: List<String> = Pump.entries.map { it.id } + PumpLayout.SensorEntity

    /** The scene of the cover check: [head] (null before the pumps are placed) and the [locator]'s fixes of [sceneEntities]. */
    fun scene(head: Pose3?, locator: FixedPoseLocator): XrUiProbeScene? =
        head?.let { h -> XrUiProbeScene(h, sceneEntities.associateWith { locator.fix(it) }) }

    /** The cover and anchor warnings of a [report], as log lines: `probe.cover` and `V-ANCHOR-001`. */
    fun warnings(report: XrUiPreDisplayReport): List<String> =
        report.validation.findings.filter { it.rule == XrUiRules.ANCHOR_001 }.map { "${report.viewId}: $it" } +
            (report.probe?.issues ?: emptyList()).filter { it.code == "probe.cover" }.map { "${report.viewId}: $it" }
}
