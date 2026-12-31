// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiLevel
import java.io.File

/** The pump views of conformance/ui (synthetic data), with the actions and data they use. */
internal object Pump {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile && File(it, "conformance/ui").isDirectory }

    /** A fixture of conformance/ui, for example `pump-overview`. */
    fun json(name: String): String = File(root, "conformance/ui/$name.json").readText()

    val views: List<String> = listOf("pump-overview", "pump-details", "pump-sensor", "pump-record", "pump-note")

    /** The actions of the three views, each recording its calls in [calls]. */
    fun actions(calls: MutableList<XrActionCall> = mutableListOf()): XrActionRegistry = XrActionRegistry()
        .register(XrAction("view.sensor", XrUiConfirm.NONE) { calls += it })
        .register(XrAction("view.details", XrUiConfirm.NONE) { calls += it })
        .register(XrAction("view.note", XrUiConfirm.NONE) { calls += it })
        .register(XrAction("view.record", XrUiConfirm.NONE) { calls += it })
        .register(XrAction("view.overview", XrUiConfirm.NONE) { calls += it })
        .register(XrAction("record.submit", XrUiConfirm.HOLD, "Submit record") { calls += it })

    fun data(): MutableXrUiData = MutableXrUiData().apply {
        set("pump-b.temp", XrUiDatum("86.4", XrUiLevel.ALARM))
        set("pump-b.temp.series", XrUiDatum("rising"))
        set("gauge-7.pressure", XrUiDatum("4.2", XrUiLevel.NORMAL))
    }
}
