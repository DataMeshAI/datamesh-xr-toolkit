// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.spec

/** Where a device value comes from. Limits from [PRESS] or [ASSUMED] values are flagged in [LayoutLimits.unverified]. */
public enum class Source {
    /** Measured on the device by the toolkit's maintainers. */
    MEASURED,

    /** Read from the device's runtime while the app runs. */
    MEASURED_RUNTIME,

    /** From the platform's documentation. */
    PLATFORM_DOC,

    /** From the vendor's specification. */
    VENDOR_SPEC,

    /** From a press report: not verified. */
    PRESS,

    /** A starting point the toolkit chose: not measured. */
    ASSUMED,
}

/**
 * A device value with where it comes from.
 *
 * @property value the value.
 * @property source where it comes from.
 * @property ref a short reference to the evidence (a document, a checklist item); empty when none.
 * @property note a remark, for example conflicting sources or what was not verified; null when none.
 */
public class Sourced<out T>(
    public val value: T,
    public val source: Source,
    public val ref: String = "",
    public val note: String? = null,
) {
    /** True when [source] is [Source.PRESS] or [Source.ASSUMED]. */
    public val unverified: Boolean get() = source == Source.PRESS || source == Source.ASSUMED

    override fun equals(other: Any?): Boolean =
        other is Sourced<*> && other.value == value && other.source == source && other.ref == ref && other.note == note

    override fun hashCode(): Int = (value.hashCode() * 31 + source.hashCode()) * 31 + ref.hashCode()

    override fun toString(): String = "$value (${source.name.lowercase()}${if (ref.isEmpty()) "" else ", $ref"})"
}

/** How a device shows content over the room. */
public enum class DisplayKind {
    /** The room is seen through the optics; the display adds light, so black is transparent (additive). */
    OPTICAL_SEE_THROUGH,

    /** The room is shown from cameras on an opaque display. */
    VIDEO_PASSTHROUGH,

    /** An opaque display with no view of the room. */
    OPAQUE_VR,
}

/**
 * A display size in pixels.
 *
 * @property widthPx the width.
 * @property heightPx the height.
 */
public class PixelSize(public val widthPx: Int, public val heightPx: Int) {
    override fun equals(other: Any?): Boolean = other is PixelSize && other.widthPx == widthPx && other.heightPx == heightPx

    override fun hashCode(): Int = widthPx * 31 + heightPx

    override fun toString(): String = "${widthPx}x$heightPx"
}

/**
 * A device's display. Values without a source are null.
 *
 * @property kind how it shows the room.
 * @property fovHDeg the horizontal field of view, degrees.
 * @property fovVDeg the vertical field of view, degrees.
 * @property fovDiagDeg the diagonal field of view, degrees (kept apart from [fovHDeg] and [fovVDeg]).
 * @property resolutionPerEye the resolution of each eye's display.
 * @property ppd pixels per degree.
 * @property refreshHz the refresh rate, hertz.
 * @property additiveBlack whether black is transparent.
 */
public class DisplaySpec internal constructor(
    public val kind: Sourced<DisplayKind>,
    public val fovHDeg: Sourced<Double>?,
    public val fovVDeg: Sourced<Double>?,
    public val fovDiagDeg: Sourced<Double>?,
    public val resolutionPerEye: Sourced<PixelSize>?,
    public val ppd: Sourced<Double>?,
    public val refreshHz: Sourced<Double>?,
    public val additiveBlack: Sourced<Boolean>?,
) {
    /** True when [kind] is [DisplayKind.OPTICAL_SEE_THROUGH]. */
    public val seeThrough: Boolean get() = kind.value == DisplayKind.OPTICAL_SEE_THROUGH
}

/**
 * A device's comfort starting points, in angles: the toolkit's layout budgets, not the field of view. Values without a
 * source are null; [LayoutLimits.of] then uses the rule profile's value.
 *
 * @property viewBudgetHDeg the widest one view may span, degrees.
 * @property viewBudgetVDeg the tallest one view may span, degrees.
 * @property minTargetDeg the smallest target, degrees.
 * @property minTargetGapDeg the smallest gap between two targets, degrees.
 * @property minTextArcmin the smallest text (em height), arcminutes.
 * @property minStrokeArcmin the thinnest stroke, arcminutes.
 * @property panelDistanceM the range of distances for panels, metres.
 * @property nearReachM the farthest comfortable reach, metres.
 * @property fontScale the scale applied to text sizes.
 * @property indicatorHalfFovHDeg the horizontal half angle a directional indicator treats as in view, degrees.
 * @property indicatorHalfFovVDeg the vertical half angle a directional indicator treats as in view, degrees.
 */
public class ComfortSpec internal constructor(
    public val viewBudgetHDeg: Sourced<Double>?,
    public val viewBudgetVDeg: Sourced<Double>?,
    public val minTargetDeg: Sourced<Double>?,
    public val minTargetGapDeg: Sourced<Double>?,
    public val minTextArcmin: Sourced<Double>?,
    public val minStrokeArcmin: Sourced<Double>?,
    public val panelDistanceM: Sourced<ClosedFloatingPointRange<Double>>?,
    public val nearReachM: Sourced<Double>?,
    public val fontScale: Sourced<Double>?,
    public val indicatorHalfFovHDeg: Sourced<Double>?,
    public val indicatorHalfFovVDeg: Sourced<Double>?,
)

/**
 * A device's platform behaviour. Values without a source are null.
 *
 * @property fullSpaceScale how much larger the platform draws a panel in Full Space than its nominal size.
 * @property anchors whether the app can create world anchors.
 * @property planes whether the platform tracks planes (floors, tables, walls).
 * @property sceneMeshes whether the platform gives a mesh of the room.
 * @property passthroughControl whether the app can turn passthrough on and off or change it.
 * @property cameraAccess whether the app can read the camera image.
 */
public class PlatformSpec internal constructor(
    public val fullSpaceScale: Sourced<Double>?,
    public val anchors: Sourced<Boolean>?,
    public val planes: Sourced<Boolean>?,
    public val sceneMeshes: Sourced<Boolean>?,
    public val passthroughControl: Sourced<Boolean>?,
    public val cameraAccess: Sourced<Boolean>?,
)

/**
 * What the toolkit knows about one device: plain data, every value with its source. [LayoutLimits.of] intersects it
 * with a [RuleProfile]. Build one with [Builder]; a profile is immutable.
 *
 * The built-in profiles are in [BuiltInDeviceProfiles] (docs/spec/device-profiles.md).
 *
 * @property id the profile's ID, for example `generic-android-xr`.
 * @property display the display.
 * @property comfort the comfort starting points.
 * @property platform the platform behaviour.
 * @property input the input: hands, controllers, the system's pointer and gestures.
 * @property gotchas anchors of the headings in docs/android-xr-gotchas.md that apply to the device, in order.
 */
public class DeviceProfile private constructor(
    public val id: String,
    public val display: DisplaySpec,
    public val comfort: ComfortSpec,
    public val platform: PlatformSpec,
    public val input: InputSpec,
    public val gotchas: List<String>,
    private val tiers: Map<XrStack, SupportTier>,
) {
    /** The toolkit implementations that can run on the device: those whose [tier] is not [SupportTier.NOT_SUPPORTED]. */
    public val stack: Set<XrStack> get() = XrStack.entries.filterTo(LinkedHashSet()) { tier(it) != SupportTier.NOT_SUPPORTED }

    /** How far the toolkit's support goes with [stack] on this device; [SupportTier.NOT_SUPPORTED] when not stated. */
    public fun tier(stack: XrStack): SupportTier = tiers[stack] ?: SupportTier.NOT_SUPPORTED

    /**
     * The names of the values (for example `comfort.viewBudgetHDeg`) whose source is [Source.PRESS] or
     * [Source.ASSUMED], in field order: what a diagnostics readout should flag as not measured.
     */
    public fun unverifiedValues(): List<String> = sourcedValues().filter { it.second.unverified }.map { it.first }

    /** A builder that starts from every value of this profile, with the same [id]. */
    public fun toBuilder(): Builder = Builder(id).also { b ->
        b.displayKind(display.kind).fovHDeg(display.fovHDeg).fovVDeg(display.fovVDeg).fovDiagDeg(display.fovDiagDeg)
            .resolutionPerEye(display.resolutionPerEye).ppd(display.ppd).refreshHz(display.refreshHz)
            .additiveBlack(display.additiveBlack)
        b.viewBudgetHDeg(comfort.viewBudgetHDeg).viewBudgetVDeg(comfort.viewBudgetVDeg).minTargetDeg(comfort.minTargetDeg)
            .minTargetGapDeg(comfort.minTargetGapDeg).minTextArcmin(comfort.minTextArcmin)
            .minStrokeArcmin(comfort.minStrokeArcmin).panelDistanceM(comfort.panelDistanceM)
            .nearReachM(comfort.nearReachM).fontScale(comfort.fontScale)
            .indicatorHalfFovHDeg(comfort.indicatorHalfFovHDeg).indicatorHalfFovVDeg(comfort.indicatorHalfFovVDeg)
        b.fullSpaceScale(platform.fullSpaceScale).anchors(platform.anchors).planes(platform.planes)
            .sceneMeshes(platform.sceneMeshes).passthroughControl(platform.passthroughControl)
            .cameraAccess(platform.cameraAccess)
        b.hands(input.hands).controllers(input.controllers).eyeTracking(input.eyeTracking)
            .systemPointerOnPanels(input.systemPointerOnPanels)
            .systemPointerOn3dNeedsInteractable(input.systemPointerOn3dNeedsInteractable)
            .systemGestures(input.systemGestures).headsetRegistersAsGamepad(input.headsetRegistersAsGamepad)
            .touchpad(input.touchpad)
        b.gotchas(gotchas)
        for ((s, t) in tiers) b.tier(s, t)
    }

    internal fun sourcedValues(): List<Pair<String, Sourced<*>>> = listOf(
        "display.kind" to display.kind, "display.fovHDeg" to display.fovHDeg, "display.fovVDeg" to display.fovVDeg,
        "display.fovDiagDeg" to display.fovDiagDeg, "display.resolutionPerEye" to display.resolutionPerEye,
        "display.ppd" to display.ppd, "display.refreshHz" to display.refreshHz,
        "display.additiveBlack" to display.additiveBlack,
        "comfort.viewBudgetHDeg" to comfort.viewBudgetHDeg, "comfort.viewBudgetVDeg" to comfort.viewBudgetVDeg,
        "comfort.minTargetDeg" to comfort.minTargetDeg, "comfort.minTargetGapDeg" to comfort.minTargetGapDeg,
        "comfort.minTextArcmin" to comfort.minTextArcmin, "comfort.minStrokeArcmin" to comfort.minStrokeArcmin,
        "comfort.panelDistanceM" to comfort.panelDistanceM, "comfort.nearReachM" to comfort.nearReachM,
        "comfort.fontScale" to comfort.fontScale, "comfort.indicatorHalfFovHDeg" to comfort.indicatorHalfFovHDeg,
        "comfort.indicatorHalfFovVDeg" to comfort.indicatorHalfFovVDeg,
        "platform.fullSpaceScale" to platform.fullSpaceScale, "platform.anchors" to platform.anchors,
        "platform.planes" to platform.planes, "platform.sceneMeshes" to platform.sceneMeshes,
        "platform.passthroughControl" to platform.passthroughControl, "platform.cameraAccess" to platform.cameraAccess,
        "input.hands" to input.hands, "input.controllers" to input.controllers, "input.eyeTracking" to input.eyeTracking,
        "input.systemPointerOnPanels" to input.systemPointerOnPanels,
        "input.systemPointerOn3dNeedsInteractable" to input.systemPointerOn3dNeedsInteractable,
        "input.systemGestures" to input.systemGestures,
        "input.headsetRegistersAsGamepad" to input.headsetRegistersAsGamepad, "input.touchpad" to input.touchpad,
    ).mapNotNull { (n, v) -> v?.let { n to it } }

    override fun toString(): String = "DeviceProfile($id)"

    /**
     * Builds a [DeviceProfile]. Every value is optional; the display kind defaults to [DisplayKind.OPTICAL_SEE_THROUGH]
     * ([Source.ASSUMED]), the most conservative.
     *
     * @property id the profile's ID.
     */
    public class Builder(public val id: String) {
        private var kind = Sourced(DisplayKind.OPTICAL_SEE_THROUGH, Source.ASSUMED)
        private var fovHDeg: Sourced<Double>? = null
        private var fovVDeg: Sourced<Double>? = null
        private var fovDiagDeg: Sourced<Double>? = null
        private var resolutionPerEye: Sourced<PixelSize>? = null
        private var ppd: Sourced<Double>? = null
        private var refreshHz: Sourced<Double>? = null
        private var additiveBlack: Sourced<Boolean>? = null
        private var viewBudgetHDeg: Sourced<Double>? = null
        private var viewBudgetVDeg: Sourced<Double>? = null
        private var minTargetDeg: Sourced<Double>? = null
        private var minTargetGapDeg: Sourced<Double>? = null
        private var minTextArcmin: Sourced<Double>? = null
        private var minStrokeArcmin: Sourced<Double>? = null
        private var panelDistanceM: Sourced<ClosedFloatingPointRange<Double>>? = null
        private var nearReachM: Sourced<Double>? = null
        private var fontScale: Sourced<Double>? = null
        private var indicatorHalfFovHDeg: Sourced<Double>? = null
        private var indicatorHalfFovVDeg: Sourced<Double>? = null
        private var fullSpaceScale: Sourced<Double>? = null
        private var anchors: Sourced<Boolean>? = null
        private var planes: Sourced<Boolean>? = null
        private var sceneMeshes: Sourced<Boolean>? = null
        private var passthroughControl: Sourced<Boolean>? = null
        private var cameraAccess: Sourced<Boolean>? = null
        private var hands: Sourced<HandTracking>? = null
        private var controllers: Sourced<Controllers>? = null
        private var eyeTracking: Sourced<Boolean>? = null
        private var systemPointerOnPanels: Sourced<Boolean>? = null
        private var systemPointerOn3dNeedsInteractable: Sourced<Boolean>? = null
        private var systemGestures: Sourced<List<String>>? = null
        private var headsetRegistersAsGamepad: Sourced<Boolean>? = null
        private var touchpad: Sourced<Boolean>? = null
        private var gotchas: List<String> = emptyList()
        private val tiers = LinkedHashMap<XrStack, SupportTier>()

        init {
            require(id.isNotBlank()) { "a device profile needs an ID" }
        }

        /** Sets [DisplaySpec.kind]. */
        public fun displayKind(v: Sourced<DisplayKind>): Builder = apply { kind = v }

        /** Sets [DisplaySpec.fovHDeg]. */
        public fun fovHDeg(v: Sourced<Double>?): Builder = apply { fovHDeg = positive(v, "fovHDeg") }

        /** Sets [DisplaySpec.fovVDeg]. */
        public fun fovVDeg(v: Sourced<Double>?): Builder = apply { fovVDeg = positive(v, "fovVDeg") }

        /** Sets [DisplaySpec.fovDiagDeg]. */
        public fun fovDiagDeg(v: Sourced<Double>?): Builder = apply { fovDiagDeg = positive(v, "fovDiagDeg") }

        /** Sets [DisplaySpec.resolutionPerEye]. */
        public fun resolutionPerEye(v: Sourced<PixelSize>?): Builder = apply { resolutionPerEye = v }

        /** Sets [DisplaySpec.ppd]. */
        public fun ppd(v: Sourced<Double>?): Builder = apply { ppd = positive(v, "ppd") }

        /** Sets [DisplaySpec.refreshHz]. */
        public fun refreshHz(v: Sourced<Double>?): Builder = apply { refreshHz = positive(v, "refreshHz") }

        /** Sets [DisplaySpec.additiveBlack]. */
        public fun additiveBlack(v: Sourced<Boolean>?): Builder = apply { additiveBlack = v }

        /** Sets [ComfortSpec.viewBudgetHDeg]. */
        public fun viewBudgetHDeg(v: Sourced<Double>?): Builder = apply { viewBudgetHDeg = positive(v, "viewBudgetHDeg") }

        /** Sets [ComfortSpec.viewBudgetVDeg]. */
        public fun viewBudgetVDeg(v: Sourced<Double>?): Builder = apply { viewBudgetVDeg = positive(v, "viewBudgetVDeg") }

        /** Sets [ComfortSpec.minTargetDeg]. */
        public fun minTargetDeg(v: Sourced<Double>?): Builder = apply { minTargetDeg = positive(v, "minTargetDeg") }

        /** Sets [ComfortSpec.minTargetGapDeg]. */
        public fun minTargetGapDeg(v: Sourced<Double>?): Builder = apply { minTargetGapDeg = notNegative(v, "minTargetGapDeg") }

        /** Sets [ComfortSpec.minTextArcmin]. */
        public fun minTextArcmin(v: Sourced<Double>?): Builder = apply { minTextArcmin = positive(v, "minTextArcmin") }

        /** Sets [ComfortSpec.minStrokeArcmin]. */
        public fun minStrokeArcmin(v: Sourced<Double>?): Builder = apply { minStrokeArcmin = positive(v, "minStrokeArcmin") }

        /** Sets [ComfortSpec.panelDistanceM]. */
        public fun panelDistanceM(v: Sourced<ClosedFloatingPointRange<Double>>?): Builder = apply {
            require(v == null || (v.value.start > 0.0 && v.value.start <= v.value.endInclusive)) { "panelDistanceM: not a positive range" }
            panelDistanceM = v
        }

        /** Sets [ComfortSpec.nearReachM]. */
        public fun nearReachM(v: Sourced<Double>?): Builder = apply { nearReachM = positive(v, "nearReachM") }

        /** Sets [ComfortSpec.fontScale]. */
        public fun fontScale(v: Sourced<Double>?): Builder = apply { fontScale = positive(v, "fontScale") }

        /** Sets [ComfortSpec.indicatorHalfFovHDeg]. */
        public fun indicatorHalfFovHDeg(v: Sourced<Double>?): Builder = apply { indicatorHalfFovHDeg = positive(v, "indicatorHalfFovHDeg") }

        /** Sets [ComfortSpec.indicatorHalfFovVDeg]. */
        public fun indicatorHalfFovVDeg(v: Sourced<Double>?): Builder = apply { indicatorHalfFovVDeg = positive(v, "indicatorHalfFovVDeg") }

        /** Sets [PlatformSpec.fullSpaceScale]. */
        public fun fullSpaceScale(v: Sourced<Double>?): Builder = apply { fullSpaceScale = positive(v, "fullSpaceScale") }

        /** Sets [PlatformSpec.anchors]. */
        public fun anchors(v: Sourced<Boolean>?): Builder = apply { anchors = v }

        /** Sets [PlatformSpec.planes]. */
        public fun planes(v: Sourced<Boolean>?): Builder = apply { planes = v }

        /** Sets [PlatformSpec.sceneMeshes]. */
        public fun sceneMeshes(v: Sourced<Boolean>?): Builder = apply { sceneMeshes = v }

        /** Sets [PlatformSpec.passthroughControl]. */
        public fun passthroughControl(v: Sourced<Boolean>?): Builder = apply { passthroughControl = v }

        /** Sets [PlatformSpec.cameraAccess]. */
        public fun cameraAccess(v: Sourced<Boolean>?): Builder = apply { cameraAccess = v }

        /** Sets [InputSpec.hands]. */
        public fun hands(v: Sourced<HandTracking>?): Builder = apply { hands = v }

        /** Sets [InputSpec.controllers]. */
        public fun controllers(v: Sourced<Controllers>?): Builder = apply { controllers = v }

        /** Sets [InputSpec.eyeTracking]. */
        public fun eyeTracking(v: Sourced<Boolean>?): Builder = apply { eyeTracking = v }

        /** Sets [InputSpec.systemPointerOnPanels]. */
        public fun systemPointerOnPanels(v: Sourced<Boolean>?): Builder = apply { systemPointerOnPanels = v }

        /** Sets [InputSpec.systemPointerOn3dNeedsInteractable]. */
        public fun systemPointerOn3dNeedsInteractable(v: Sourced<Boolean>?): Builder =
            apply { systemPointerOn3dNeedsInteractable = v }

        /** Sets [InputSpec.systemGestures] (copied). */
        public fun systemGestures(v: Sourced<List<String>>?): Builder =
            apply { systemGestures = v?.let { Sourced(it.value.toList(), it.source, it.ref, it.note) } }

        /** Sets [InputSpec.headsetRegistersAsGamepad]. */
        public fun headsetRegistersAsGamepad(v: Sourced<Boolean>?): Builder = apply { headsetRegistersAsGamepad = v }

        /** Sets [InputSpec.touchpad]. */
        public fun touchpad(v: Sourced<Boolean>?): Builder = apply { touchpad = v }

        /** Sets [DeviceProfile.gotchas] (copied). */
        public fun gotchas(v: List<String>): Builder = apply { gotchas = v.toList() }

        /** Sets the [SupportTier] of [stack] on the device (see [DeviceProfile.tier]). */
        public fun tier(stack: XrStack, tier: SupportTier): Builder = apply { tiers[stack] = tier }

        /** The profile. */
        public fun build(): DeviceProfile = DeviceProfile(
            id,
            DisplaySpec(kind, fovHDeg, fovVDeg, fovDiagDeg, resolutionPerEye, ppd, refreshHz, additiveBlack),
            ComfortSpec(
                viewBudgetHDeg, viewBudgetVDeg, minTargetDeg, minTargetGapDeg, minTextArcmin, minStrokeArcmin,
                panelDistanceM, nearReachM, fontScale, indicatorHalfFovHDeg, indicatorHalfFovVDeg,
            ),
            PlatformSpec(fullSpaceScale, anchors, planes, sceneMeshes, passthroughControl, cameraAccess),
            InputSpec(
                hands, controllers, eyeTracking, systemPointerOnPanels, systemPointerOn3dNeedsInteractable,
                systemGestures, headsetRegistersAsGamepad, touchpad,
            ),
            gotchas, LinkedHashMap(tiers),
        )

        private fun positive(v: Sourced<Double>?, name: String): Sourced<Double>? {
            require(v == null || (v.value > 0.0 && v.value.isFinite())) { "$name: not a positive number" }
            return v
        }

        private fun notNegative(v: Sourced<Double>?, name: String): Sourced<Double>? {
            require(v == null || (v.value >= 0.0 && v.value.isFinite())) { "$name: negative or not finite" }
            return v
        }
    }
}
