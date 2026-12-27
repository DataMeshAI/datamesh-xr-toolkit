// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.conformance

import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.InputModality
import com.datamesh.xr.toolkit.input.InputModalityTracker
import com.datamesh.xr.toolkit.input.ModalityConfig
import com.datamesh.xr.toolkit.interaction.InputArbiter
import java.util.Locale

/**
 * The script subjects of `conformance/README.md` (`input-modality`, `input-arbiter`): cases with `"recording": null`
 * and a `script` of steps, one output line per step. Neither reads hands.
 */
internal object ScriptSubjects {
    val names = setOf("input-modality", "input-arbiter")

    fun run(s: ConformanceRunner.Scenario): ConformanceRunner.Run {
        val steps = requireNotNull(s.script) { "subject ${s.subject} needs a \"script\"" }
        var t = 0L
        val step: (Map<*, *>) -> Map<String, Any?> = when (s.subject) {
            "input-modality" -> modality(s.config) { t }
            "input-arbiter" -> arbiter(s.config)
            else -> throw IllegalArgumentException("unknown script subject ${s.subject}")
        }
        val lines = steps.mapIndexed { i, raw ->
            val o = raw as Map<*, *>
            t = (o["t"] as Double? ?: throw IllegalArgumentException("step $i has no \"t\"")).toLong()
            linkedMapOf<String, Any?>("i" to i, "t" to t) + step(o)
        }
        return ConformanceRunner.Run(lines, emptyList())
    }

    private fun modality(config: Map<*, *>, clock: () -> Long): (Map<*, *>) -> Map<String, Any?> {
        val extra = config.keys.map { it.toString() } - setOf("enabled", "holdMs", "useHeadForGaze")
        require(extra.isEmpty()) { "unknown config keys $extra" }
        val d = ModalityConfig()
        val tracker = InputModalityTracker(
            ModalityConfig(
                enabled = (config["enabled"] as List<*>?)?.map { InputModality.valueOf(it as String) }?.toSet() ?: d.enabled,
                useHeadForGaze = config["useHeadForGaze"] as Boolean? ?: d.useHeadForGaze,
                holdMs = (config["holdMs"] as Double?)?.toLong() ?: d.holdMs,
            ),
            clock,
        )
        return { o ->
            when {
                "report" in o -> tracker.report(InputModality.valueOf(o["report"] as String))
                "override" in o -> tracker.override((o["override"] as String?)?.let { InputModality.valueOf(it) })
                else -> throw IllegalArgumentException("unknown step $o")
            }
            linkedMapOf("active" to tracker.active.value?.name)
        }
    }

    private fun arbiter(config: Map<*, *>): (Map<*, *>) -> Map<String, Any?> {
        require(config.isEmpty()) { "unknown config keys ${config.keys}" }
        val arbiter = InputArbiter()
        val frame = HandsFrame(HandFrame(HandSide.LEFT, true, emptyMap()), HandFrame(HandSide.RIGHT, true, emptyMap()))
        fun side(v: Any?) = HandSide.valueOf((v as String).uppercase(Locale.ROOT))
        fun name(side: HandSide) = side.name.lowercase(Locale.ROOT)
        return { o ->
            val result: Any? = when {
                "claim" in o -> (o["claim"] as Map<*, *>).let {
                    arbiter.claim(
                        side(it["side"]), it["owner"] as String, (it["priority"] as Double).toInt(),
                        (it["distanceM"] as Double).toFloat(), it["engaged"] as Boolean? ?: false,
                    )
                }
                "release" in o -> (o["release"] as Map<*, *>).let { arbiter.release(side(it["side"]), it["owner"] as String); null }
                "frameFor" in o -> arbiter.frameFor(o["frameFor"] as String, frame).let { f ->
                    HandSide.entries.filter { f.hand(it) != null }.map { name(it) }
                }
                o["reset"] == true -> { arbiter.reset(); null }
                else -> throw IllegalArgumentException("unknown step $o")
            }
            linkedMapOf("result" to result, "left" to arbiter.owner(HandSide.LEFT), "right" to arbiter.owner(HandSide.RIGHT))
        }
    }
}
