// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.conformance

import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.InputModality
import com.datamesh.xr.toolkit.input.InputModalityTracker
import com.datamesh.xr.toolkit.input.ModalityConfig
import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.entity.FixConfidence
import com.datamesh.xr.toolkit.interaction.InputArbiter
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.BesideAnchor
import com.datamesh.xr.toolkit.solvers.BesideAnchorConfig
import com.datamesh.xr.toolkit.solvers.CardPlacement
import com.datamesh.xr.toolkit.solvers.DirectionalIndicatorConfig
import com.datamesh.xr.toolkit.solvers.EntityHighlight
import com.datamesh.xr.toolkit.solvers.EntityIndicator
import com.datamesh.xr.toolkit.solvers.HighlightStyle
import java.util.Locale

/**
 * The script subjects of `conformance/README.md` (`input-modality`, `input-arbiter`, `anchor-arrow`, `beside-anchor`): cases with
 * `"recording": null` and a `script` of steps, one output line per step. None reads hands.
 */
internal object ScriptSubjects {
    /** Script subjects whose outputs are all discrete; the generator's margin guard applies to them. */
    val names = setOf("input-modality", "input-arbiter")

    /**
     * Script subjects with continuous outputs, scripted with margins of at least a degree instead of the margin guard.
     * The Godot plugin implements them too.
     */
    val scriptedWithMargins = setOf("anchor-arrow")

    /** Script subjects only this runner implements so far (the Godot plugin reports them as skipped). */
    val kotlinOnly = setOf("beside-anchor")

    /** Every script subject. */
    val all = names + scriptedWithMargins + kotlinOnly

    fun run(s: ConformanceRunner.Scenario): ConformanceRunner.Run {
        val steps = requireNotNull(s.script) { "subject ${s.subject} needs a \"script\"" }
        var t = 0L
        val step: (Map<*, *>) -> Map<String, Any?> = when (s.subject) {
            "input-modality" -> modality(s.config) { t }
            "input-arbiter" -> arbiter(s.config)
            "anchor-arrow" -> anchorArrow(s.config)
            "beside-anchor" -> besideAnchor(s.config)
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

    /** The eye of the `anchor-arrow` steps' head, ActivitySpace metres. */
    private val Eye = Vec3(0f, 1.6f, 0f)

    /** A step's head: the eye at [Eye], turned yawDeg about +Y, then pitchDeg about its +X. */
    private fun headOf(o: Map<*, *>): Pose3 {
        val h = o["head"] as Map<*, *>? ?: throw IllegalArgumentException("step $o has no \"head\"")
        val yaw = CardPlacement.rad((h["yawDeg"] as Double).toFloat())
        val pitch = CardPlacement.rad((h["pitchDeg"] as Double? ?: 0.0).toFloat())
        return Pose3(Eye, Quat.axisAngle(Vec3.UP, yaw) * Quat.axisAngle(Vec3.RIGHT, pitch))
    }

    private fun floats(v: Any?): List<Float> = (v as List<*>).map { (it as Double).toFloat() }

    /**
     * `beside-anchor`: each step places one card with a new [BesideAnchor] (no side memory), as the renderer does. The
     * limits keys (`viewBudgetHDeg`, `viewBudgetVDeg` and the optional `fovHDeg`, `fovVDeg`) set the two angles by
     * [BesideAnchorConfig.halfLimitDeg]; without them, `maxYawFromGazeDeg` and `maxPitchFromGazeDeg` are used as given.
     */
    private fun besideAnchor(config: Map<*, *>): (Map<*, *>) -> Map<String, Any?> {
        val keys = setOf(
            "gapDeg", "minDistanceM", "maxDistanceM", "maxYawFromGazeDeg", "preferRight", "defaultExtentM", "maxPitchFromGazeDeg",
            "fovHDeg", "fovVDeg", "viewBudgetHDeg", "viewBudgetVDeg",
        )
        val extra = config.keys.map { it.toString() } - keys
        require(extra.isEmpty()) { "unknown config keys $extra" }
        val d = BesideAnchorConfig()
        fun f(key: String, default: Float) = (config[key] as Double?)?.toFloat() ?: default
        val budgetH = config["viewBudgetHDeg"] as Double?
        val budgetV = config["viewBudgetVDeg"] as Double?
        val c = BesideAnchorConfig(
            gapDeg = f("gapDeg", d.gapDeg), minDistanceM = f("minDistanceM", d.minDistanceM), maxDistanceM = f("maxDistanceM", d.maxDistanceM),
            maxYawFromGazeDeg = budgetH?.let { BesideAnchorConfig.halfLimitDeg(config["fovHDeg"] as Double?, it) } ?: f("maxYawFromGazeDeg", d.maxYawFromGazeDeg),
            preferRight = config["preferRight"] as Boolean? ?: d.preferRight,
            defaultExtentM = f("defaultExtentM", d.defaultExtentM),
            maxPitchFromGazeDeg = budgetV?.let { BesideAnchorConfig.halfLimitDeg(config["fovVDeg"] as Double?, it) } ?: f("maxPitchFromGazeDeg", d.maxPitchFromGazeDeg),
        )
        return { o ->
            val head = headOf(o)
            require("fix" in o) { "step $o has no \"fix\"" }
            val fix = (o["fix"] as Map<*, *>?)?.let {
                val p = floats(it["position"])
                val e = it["extent"]?.let { v -> floats(v) }
                val conf = FixConfidence.valueOf(it["confidence"] as String)
                if (conf == FixConfidence.LOST) EntityFix.lost(0) else EntityFix(Pose3(Vec3(p[0], p[1], p[2])), e?.let { v -> Vec3(v[0], v[1], v[2]) }, conf, 0)
            }
            val card = o["card"] as Map<*, *>? ?: throw IllegalArgumentException("step $o has no \"card\"")
            val solver = BesideAnchor(c)
            val pose = fix?.let { solver.update(head, it, (card["widthM"] as Double).toFloat(), (card["heightM"] as Double).toFloat()) }
            val at = pose?.position ?: Vec3.ZERO
            linkedMapOf(
                "placed" to (pose != null),
                "x" to at.x, "y" to at.y, "z" to at.z,
                "onRight" to (pose != null && solver.onRight),
                "fallbackToRow" to (pose != null && !solver.fits),
            )
        }
    }

    private fun anchorArrow(config: Map<*, *>): (Map<*, *>) -> Map<String, Any?> {
        val extra = config.keys.map { it.toString() } - setOf("halfFovHorizontalDeg", "halfFovVerticalDeg", "hysteresisDeg", "edgeInset", "highlight")
        require(extra.isEmpty()) { "unknown config keys $extra" }
        val d = DirectionalIndicatorConfig()
        fun f(key: String, default: Float) = (config[key] as Double?)?.toFloat() ?: default
        val arrow = EntityIndicator(
            DirectionalIndicatorConfig(
                f("halfFovHorizontalDeg", d.halfFovHorizontalDeg), f("halfFovVerticalDeg", d.halfFovVerticalDeg),
                f("hysteresisDeg", d.hysteresisDeg), f("edgeInset", d.edgeInset),
            ),
        )
        val style = HighlightStyle.valueOf(config["highlight"] as String? ?: "OUTLINE")
        return { o ->
            val h = o["head"] as Map<*, *>? ?: throw IllegalArgumentException("step $o has no \"head\"")
            val yaw = CardPlacement.rad((h["yawDeg"] as Double).toFloat())
            val pitch = CardPlacement.rad((h["pitchDeg"] as Double? ?: 0.0).toFloat())
            val head = Pose3(Eye, Quat.axisAngle(Vec3.UP, yaw) * Quat.axisAngle(Vec3.RIGHT, pitch))
            require("fix" in o) { "step $o has no \"fix\"" }
            val fix = (o["fix"] as Map<*, *>?)?.let {
                val p = (it["position"] as List<*>).map { v -> (v as Double).toFloat() }
                val c = FixConfidence.valueOf(it["confidence"] as String)
                if (c == FixConfidence.LOST) EntityFix.lost(0) else EntityFix(Pose3(Vec3(p[0], p[1], p[2])), null, c, 0)
            }
            val state = arrow.update(head, fix)
            val hl = EntityHighlight.of(style, fix)
            linkedMapOf(
                "arrow" to state.outOfView,
                "x" to state.x, "y" to state.y, "rotationDeg" to state.rotationDeg,
                "highlight" to when { !hl.visible -> "HIDDEN"; hl.dashed -> "DASHED"; else -> "SOLID" },
            )
        }
    }
}
