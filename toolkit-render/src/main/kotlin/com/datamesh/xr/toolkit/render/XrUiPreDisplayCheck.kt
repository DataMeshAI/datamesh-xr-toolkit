// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.spec.ValidationReport
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiIssue
import com.datamesh.xr.toolkit.spec.XrUiValidator

/**
 * What the [pre-display check][XrUiPreDisplayCheck] found for one description, accepted or refused.
 *
 * @property viewId the description's `id`.
 * @property validation the validator's report (the static checks).
 * @property probe the geometry probe's report, or null when the validator refused the view (the probe then does not
 *   run).
 * @property validateNanos how long the validator took, nanoseconds (wall clock).
 * @property probeNanos how long the probe took, nanoseconds; 0 when it did not run.
 */
public class XrUiPreDisplayReport internal constructor(
    public val viewId: String,
    public val validation: ValidationReport,
    public val probe: XrUiProbeReport?,
    public val validateNanos: Long,
    public val probeNanos: Long,
) {
    /** Whether the view may be shown: no error from the validator or the probe. */
    public val ok: Boolean get() = validation.ok && probe?.ok != false

    override fun toString(): String = "XrUiPreDisplayReport($viewId: ${if (ok) "shown" else "refused"}, validator " +
        "${validateNanos / 1000} us, probe ${probeNanos / 1000} us)\n$validation" + (probe?.let { "\n$it" } ?: "")
}

/**
 * The pre-display checks of a host with layout limits (docs/render.md, "Pre-display checks"), in release builds as
 * well as in debug: the validator ([XrUiValidator]: structure, references, the rule and device profiles' rules over
 * the layout estimate) and then, when it passes, the geometry probe ([XrUiProbe]). Each [com.datamesh.xr.toolkit.spec.Finding]
 * becomes an [XrUiIssue] with the rule ID as its code; the probe's issues keep their `probe.*` codes.
 *
 * A host made with layout limits uses one by default; pass your own to set [audit], the probe's settings or
 * [onReport], or [XrUiCheck.None] to turn the checks off. The validator reads the host's registry, data source and
 * installed kits (with their nodes' sizes); the probe places the cards at those sizes. Controls inside a kit's nodes
 * are not probed.
 *
 * @param audit whether the app records consequential actions (an audit store): without one, `IndustrialGlasses`
 *   refuses any view with a consequential action (`V-ACT-003`). The validator also reads the names the app registered
 *   ([XrAction.name]): `IndustrialGlasses` refuses a button for an action that needs a confirmation and has none
 *   (`V-ACT-004`).
 * @param lightFills whether the theme draws light fills (refused on optical see-through, `V-SEE-001`).
 * @param probe the geometry probe's settings: which input handles each slot, where the panels are, and the scene
 *   ([XrUiProbeConfig.scene]). The scene is read once per description: when it has a found fix, the validator is told
 *   the scene has entities (`V-ANCHOR-001`), and the probe checks the cards against them (`probe.cover`, a warning).
 * @param onReport receives the report of every description checked, accepted or refused, on the worker thread: the
 *   probe's not-probed targets and the time each stage took. Keep it short and thread-safe.
 */
public class XrUiPreDisplayCheck(
    private val audit: Boolean = false,
    private val lightFills: Boolean = false,
    private val probe: XrUiProbeConfig = XrUiProbeConfig(),
    private val onReport: (XrUiPreDisplayReport) -> Unit = {},
) : XrUiCheck {
    /** The report of the last description checked, or null before the first. */
    @Volatile
    public var last: XrUiPreDisplayReport? = null
        private set

    override fun check(doc: XrUiDoc, host: XrUiHost): List<XrUiIssue> {
        val limits = host.limits ?: return listOf(XrUiIssue(com.datamesh.xr.toolkit.spec.XrUiSeverity.ERROR, "render.check", "",
            "the pre-display check needs layout limits: make the host with LayoutLimits.of(rule, device)", 0, 0))
        val actions = HashMap<String, XrUiConfirm>()
        for (id in host.actions.ids) actions[id] = host.actions.consequenceOf(id)!!
        val data = host.data
        val t0 = System.nanoTime()
        val kits = host.kitSet
        val scene = probe.scene()
        val sceneEntities = scene != null && scene.entities.values.any { it.found }
        val validation = XrUiValidator(limits, actions, host.actions.names(), { data.has(it) }, audit, kits.ids, lightFills, kits.sizes,
            sceneEntities).validate(doc)
        val t1 = System.nanoTime()
        val probeReport = if (validation.ok) XrUiProbe(limits, probe).probe(doc, host.actions, host.defaultSlot, kits, scene) else null
        val t2 = System.nanoTime()
        val report = XrUiPreDisplayReport(doc.id, validation, probeReport, t1 - t0, if (probeReport != null) t2 - t1 else 0L)
        last = report
        onReport(report)
        val issues = ArrayList<XrUiIssue>(validation.findings.size + (probeReport?.issues?.size ?: 0))
        for (f in validation.findings) issues += XrUiIssue(f.severity, f.rule, f.path, f.message, 0, 0)
        if (probeReport != null) issues += probeReport.issues
        return issues
    }
}
