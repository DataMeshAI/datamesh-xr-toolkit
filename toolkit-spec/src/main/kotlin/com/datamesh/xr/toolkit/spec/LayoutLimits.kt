// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

import kotlin.math.max
import kotlin.math.min

/**
 * The effective layout limits: a [RuleProfile] intersected with a [DeviceProfile] (docs/spec/validation.md,
 * "Intersecting profiles"). The validator, the renderer's slots and placement all read these. Get them from [of].
 *
 * Upper limits take the smaller value, lower limits the larger, ranges intersect, and a switch is on only when the rule
 * profile allows it and the device can do it. A value the device does not give comes from the rule profile. Angles are
 * degrees unless the name says arcminutes; distances are metres.
 *
 * @property rule the rule profile.
 * @property device the device profile, or null for the rule profile alone (in CI and tools).
 * @property viewBudgetHDeg the widest one view may span.
 * @property viewBudgetVDeg the tallest one view may span.
 * @property maxCards the most cards one view may show.
 * @property minTargetDeg the smallest target.
 * @property minTargetGapDeg the smallest gap between two targets.
 * @property minTextArcmin the smallest text, em height.
 * @property minStrokeArcmin the thinnest stroke.
 * @property panelDistanceM the distances panels may be at.
 * @property nearReachM the farthest comfortable reach.
 * @property allowFullscreen whether full-view panels are allowed: never on an optical see-through display.
 * @property allowOpaque whether opaque backgrounds are allowed: never on an optical see-through display.
 * @property allowWorld whether the `world` slot is allowed.
 * @property displayKind the device's display kind, or null without a device.
 * @property fontScale the device's text scale, 1 without one.
 * @property fullSpaceScale how much larger the platform draws a panel in Full Space, 1 when unknown. The estimator works
 * at the nominal size; a renderer in Full Space draws panels smaller by this factor.
 * @property indicatorHalfFovHDeg the device's horizontal indicator half angle, or null.
 * @property indicatorHalfFovVDeg the device's vertical indicator half angle, or null.
 * @property additiveBlack whether black is transparent on the device, or null when unknown.
 * @property belowBandDeg the band of the `below` and `dock` slots, degrees below the centre of view: the rule profile's
 * band, with its lower edge kept [FOV_EDGE_MARGIN_DEG] inside the bottom of the device's vertical field of view when
 * the device gives one.
 * @property unverified the names of the limits whose value comes from a device value with a [Source.PRESS] or
 * [Source.ASSUMED] source, in a fixed order: they are starting points, not measurements.
 */
public class LayoutLimits private constructor(
    public val rule: RuleProfile,
    public val device: DeviceProfile?,
    public val viewBudgetHDeg: Double,
    public val viewBudgetVDeg: Double,
    public val maxCards: Int,
    public val minTargetDeg: Double,
    public val minTargetGapDeg: Double,
    public val minTextArcmin: Double,
    public val minStrokeArcmin: Double,
    public val panelDistanceM: ClosedFloatingPointRange<Double>,
    public val nearReachM: Double,
    public val allowFullscreen: Boolean,
    public val allowOpaque: Boolean,
    public val allowWorld: Boolean,
    public val displayKind: DisplayKind?,
    public val fontScale: Double,
    public val fullSpaceScale: Double,
    public val indicatorHalfFovHDeg: Double?,
    public val indicatorHalfFovVDeg: Double?,
    public val additiveBlack: Boolean?,
    public val belowBandDeg: ClosedFloatingPointRange<Double>,
    public val unverified: List<String>,
) {
    /** The rule profile's keep-out radius around the centre of view. */
    public val centralKeepOutDeg: Double get() = rule.centralKeepOutDeg

    /** The rule profile's default slot. */
    public val defaultSlot: XrUiSlot get() = rule.defaultSlot

    /** The rule profile's least confirmation for consequential actions. */
    public val consequentialConfirm: XrUiConfirm get() = rule.consequentialConfirm

    /** True when the display is optical see-through. */
    public val seeThrough: Boolean get() = displayKind == DisplayKind.OPTICAL_SEE_THROUGH

    /** The rule profile's level of [rule] (an [XrUiRules] ID). */
    public fun levelOf(rule: String): RuleLevel = this.rule.levelOf(rule)

    /**
     * The confirmation the renderer uses for an action [registered] at one level and [described] (null when the
     * description does not say): the strongest of the two, raised to [consequentialConfirm] when the action is
     * consequential (registered as anything but [XrUiConfirm.NONE]).
     */
    public fun confirmationFor(registered: XrUiConfirm, described: XrUiConfirm?): XrUiConfirm {
        var c = if (described != null && described.ordinal > registered.ordinal) described else registered
        if (registered != XrUiConfirm.NONE && consequentialConfirm.ordinal > c.ordinal) c = consequentialConfirm
        return c
    }

    /** A canonical text of every value, for hashes and logs. */
    internal fun canonical(): String = buildString {
        append(rule.toJson()).append('|').append(device?.id ?: "-")
        append('|').append(viewBudgetHDeg).append(',').append(viewBudgetVDeg).append(',').append(maxCards)
        append('|').append(minTargetDeg).append(',').append(minTargetGapDeg).append(',').append(minTextArcmin).append(',').append(minStrokeArcmin)
        append('|').append(panelDistanceM.start).append(',').append(panelDistanceM.endInclusive).append(',').append(nearReachM)
        append('|').append(allowFullscreen).append(',').append(allowOpaque).append(',').append(allowWorld)
        append('|').append(displayKind).append(',').append(fontScale).append(',').append(fullSpaceScale)
        append(',').append(indicatorHalfFovHDeg).append(',').append(indicatorHalfFovVDeg).append(',').append(additiveBlack)
        append('|').append(belowBandDeg.start).append(',').append(belowBandDeg.endInclusive)
    }

    override fun toString(): String = "LayoutLimits(${rule.name} x ${device?.id ?: "no device"})"

    public companion object {
        /**
         * How far inside the bottom edge of the device's vertical field of view the `below` band must end, degrees.
         */
        public const val FOV_EDGE_MARGIN_DEG: Double = 1.0

        /**
         * Intersects [rule] with [device] (null: the rule profile alone). The result is [LimitsResult.Incompatible] when
         * the intersection is empty: the panel distance ranges do not overlap, or the view budget is smaller than the
         * smallest view (a card with one line of text and one button, by the layout estimate). A host then refuses every
         * generated view and shows its own static fallback, or voice only.
         *
         * A switch the device cannot honour is a downgrade, not an empty set: on an optical see-through display
         * full-view panels and opaque backgrounds are off, with a note, and views that need them fail `V-LAYOUT-003`.
         *
         * When the device gives a vertical field of view, the `below` band ends at most [FOV_EDGE_MARGIN_DEG] above the
         * bottom of it (half the field of view below the centre), with a note. If what is left between the band's top
         * (or the central keep-out, whichever is lower) and its new end is shorter than the smallest view, the result is
         * [LimitsResult.Incompatible].
         */
        @JvmStatic
        public fun of(rule: RuleProfile, device: DeviceProfile?): LimitsResult {
            val c = device?.comfort
            val unverified = ArrayList<String>()
            val notes = ArrayList<String>()
            val reasons = ArrayList<String>()

            fun upper(name: String, r: Double, d: Sourced<Double>?): Double {
                if (d == null || d.value >= r) return r
                if (d.unverified) unverified += name
                return d.value
            }

            fun lower(name: String, r: Double, d: Sourced<Double>?): Double {
                if (d == null || d.value <= r) return r
                if (d.unverified) unverified += name
                return d.value
            }

            val h = upper("viewBudgetHDeg", rule.viewBudgetHDeg, c?.viewBudgetHDeg)
            val v = upper("viewBudgetVDeg", rule.viewBudgetVDeg, c?.viewBudgetVDeg)
            val target = lower("minTargetDeg", rule.minTargetDeg, c?.minTargetDeg)
            val gap = lower("minTargetGapDeg", rule.minTargetGapDeg, c?.minTargetGapDeg)
            val text = lower("minTextArcmin", rule.minTextArcmin, c?.minTextArcmin)
            val stroke = lower("minStrokeArcmin", rule.minStrokeArcmin, c?.minStrokeArcmin)
            val reach = upper("nearReachM", rule.nearReachM, c?.nearReachM)
            val dr = c?.panelDistanceM
            val lo = max(rule.panelDistanceM.start, dr?.value?.start ?: 0.0)
            val hi = min(rule.panelDistanceM.endInclusive, dr?.value?.endInclusive ?: Double.MAX_VALUE)
            if (dr != null && dr.unverified && (dr.value.start > rule.panelDistanceM.start ||
                    dr.value.endInclusive < rule.panelDistanceM.endInclusive)) unverified += "panelDistanceM"
            if (lo > hi) {
                reasons += "panelDistanceM: the rule profile's ${rule.panelDistanceM.start}..${rule.panelDistanceM.endInclusive} m " +
                    "and the device's ${dr!!.value.start}..${dr.value.endInclusive} m do not overlap"
            }

            val kind = device?.display?.kind?.value
            val seeThrough = kind == DisplayKind.OPTICAL_SEE_THROUGH
            if (rule.allowFullscreen && seeThrough) {
                notes += "fullscreen not possible on optical see-through: full-view panels are off (${device!!.id})"
            }
            if (rule.allowOpaque && seeThrough) {
                notes += "opaque backgrounds not possible on optical see-through: they are off (${device!!.id})"
            }

            val fontScale = c?.fontScale?.value ?: 1.0
            val smallest = XrUiMetrics.smallestViewDeg(fontScale)
            if (smallest.first > h) {
                reasons += "viewBudgetHDeg: $h degrees is narrower than the smallest view (${XrUiMetrics.fmt(smallest.first)} degrees)"
            }
            if (smallest.second > v) {
                reasons += "viewBudgetVDeg: $v degrees is shorter than the smallest view (${XrUiMetrics.fmt(smallest.second)} degrees)"
            }
            var band = rule.belowBandDeg
            val fovV = device?.display?.fovVDeg
            if (fovV != null) {
                val bottom = fovV.value / 2 - FOV_EDGE_MARGIN_DEG
                if (bottom < band.endInclusive) {
                    val top = max(band.start, rule.centralKeepOutDeg)
                    if (bottom - top < smallest.second) {
                        reasons += "belowBandDeg: the device's ${XrUiMetrics.fmt(fovV.value)} degree vertical field of view ends " +
                            "${XrUiMetrics.fmt(fovV.value / 2)} degrees below the centre, which leaves ${XrUiMetrics.fmt(max(0.0, bottom - top))} " +
                            "degrees of the \"below\" band, less than the smallest view (${XrUiMetrics.fmt(smallest.second)} degrees)"
                    } else {
                        notes += "band clamped to the device FOV: \"below\" ends ${XrUiMetrics.fmt(bottom)} degrees below the centre, not " +
                            "${XrUiMetrics.fmt(band.endInclusive)} (${device.id}: ${XrUiMetrics.fmt(fovV.value)} degree vertical field of view)"
                        band = band.start..bottom
                        if (fovV.unverified) unverified += "belowBandDeg"
                    }
                }
            }
            if (reasons.isNotEmpty()) return LimitsResult.Incompatible(rule, device, reasons)

            val limits = LayoutLimits(
                rule = rule, device = device,
                viewBudgetHDeg = h, viewBudgetVDeg = v, maxCards = rule.maxCards,
                minTargetDeg = target, minTargetGapDeg = gap, minTextArcmin = text, minStrokeArcmin = stroke,
                panelDistanceM = lo..hi, nearReachM = reach,
                allowFullscreen = rule.allowFullscreen && !seeThrough,
                allowOpaque = rule.allowOpaque && !seeThrough,
                allowWorld = rule.allowWorld,
                displayKind = kind,
                fontScale = fontScale,
                fullSpaceScale = device?.platform?.fullSpaceScale?.value ?: 1.0,
                indicatorHalfFovHDeg = c?.indicatorHalfFovHDeg?.value,
                indicatorHalfFovVDeg = c?.indicatorHalfFovVDeg?.value,
                additiveBlack = device?.display?.additiveBlack?.value,
                belowBandDeg = band,
                unverified = unverified,
            )
            return LimitsResult.Ok(limits, notes)
        }
    }
}

/** The result of [LayoutLimits.of]. */
public sealed class LimitsResult {
    /**
     * The profiles intersect.
     *
     * @property limits the effective limits.
     * @property notes downgrades, in English: switches the rule profile allows that the device cannot honour.
     */
    public class Ok internal constructor(public val limits: LayoutLimits, public val notes: List<String>) : LimitsResult() {
        override fun toString(): String = "Ok($limits${if (notes.isEmpty()) "" else ", $notes"})"
    }

    /**
     * The intersection is empty: no generated view can be shown.
     *
     * @property rule the rule profile.
     * @property device the device profile.
     * @property reasons why, in English, each starting with the name of the limit.
     */
    public class Incompatible internal constructor(
        public val rule: RuleProfile,
        public val device: DeviceProfile?,
        public val reasons: List<String>,
    ) : LimitsResult() {
        override fun toString(): String = "Incompatible(${rule.name} x ${device?.id ?: "no device"}: $reasons)"
    }

    /** The limits, or throws [IllegalStateException] with the reasons. */
    public fun orThrow(): LayoutLimits = when (this) {
        is Ok -> limits
        is Incompatible -> throw IllegalStateException(toString())
    }
}
