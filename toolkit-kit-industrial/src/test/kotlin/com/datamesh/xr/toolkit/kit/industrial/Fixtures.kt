// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.kit.industrial

import com.datamesh.xr.toolkit.render.MutableXrUiData
import com.datamesh.xr.toolkit.render.XrAction
import com.datamesh.xr.toolkit.render.XrActionCall
import com.datamesh.xr.toolkit.render.XrActionRegistry
import com.datamesh.xr.toolkit.render.XrUiDatum
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiLevel
import com.datamesh.xr.toolkit.voice.SpokenFeedback
import java.io.File

/** The pump views of conformance/ui (synthetic data) and what the kit's tests give them. */
internal object Pump {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile && File(it, "conformance/ui").isDirectory }

    fun json(name: String): String = File(root, "conformance/ui/$name.json").readText()

    val views: List<String> = listOf("pump-overview", "pump-details", "pump-sensor", "pump-record", "pump-note")

    fun actions(calls: MutableList<XrActionCall> = mutableListOf()): XrActionRegistry = XrActionRegistry()
        .register(XrAction("view.sensor", XrUiConfirm.NONE) { calls += it })
        .register(XrAction("view.details", XrUiConfirm.NONE) { calls += it })
        .register(XrAction("view.note", XrUiConfirm.NONE) { calls += it })
        .register(XrAction("view.record", XrUiConfirm.NONE) { calls += it })
        .register(XrAction("view.overview", XrUiConfirm.NONE) { calls += it })
        .register(XrAction("record.submit", XrUiConfirm.HOLD, "Submit record") { calls += it })

    fun data(): MutableXrUiData = MutableXrUiData().apply {
        set("pump-b.temp", XrUiDatum("86.4", XrUiLevel.ALARM))
        set("pump-b.temp.series", XrUiDatum("86.4 °C", XrUiLevel.ALARM))
    }

    /** A rising temperature over 30 minutes, synthetic, with the alarm threshold. */
    fun trend(lines: Int = 1): IndustrialTrend {
        val a = (0..30).map { m -> IndustrialPoint(m * 60_000L, 71.0 + m * 0.5 + (if (m % 4 == 0) 0.4 else 0.0)) }
        val b = (0..30).map { m -> IndustrialPoint(m * 60_000L, 64.0 + m * 0.1) }
        return IndustrialTrend(if (lines == 1) listOf(a) else listOf(a, b),
            listOf(IndustrialThreshold(85.0, "Alarm 85")), "Outlet temperature over 30 min, 86.4 °C now")
    }

    fun trends(): MutableIndustrialTrendData = MutableIndustrialTrendData().apply { set("pump-b.temp.series", trend()) }

    /** Records the cutaways shown and restored. */
    class Cutaways(private val models: Set<String> = setOf("pump-b")) : IndustrialCutaways {
        val log = mutableListOf<String>()
        override fun has(entity: String): Boolean = entity in models
        override fun show(entity: String) { log += "show $entity" }
        override fun restore(entity: String) { log += "restore $entity" }
    }

    /** Records what is spoken. */
    class Spoken : SpokenFeedback {
        val said = mutableListOf<String>()
        override fun speak(text: String) { said += text }
        override fun stop() {}
        override fun close() {}
    }
}
