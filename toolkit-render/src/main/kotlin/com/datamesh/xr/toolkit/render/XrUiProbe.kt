// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.input.FarPointer
import com.datamesh.xr.toolkit.input.FarPointerConfig
import com.datamesh.xr.toolkit.input.FarTarget
import com.datamesh.xr.toolkit.input.HandFrame
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandShape
import com.datamesh.xr.toolkit.input.HandShapeModel
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.input.NearPinchConfig
import com.datamesh.xr.toolkit.input.PanelMapping
import com.datamesh.xr.toolkit.input.PokeButton
import com.datamesh.xr.toolkit.input.PokeConfig
import com.datamesh.xr.toolkit.input.PokeOrPinchButtons
import com.datamesh.xr.toolkit.input.PressPhase
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.RectDp
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.ArPlacement
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.RuleLevel
import com.datamesh.xr.toolkit.spec.XrUiAnchor
import com.datamesh.xr.toolkit.spec.XrUiButton
import com.datamesh.xr.toolkit.spec.XrUiCard
import com.datamesh.xr.toolkit.spec.XrUiColumn
import com.datamesh.xr.toolkit.spec.XrUiConfirm
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiIssue
import com.datamesh.xr.toolkit.spec.XrUiKitNode
import com.datamesh.xr.toolkit.spec.XrUiLayout
import com.datamesh.xr.toolkit.spec.XrUiList
import com.datamesh.xr.toolkit.spec.XrUiNode
import com.datamesh.xr.toolkit.spec.XrUiRow
import com.datamesh.xr.toolkit.spec.XrUiSeverity
import com.datamesh.xr.toolkit.spec.XrUiSlot
import com.datamesh.xr.toolkit.spec.XrUiToggle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Which input handles the controls of a slot's cards, for the [geometry probe][XrUiProbe]. Only the toolkit's own
 * engines can be probed: the system's pointer on a panel cannot be simulated.
 */
public enum class XrUiInput {
    /**
     * The system: an interactive panel's Compose controls, clicked by the system's pointer or touch. Not probed (only
     * the static checks and the geometry); the default for every slot but `hand`.
     */
    SYSTEM,

    /** A fingertip poke or a pinch at the button ([PokeOrPinchButtons]), on a panel within reach. */
    POKE,

    /** The toolkit's far ray and pinch ([FarPointer]), with the system's pointer off on that panel. */
    FAR,

    /** The hand menu ([HandMenuEngine]): palm up, then a poke with the other hand. The default for `hand`. */
    HAND_MENU,
}

/** What the [geometry probe][XrUiProbe] found for one target. */
public enum class XrUiProbeOutcome {
    /** The target's action was triggered exactly once, and no other target's. */
    ONCE,

    /** Nothing was triggered. */
    MISSED,

    /** Another target was triggered (overlapping or too close). */
    WRONG_TARGET,

    /** The target was triggered more than once by one press. */
    REPEATED,

    /** The target is out of reach: farther than the reach of a poke, or past the hand menu's last button. */
    UNREACHABLE,

    /**
     * Not probed: a [system-input][XrUiInput.SYSTEM] target, a disabled control, a card the app places itself (the
     * `world` slot), an item scrolled out of a list, or a hand-menu control that needs a confirmation. See
     * [XrUiProbedTarget.detail].
     */
    NOT_PROBED,
}

/**
 * The settings of the [geometry probe][XrUiProbe]. The defaults are starting points, the same as the engines' own.
 *
 * @property inputs which input handles each slot's controls; a slot not listed is [XrUiInput.SYSTEM]. The default
 *   probes only the hand menu ([DefaultInputs]).
 * @property head the head pose the view is placed from. Only relative positions matter.
 * @property distanceM how far from the eye the cards are placed, metres; null for where [XrUiSpatialPanels] puts them
 *   ([XrUiPlacementConfig.distanceM]), or at arm's reach (`nearReachM`) when the `below` slot's input is
 *   [XrUiInput.POKE] (kept inside `panelDistanceM`; a distance given here is used as it is).
 * @property belowTopDeg where the top edge of the `below` and `dock` row is, degrees below the line of sight; null for
 *   where [XrUiPlacement] puts it (the lower of the band's top and the central keep-out's edge, lowered until clear of
 *   the keep-out). Set it to where your app puts the panel.
 * @property poke the poke thresholds of [XrUiInput.POKE] panels and the hand menu.
 * @property nearPinch the pinch thresholds of [XrUiInput.POKE] panels.
 * @property far the far pointer's thresholds.
 * @property handMenuMetresPerDp the hand menu's scale, metres per dp.
 * @property frameMs the virtual time between two synthetic frames, milliseconds.
 * @property holdMs how long a press of a control that needs a confirmation is held, milliseconds (longer than
 *   [com.datamesh.xr.toolkit.interaction.HoldConfig.holdMs]).
 * @property entityPose where an anchor's entity is, as [XrUiSpatialPanels] is given it, or null when it is not known
 *   (the default: `beside-anchor` cards then join the row).
 * @property reference the centre of view of the `below` and `dock` row ([XrUiPlacementConfig.reference]). With an
 *   anchored entity's fix, the field of view and the keep-out are checked about the line of sight to it.
 *
 * With the constructor that takes a [scene], the probe also checks whether a card may cover an entity of the scene
 * (`probe.cover`, a warning).
 */
public class XrUiProbeConfig(
    public val inputs: Map<XrUiSlot, XrUiInput> = DefaultInputs,
    public val head: Pose3 = HeadPose.DEFAULT,
    public val distanceM: Double? = null,
    public val belowTopDeg: Double? = null,
    public val poke: PokeConfig = PokeConfig(),
    public val nearPinch: NearPinchConfig = NearPinchConfig(),
    public val far: FarPointerConfig = FarPointerConfig(),
    public val handMenuMetresPerDp: Float = ArPlacement.MmPerDpAt1m / 1000f * HandMenuEngine.HandMenuScale,
    public val frameMs: Long = 11L,
    public val holdMs: Long = 700L,
    public val entityPose: (XrUiAnchor) -> EntityFix? = { null },
    public val reference: XrUiPlacementReference = XrUiPlacementReference.ANCHORED_ENTITY,
) {
    /**
     * Settings with a [scene]: the head pose and the entities' fixes, read once per probe on its thread (null while
     * there is none, for example before the head pose is taken). With a scene, the view is placed from its head
     * instead of [head], an anchor's fix that [entityPose] does not find is looked up in its entities by entity ID,
     * and each card in view is checked against every entity with [XrUiPlacement.covers] and [cover]'s margins: a card
     * that may cover one is a `probe.cover` warning, never an error.
     */
    public constructor(
        inputs: Map<XrUiSlot, XrUiInput> = DefaultInputs,
        head: Pose3 = HeadPose.DEFAULT,
        distanceM: Double? = null,
        belowTopDeg: Double? = null,
        poke: PokeConfig = PokeConfig(),
        nearPinch: NearPinchConfig = NearPinchConfig(),
        far: FarPointerConfig = FarPointerConfig(),
        handMenuMetresPerDp: Float = ArPlacement.MmPerDpAt1m / 1000f * HandMenuEngine.HandMenuScale,
        frameMs: Long = 11L,
        holdMs: Long = 700L,
        entityPose: (XrUiAnchor) -> EntityFix? = { null },
        reference: XrUiPlacementReference = XrUiPlacementReference.ANCHORED_ENTITY,
        scene: () -> XrUiProbeScene?,
        cover: XrUiCoverConfig = XrUiCoverConfig.DEFAULT,
    ) : this(inputs, head, distanceM, belowTopDeg, poke, nearPinch, far, handMenuMetresPerDp, frameMs, holdMs, entityPose, reference) {
        sceneValue = scene
        coverValue = cover
    }

    private var sceneValue: () -> XrUiProbeScene? = { null }
    private var coverValue: XrUiCoverConfig = XrUiCoverConfig.DEFAULT

    /** The scene the cover check reads; returns null unless set with the constructor that takes it (no cover check). */
    public val scene: () -> XrUiProbeScene? get() = sceneValue

    /** The cover check's margins. */
    public val cover: XrUiCoverConfig get() = coverValue

    /**
     * These settings placed from [scene]: its head, and its fixes for anchors [entityPose] does not find. The result
     * has no scene of its own (it is resolved), and the same [cover] margins.
     */
    internal fun placedFrom(scene: XrUiProbeScene): XrUiProbeConfig {
        val own = entityPose
        val fixes = scene.entities
        return XrUiProbeConfig(inputs, scene.head, distanceM, belowTopDeg, poke, nearPinch, far, handMenuMetresPerDp, frameMs, holdMs,
            { a -> own(a) ?: fixes[a.entityId] }, reference, { null }, coverValue)
    }

    /** The input of [slot]'s controls. */
    public fun inputOf(slot: XrUiSlot): XrUiInput = inputs[slot] ?: XrUiInput.SYSTEM

    /** Constants. */
    public companion object {
        /** The default [inputs]: the hand menu for `hand`, the system for every other slot. */
        @JvmField
        public val DefaultInputs: Map<XrUiSlot, XrUiInput> = mapOf(XrUiSlot.HAND to XrUiInput.HAND_MENU)
    }
}

/**
 * One control of a view, placed in front of the head as the probe places it (see [XrUiProbe.place]).
 *
 * @property path the control's path in the description, as in its issues.
 * @property label the control's label.
 * @property actionId the action it runs.
 * @property slot the slot of its card.
 * @property input the input that handles it.
 * @property enabled whether it can be used (its action is registered; a switch's needs no confirmation).
 * @property needsHold whether it runs only after a hold.
 * @property panel the pose of its card's panel (+Z out of the face, toward the eye), or null in the hand menu or the
 *   `world` slot.
 * @property rect the control in the panel's frame, metres, or null with [panel].
 * @property menuIndex its button in the hand menu, or -1.
 * @property scrolled whether it is below a list's visible height (it must be scrolled to).
 */
public class XrUiPlacedTarget internal constructor(
    public val path: String,
    public val label: String,
    public val actionId: String,
    public val slot: XrUiSlot,
    public val input: XrUiInput,
    public val enabled: Boolean,
    public val needsHold: Boolean,
    public val panel: Pose3?,
    public val rect: RectM?,
    public val menuIndex: Int,
    public val scrolled: Boolean,
) {
    /** The control's centre in ActivitySpace, or null when it has no fixed place ([panel] is null). */
    public val centre: Vec3? get() {
        val p = panel ?: return null
        val r = rect ?: return null
        return p.transformPoint(Vec3((r.left + r.right) / 2f, (r.bottom + r.top) / 2f, 0f))
    }

    override fun toString(): String = "$path \"$label\" ($input)"
}

/**
 * The probe's result for one control.
 *
 * @property target the control, placed.
 * @property outcome what the probe found.
 * @property sizeDeg the smaller side of the control as seen from the eye, degrees; NaN when it has no fixed place.
 * @property distanceM its centre's distance from the eye, metres; NaN when it has no fixed place.
 * @property detail why, in English: for a system-input target, `system-input target: not probed`.
 */
public class XrUiProbedTarget internal constructor(
    public val target: XrUiPlacedTarget,
    public val outcome: XrUiProbeOutcome,
    public val sizeDeg: Double,
    public val distanceM: Double,
    public val detail: String,
) {
    override fun toString(): String = "${target.path} \"${target.label}\" (${target.input}): $outcome" +
        (if (sizeDeg.isNaN()) "" else ", ${fmt(sizeDeg)} deg") + (if (detail.isEmpty()) "" else ", $detail")
}

/**
 * What the [geometry probe][XrUiProbe] found for one view.
 *
 * @property viewId the description's `id`.
 * @property targets every control, in document order.
 * @property issues the problems: geometry against the layout limits (`probe.fov`, `probe.keep-out`, `probe.size`,
 *   at the levels of `V-LAYOUT-001`, `V-LAYOUT-002` and `V-TGT-001`), a card that may cover an entity of the scene
 *   (`probe.cover`, always a warning) and the engines' results (`probe.reach`, `probe.missed`, `probe.wrong-target`,
 *   `probe.repeated`, always errors).
 * @property notes what the probe could not check as specified, in English: `fov unknown, used view budget` when the
 *   device profile lacks a horizontal or vertical field of view; `no scene: cover not checked` without a scene
 *   ([XrUiProbeConfig.scene]), or with one what the cover check left out ([XrUiCoverReport.notes]).
 * @property frames the synthetic frames fed to the engines.
 * @property elapsedNanos how long the probe took on this device, nanoseconds (wall clock; the frames use virtual
 *   time).
 */
public class XrUiProbeReport internal constructor(
    public val viewId: String,
    public val targets: List<XrUiProbedTarget>,
    public val issues: List<XrUiIssue>,
    public val notes: List<String>,
    public val frames: Int,
    public val elapsedNanos: Long,
) {
    /** Whether no issue is an error. */
    public val ok: Boolean get() = issues.none { it.severity == XrUiSeverity.ERROR }

    /** The controls an engine was run on. */
    public val probed: List<XrUiProbedTarget> get() = targets.filter { it.outcome != XrUiProbeOutcome.NOT_PROBED }

    /** The controls no engine was run on (system input among them). */
    public val notProbed: List<XrUiProbedTarget> get() = targets.filter { it.outcome == XrUiProbeOutcome.NOT_PROBED }

    override fun toString(): String = "XrUiProbeReport($viewId: ${probed.size} probed, ${notProbed.size} not probed, " +
        "$frames frames, ${fmt(elapsedNanos / 1e6)} ms)" + targets.joinToString("") { "\n  $it" } +
        issues.joinToString("") { "\n  $it" } + notes.joinToString("") { "\n  note: $it" }
}

/**
 * The geometry probe, the second of the pre-display checks (docs/render.md, "Pre-display checks"). It places a view
 * in front of the head where the renderer does ([XrUiPlacement], at the layout estimate's sizes), checks every control's angles against the device's
 * field of view (when the device profile gives both its horizontal and vertical field of view), the smallest target
 * and the central keep-out, and then, for each control the toolkit's own engines
 * handle ([XrUiInput.POKE], [XrUiInput.FAR], [XrUiInput.HAND_MENU]), feeds synthetic hand frames (core types only:
 * [HandsFrame], [HandFrame], [Pose3]) to the same engine: a poke, a far aim and pinch, or a palm up and a poke. It
 * checks that the control's action is triggered exactly once and no other control's is. Actions are only recorded,
 * never run. System-input controls ([XrUiInput.SYSTEM]) get the geometry checks only and are reported as
 * `system-input target: not probed`.
 *
 * It proves that our engines reach every control with ideal hand data, not that real hands find it comfortable: test
 * that on the device. It runs in virtual time with no wall clock, on any thread; it does not depend on toolkit-sim.
 *
 * @param limits the effective layout limits (rule profile and device profile).
 * @param config the probe's settings.
 */
public class XrUiProbe(private val limits: LayoutLimits, private val config: XrUiProbeConfig = XrUiProbeConfig()) {
    /**
     * Places [doc]'s controls as the probe does: the cards with their estimated sizes where [XrUiPlacement] puts them
     * (the `below` and `dock` row's top at [XrUiProbeConfig.belowTopDeg] when set; `beside-anchor` cards beside the
     * entities [XrUiProbeConfig.entityPose] finds, in the row otherwise), at [XrUiProbeConfig.distanceM] when set; `hand` controls in the hand menu. [actions] says which controls are enabled and
     * which need a hold; a card without a slot goes to [defaultSlot]. With a [scene][XrUiProbeConfig.scene], from its
     * head and with its fixes, as [probe] places them.
     */
    @JvmOverloads
    public fun place(
        doc: XrUiDoc,
        actions: XrActionRegistry,
        defaultSlot: XrUiSlot = limits.defaultSlot,
        kits: List<XrUiKitRenderer> = emptyList(),
    ): List<XrUiPlacedTarget> {
        val scene = config.scene() ?: return Placer(doc, actions, defaultSlot, XrUiKitSet.from(kits)).also { it.place() }.out
        return XrUiProbe(limits, config.placedFrom(scene)).place(doc, actions, defaultSlot, kits)
    }

    /**
     * Probes [doc] with [actions] (see [XrUiProbe]); a card without a slot goes to [defaultSlot]. With [kits], the kit
     * nodes they draw are sized by the kit's estimate; their own controls are not probed.
     */
    @JvmOverloads
    public fun probe(
        doc: XrUiDoc,
        actions: XrActionRegistry,
        defaultSlot: XrUiSlot = limits.defaultSlot,
        kits: List<XrUiKitRenderer> = emptyList(),
    ): XrUiProbeReport = probe(doc, actions, defaultSlot, XrUiKitSet.from(kits))

    internal fun probe(doc: XrUiDoc, actions: XrActionRegistry, defaultSlot: XrUiSlot, kitSet: XrUiKitSet): XrUiProbeReport =
        probe(doc, actions, defaultSlot, kitSet, config.scene())

    /** Probes with [scene], read once by the caller (null: no cover check). */
    internal fun probe(doc: XrUiDoc, actions: XrActionRegistry, defaultSlot: XrUiSlot, kitSet: XrUiKitSet, scene: XrUiProbeScene?): XrUiProbeReport {
        if (scene != null) return XrUiProbe(limits, config.placedFrom(scene)).probePlaced(doc, actions, defaultSlot, kitSet, scene)
        return probePlaced(doc, actions, defaultSlot, kitSet, null)
    }

    private fun probePlaced(doc: XrUiDoc, actions: XrActionRegistry, defaultSlot: XrUiSlot, kitSet: XrUiKitSet, scene: XrUiProbeScene?): XrUiProbeReport {
        val start = System.nanoTime()
        val placer = Placer(doc, actions, defaultSlot, kitSet).also { it.place() }
        val issues = ArrayList<XrUiIssue>()
        val notes = ArrayList<String>()
        fieldOfView(placer.placed, placer.centre, issues, notes)
        for (c in placer.placed) keepOut(c, placer.centre, issues)
        if (scene == null) notes += NO_SCENE else cover(placer, scene, issues, notes)
        return probe(doc.id, placer.out, start, issues, notes)
    }

    /** Each card in view against the scene's entities ([XrUiPlacement.covers]): `probe.cover` warnings. */
    private fun cover(placer: Placer, scene: XrUiProbeScene, issues: MutableList<XrUiIssue>, notes: MutableList<String>) {
        val placement = placer.placement ?: return
        val report = placement.covers(scene.entities, config.cover)
        for (c in report.covers) {
            val margin = if (c.confidence == com.datamesh.xr.toolkit.entity.FixConfidence.LOCKED) config.cover.lockedMarginDeg else config.cover.approximateMarginDeg
            issues += XrUiIssue(XrUiSeverity.WARNING, "probe.cover", placer.pathOf(c.cardIndex),
                "a rough check: the card may cover entity \"${c.entityId}\"" +
                    (if (c.confidence == com.datamesh.xr.toolkit.entity.FixConfidence.APPROXIMATE) " (approximate position)" else "") +
                    " as placed, about ${coverFmt(c.overlapHDeg)} x ${coverFmt(c.overlapVDeg)} degrees with a ${coverFmt(margin)} degree margin: " +
                    "anchor the view to the entity it is about, or show fewer or smaller cards", 0, 0)
        }
        notes += report.notes
    }

    /** Probes placed [targets] (tests craft them); [start] is when the probe started, from [System.nanoTime]. */
    internal fun probe(
        viewId: String,
        targets: List<XrUiPlacedTarget>,
        start: Long = System.nanoTime(),
        issues: MutableList<XrUiIssue> = ArrayList(),
        notes: List<String> = emptyList(),
    ): XrUiProbeReport {
        val results = ArrayList<XrUiProbedTarget>(targets.size)
        val engines = XrUiTargetEngines(targets, config)
        val driver = Driver(engines)
        for (t in targets) results += probeOne(t, driver, issues)
        return XrUiProbeReport(viewId, results, issues, notes, driver.frames, System.nanoTime() - start)
    }

    private val eye: Vec3 get() = config.head.position

    private fun probeOne(t: XrUiPlacedTarget, driver: Driver, issues: MutableList<XrUiIssue>): XrUiProbedTarget {
        var size = Double.NaN
        var distance = Double.NaN
        val panel = t.panel
        val rect = t.rect
        if (panel != null && rect != null) {
            val a = Angles.of(config.head, panel, rect)
            size = a.sizeDeg
            distance = (t.centre!! - eye).length.toDouble()
            if (a.sizeDeg < limits.minTargetDeg - EPS) {
                rule("V-TGT-001", issues, "probe.size", t.path, "\"${t.label}\" is ${fmt(a.sizeDeg)} degrees as placed and the smallest " +
                    "target is ${fmt(limits.minTargetDeg)}")
            }
        }
        fun result(outcome: XrUiProbeOutcome, detail: String) = XrUiProbedTarget(t, outcome, size, distance, detail)
        when {
            t.input == XrUiInput.SYSTEM -> return result(XrUiProbeOutcome.NOT_PROBED, "system-input target: not probed")
            !t.enabled -> return result(XrUiProbeOutcome.NOT_PROBED, "disabled: its action is not registered, or a switch's needs a confirmation")
            t.slot == XrUiSlot.WORLD -> return result(XrUiProbeOutcome.NOT_PROBED, "the app places \"world\" cards: not probed")
            t.scrolled -> return result(XrUiProbeOutcome.NOT_PROBED, "below a list's visible height: not probed")
            t.input == XrUiInput.HAND_MENU && t.needsHold ->
                return result(XrUiProbeOutcome.NOT_PROBED, "needs a confirmation: the hand menu shows only controls that need none")
        }
        if (t.input == XrUiInput.HAND_MENU && t.menuIndex >= HandMenuLayout.MaxButtons) {
            issues += issue("probe.reach", t.path, "\"${t.label}\" is control ${t.menuIndex + 1} of the hand menu, which shows at most " +
                "${HandMenuLayout.MaxButtons}: move it to another slot or remove controls")
            return result(XrUiProbeOutcome.UNREACHABLE, "past the hand menu's last button")
        }
        if (t.input == XrUiInput.POKE && distance > limits.nearReachM + REACH_SLACK_M) {
            issues += issue("probe.reach", t.path, "\"${t.label}\" is ${fmt(distance)} m from the eye and the reach is " +
                "${fmt(limits.nearReachM)} m: place the panel nearer or use far input")
            return result(XrUiProbeOutcome.UNREACHABLE, "${fmt(distance)} m away, reach ${fmt(limits.nearReachM)} m")
        }
        val clicks = driver.press(t)
        var self = 0
        var other: XrUiPlacedTarget? = null
        for (c in clicks) if (c === t) self++ else if (other == null) other = c
        val (outcome, detail) = when {
            other != null -> XrUiProbeOutcome.WRONG_TARGET to "triggered ${other.path} \"${other.label}\""
            self == 0 -> XrUiProbeOutcome.MISSED to "nothing was triggered"
            self > 1 -> XrUiProbeOutcome.REPEATED to "triggered $self times by one press"
            else -> XrUiProbeOutcome.ONCE to ""
        }
        when (outcome) {
            XrUiProbeOutcome.WRONG_TARGET -> issues += issue("probe.wrong-target", t.path, "a ${verb(t.input)} at the centre of " +
                "\"${t.label}\" $detail: the controls overlap or are too close")
            XrUiProbeOutcome.MISSED -> issues += issue("probe.missed", t.path, "a ${verb(t.input)} at the centre of \"${t.label}\" " +
                "triggered nothing")
            XrUiProbeOutcome.REPEATED -> issues += issue("probe.repeated", t.path, "one ${verb(t.input)} of \"${t.label}\" $detail")
            else -> Unit
        }
        return result(outcome, detail)
    }

    private fun verb(input: XrUiInput) = when (input) {
        XrUiInput.FAR -> "far pinch"
        XrUiInput.HAND_MENU -> "hand-menu poke"
        else -> "poke"
    }

    /**
     * The cards' angles against the field of view. Without a horizontal and vertical field of view in the device
     * profile, the view budget stands in: each card within half the horizontal budget of the line of sight, and all
     * the cards together no taller than the vertical budget (it is a span, not a window centred on the line of sight:
     * the `below` band starts under the keep-out).
     */
    private fun fieldOfView(cards: List<PlacedCard>, centre: Pose3, issues: MutableList<XrUiIssue>, notes: MutableList<String>) {
        if (cards.isEmpty()) return
        val display = limits.device?.display
        val fovH = display?.fovHDeg?.value
        val fovV = display?.fovVDeg?.value
        if (fovH != null && fovV != null) {
            for (c in cards) {
                val a = Angles.of(centre, c.panel, c.rect)
                val outH = max(abs(a.yawMin), abs(a.yawMax)) - fovH / 2
                val outV = max(abs(a.pitchMin), abs(a.pitchMax)) - fovV / 2
                if (outH > ANGLE_SLACK || outV > ANGLE_SLACK) {
                    rule("V-LAYOUT-001", issues, "probe.fov", c.path, "the card reaches ${fmt(max(outH, outV))} degrees past the " +
                        "${fmt(fovH)} x ${fmt(fovV)} degree field of view as placed: make the view narrower or shorter")
                }
            }
            return
        }
        notes += "fov unknown, used view budget"
        val h = limits.viewBudgetHDeg
        val v = limits.viewBudgetVDeg
        var top = -Double.MAX_VALUE
        var bottom = Double.MAX_VALUE
        for (c in cards) {
            // The placement's angles, the layout estimate's measure: across and up from its centre of view. A card tilted back to face the eye bulges a little at its lower
            // corners, so half the budget is allowed SPAN_BULGE more.
            top = max(top, c.pose.topDeg)
            bottom = min(bottom, c.pose.bottomDeg)
            val outH = max(abs(c.pose.leftDeg), abs(c.pose.rightDeg)) - h / 2 * (1 + SPAN_BULGE)
            if (outH > ANGLE_SLACK) {
                rule("V-LAYOUT-001", issues, "probe.fov", c.path, "the card reaches ${fmt(outH)} degrees past half the ${fmt(h)} degree " +
                    "horizontal view budget as placed (the field of view is not known): make the view narrower")
            }
        }
        if (top - bottom > v + ANGLE_SLACK) {
            rule("V-LAYOUT-001", issues, "probe.fov", "root", "the cards span ${fmt(top - bottom)} degrees vertically as placed and the " +
                "view budget is ${fmt(v)} (the field of view is not known): make the view shorter")
        }
    }

    /** A `below` or `dock` card (or a `beside-anchor` card put in the row) against the central keep-out. */
    private fun keepOut(c: PlacedCard, centre: Pose3, issues: MutableList<XrUiIssue>) {
        if (c.slot == XrUiSlot.BELOW || c.slot == XrUiSlot.DOCK || c.pose.inRowInstead) {
            val keepOut = limits.centralKeepOutDeg
            val r = Angles.nearestToCentreDeg(centre, c.panel, c.rect)
            if (r < keepOut - ANGLE_SLACK) {
                rule("V-LAYOUT-002", issues, "probe.keep-out", c.path, "the card comes within ${fmt(r)} degrees of the centre of view " +
                    "as placed and the keep-out is ${fmt(keepOut)}: place the \"${c.slot.json}\" panel lower")
            }
        }
    }

    /** A card's panel as placed, and the card's face in it, metres. */
    private class PlacedCard(val path: String, val slot: XrUiSlot, val panel: Pose3, val rect: RectM, val pose: XrUiCardPose)

    private fun rule(rule: String, issues: MutableList<XrUiIssue>, code: String, path: String, message: String) {
        val severity = when (limits.levelOf(rule)) {
            RuleLevel.ERROR -> XrUiSeverity.ERROR
            RuleLevel.WARNING -> XrUiSeverity.WARNING
            RuleLevel.OFF -> return
        }
        issues += XrUiIssue(severity, code, path, message, 0, 0)
    }

    private fun issue(code: String, path: String, message: String) = XrUiIssue(XrUiSeverity.ERROR, code, path, message, 0, 0)

    /** Feeds synthetic frames to the engines in virtual time. */
    private inner class Driver(private val engines: XrUiTargetEngines) {
        var frames = 0
        private var now = 0L
        private val step = config.frameMs
        private val head = config.head
        private var menuShown = false

        /** Every control triggered by one press of [t]. */
        fun press(t: XrUiPlacedTarget): List<XrUiPlacedTarget> {
            val out = ArrayList<XrUiPlacedTarget>(1)
            // New engines wait for the arm delay with no hand on a control, as they do for a new view.
            while (engines.arming) {
                now += step; frames++
                engines.update(HandsFrame(head = head, timeMs = now))?.let { out += it }
                engines.updateFar(null, false, now)?.let { out += it }
            }
            val holdFrames = ((if (t.needsHold) config.holdMs else 4 * step) / step).toInt()
            when (t.input) {
                XrUiInput.POKE -> {
                    val face = t.panel!!
                    val c = t.centre!!
                    poke(c, face.rotation.rotate(-Vec3.FORWARD), holdFrames, out) { tip -> HandsFrame(right = pointing(tip), head = head, timeMs = now) }
                }
                XrUiInput.FAR -> {
                    val c = t.centre!!
                    val ray = Ray3(eye, (c - eye).normalized())
                    repeat(3) { far(ray, false, out) }
                    repeat(holdFrames) { far(ray, true, out) }
                    repeat(3) { far(ray, false, out) }
                    rest(out)
                }
                XrUiInput.HAND_MENU -> {
                    val palm = palmUp()
                    if (!menuShown) {
                        // Palm up until the menu shows and its smoothing settles.
                        repeat(SETTLE_MS.toInt() / step.toInt()) { feed(HandsFrame(left = palm, head = head, timeMs = now), out) }
                        menuShown = true
                    }
                    val pose = engines.menuButtonPose(t.menuIndex)
                    if (pose != null) {
                        poke(pose.position, pose.rotation.rotate(-Vec3.FORWARD), holdFrames, out) { tip ->
                            HandsFrame(left = palm, right = pointing(tip), head = head, timeMs = now)
                        }
                    }
                }
                XrUiInput.SYSTEM -> Unit
            }
            return out
        }

        /** Approach along [normal] (out of the face) to [centre], push in, hold [holdFrames], come back out, rest. */
        private inline fun poke(centre: Vec3, normal: Vec3, holdFrames: Int, out: MutableList<XrUiPlacedTarget>, frame: (Vec3) -> HandsFrame) {
            val n = normal * -1f
            for (i in 0..APPROACH_FRAMES) {
                val d = APPROACH_M + (PUSH_M - APPROACH_M) * i / APPROACH_FRAMES
                feed(frame(centre + n * -d), out)
            }
            repeat(holdFrames) { feed(frame(centre + n * -PUSH_M), out) }
            for (i in 0..APPROACH_FRAMES) {
                val d = PUSH_M + (APPROACH_M - PUSH_M) * i / APPROACH_FRAMES
                feed(frame(centre + n * -d), out)
            }
            rest(out)
        }

        /** No hand near the targets for longer than any debounce. */
        private fun rest(out: MutableList<XrUiPlacedTarget>) {
            val palm = if (menuShown) palmUp() else null
            repeat((REST_MS / step).toInt()) {
                now += step; frames++
                engines.update(HandsFrame(left = palm, head = head, timeMs = now))?.let { out += it }
                engines.updateFar(null, false, now)?.let { out += it }
            }
        }

        private fun feed(frame: HandsFrame, out: MutableList<XrUiPlacedTarget>) {
            now += step; frames++
            engines.update(HandsFrame(frame.left, frame.right, frame.head, now))?.let { out += it }
        }

        private fun far(ray: Ray3, pinching: Boolean, out: MutableList<XrUiPlacedTarget>) {
            now += step; frames++
            engines.updateFar(ray, pinching, now)?.let { out += it }
        }

        /**
         * A right hand pointing, its index tip at [tip], aimed from the shoulder. Only the joints a poke and a pinch
         * read (the index and thumb tips), so a frame costs two poses, not a whole hand.
         */
        private fun pointing(tip: Vec3): HandFrame {
            val shoulder = head.transformPoint(SHOULDER)
            val r = Quat.lookRotation((tip - shoulder).normalized(), Vec3.UP)
            val palm = Pose3(tip - r.rotate(pointingTip.position), r)
            return HandFrame(HandSide.RIGHT, true, mapOf(HandJoint.INDEX_TIP to palm.compose(pointingTip), HandJoint.THUMB_TIP to palm.compose(pointingThumb)))
        }

        private var palm: HandFrame? = null

        /** An open left hand, its palm toward the eye, where a palm-up hand is held. */
        private fun palmUp(): HandFrame = palm ?: run {
            val toEye = (-PALM_AT).normalized()
            val fingers = (Vec3.UP - toEye * (Vec3.UP dot toEye)).normalized()
            val local = Pose3(PALM_AT, Quat.lookRotation(fingers, -toEye))
            HandFrame(HandSide.LEFT, true, HandShapeModel.joints(HandSide.LEFT, head.compose(local), HandShape.OPEN))
        }.also { palm = it }
    }

    /** How controls are placed. */
    private inner class Placer(
        private val doc: XrUiDoc,
        private val actions: XrActionRegistry,
        private val defaultSlot: XrUiSlot,
        private val kitSet: XrUiKitSet,
    ) {
        private val fontScale = limits.fontScale
        private val kits = kitSet.of(doc, actions)
        val out = ArrayList<XrUiPlacedTarget>()
        val placed = ArrayList<PlacedCard>()
        private var menuCount = 0
        private val menuLabels = HashSet<String>()

        /**
         * The pose the field of view and the keep-out are checked about: the head, or the placement's centre of view
         * when it is the line of sight to an anchored entity.
         */
        var centre: Pose3 = config.head

        /** The renderer's placement, once [place] ran. */
        var placement: XrUiPlacement? = null
            private set

        private var paths: List<String> = emptyList()

        /** The path of card [index] ([XrUiCardPose.index]). */
        fun pathOf(index: Int): String = paths.getOrElse(index) { "root" }

        private inner class Card(val path: String, val slot: XrUiSlot, val node: XrUiNode, val children: List<XrUiNode>, val childPath: (Int) -> String) {
            val size = kits.sizeDp(node, fontScale)
            val width = if (node is XrUiCard) size.width else max(CARD_MIN, size.width + 2 * PAD)
            val height = if (node is XrUiCard) size.height else size.height + 2 * PAD
        }

        fun place() {
            val cards = cards()
            // The renderer's own placement (XrUiPlacement), so the probe checks the poses XrUiSpatialPanels uses, with
            // the entities it is given: without one, a beside-anchor card joins the row.
            val poke = config.inputOf(XrUiSlot.BELOW) == XrUiInput.POKE
            val placementConfig = XrUiPlacementConfig(
                distanceM = config.distanceM?.toFloat() ?: XrUiPlacementConfig.DEFAULT.distanceM,
                withinReach = config.distanceM == null && poke,
                rowTopDeg = config.belowTopDeg,
                reference = config.reference,
            )
            val placement = XrUiPlacement.place(doc, limits, config.head, config.entityPose, placementConfig, defaultSlot,
                exactRowDistance = config.distanceM != null, kitSet = kitSet, actions = actions)
            if (placement.reference == XrUiPlacementReference.ANCHORED_ENTITY) centre = placement.head
            this.placement = placement
            paths = cards.map { it.path }
            for ((i, c) in cards.withIndex()) {
                val p = placement.cards.getOrNull(i)
                // The cards in view only: hand controls are on the hand menu, and world cards are the app's to place.
                if (p != null && p.inView) layoutCard(c, p.pose, p.metresPerDp, p) else layoutCard(c, null, 0f, null)
            }
        }

        private fun cards(): List<Card> {
            val root = doc.root
            fun card(n: XrUiCard, path: String) = Card(path, n.slot ?: defaultSlot, n, n.children) { "$path.children[$it]" }
            if (root is XrUiCard) return listOf(card(root, "root"))
            val list = ArrayList<Card>()
            root.children.forEachIndexed { i, child ->
                val path = "root.children[$i]"
                if (kits.drawn(child)) return@forEachIndexed // 3D content of an installed kit: not a card
                val shown = if (child is XrUiKitNode) child.fallback else child
                when {
                    shown == null -> Unit
                    shown is XrUiCard -> list += card(shown, if (shown === child) path else "$path.fallback")
                    else -> list += Card("$path.fallback", defaultSlot, shown, listOf(shown)) { "$path.fallback" }
                }
            }
            return list
        }

        private fun layoutCard(c: Card, panel: Pose3?, metresPerDp: Float, pose: XrUiCardPose?) {
            val mapping = PanelMapping(c.width.toFloat(), c.height.toFloat(), if (panel != null) metresPerDp else 0f)
            val ctx = Ctx(c, panel, mapping)
            if (panel != null && pose != null) {
                placed += PlacedCard(c.path, c.slot, panel, mapping.toLocal(RectDp(0f, 0f, c.width.toFloat(), c.height.toFloat())), pose)
            }
            var y = PAD
            var prev: XrUiNode? = null
            for ((i, child) in c.children.withIndex()) {
                val s = shown(child) ?: continue
                if (prev != null) y += STACK_GAP
                y += node(s, if (s === child) c.childPath(i) else "${c.childPath(i)}.fallback", PAD, y, c.width - 2 * PAD, ctx, false)
                prev = s
            }
        }

        private inner class Ctx(val card: Card, val panel: Pose3?, val mapping: PanelMapping)

        /** Places [n] at ([x], [y]) in a [w] dp wide space; returns its height. */
        private fun node(n: XrUiNode, path: String, x: Double, y: Double, w: Double, ctx: Ctx, scrolled: Boolean): Double {
            when (n) {
                is XrUiButton, is XrUiToggle -> {
                    // A button's target is its face, inside its glow ring; a switch's is its whole row. The registered
                    // name beside a button that needs a confirmation is not part of its face.
                    val h = kits.sizeDp(n, fontScale).height
                    val faceH = if (n is XrUiButton) com.datamesh.xr.toolkit.spec.XrUiLayout.sizeDp(n, fontScale).height else h
                    val faceW = w - nameWidth(n)
                    val ring = if (n is XrUiButton) RING else 0.0
                    target(n, path, RectDp((x + ring).toFloat(), (y + ring).toFloat(), (x + faceW - ring).toFloat(), (y + faceH - ring).toFloat()), ctx, scrolled)
                    return h
                }
                is XrUiRow -> {
                    val shown = n.children.mapNotNull { shown(it) }
                    var fixed = 0.0
                    var controls = 0
                    var gaps = 0.0
                    var h = 0.0
                    for ((i, s) in shown.withIndex()) {
                        if (i > 0) gaps += gap(shown[i - 1], s)
                        if (s is XrUiButton || s is XrUiToggle) { controls++; fixed += nameWidth(s) } else fixed += kits.sizeDp(s, fontScale).width
                        h = max(h, kits.sizeDp(s, fontScale).height)
                    }
                    val share = if (controls > 0) max(0.0, (w - fixed - gaps) / controls) else 0.0
                    var cx = x
                    var k = 0
                    for ((i, child) in n.children.withIndex()) {
                        val s = shown(child) ?: continue
                        if (k > 0) cx += gap(shown[k - 1], s)
                        val sw = if (s is XrUiButton || s is XrUiToggle) share + nameWidth(s) else kits.sizeDp(s, fontScale).width
                        val sh = kits.sizeDp(s, fontScale).height
                        node(s, childPath(path, i, s, child), cx, y + (h - sh) / 2, sw, ctx, scrolled)
                        cx += sw
                        k++
                    }
                    return h
                }
                is XrUiList -> {
                    var cy = y
                    var first = true
                    for ((i, child) in n.children.withIndex()) {
                        val s = shown(child) ?: continue
                        if (!first) cy += LIST_GAP
                        val h = kits.sizeDp(s, fontScale).height
                        node(s, childPath(path, i, s, child), x, cy, w, ctx, scrolled || cy + h > y + LIST_MAX)
                        cy += h
                        first = false
                    }
                    return min(cy - y, LIST_MAX)
                }
                is XrUiColumn, is XrUiCard -> {
                    var cy = y
                    var prev: XrUiNode? = null
                    for ((i, child) in n.children.withIndex()) {
                        val s = shown(child) ?: continue
                        if (prev != null) cy += STACK_GAP
                        cy += node(s, childPath(path, i, s, child), x, cy, w, ctx, scrolled)
                        prev = s
                    }
                    return cy - y
                }
                else -> return kits.sizeDp(n, fontScale).height
            }
        }

        /** The width a button's registered name takes beside its face (with its gap); 0 for any other node. */
        private fun nameWidth(n: XrUiNode): Double =
            if (n is XrUiButton) kits.sizeDp(n, fontScale).width - com.datamesh.xr.toolkit.spec.XrUiLayout.sizeDp(n, fontScale).width else 0.0

        private fun childPath(path: String, i: Int, shown: XrUiNode, child: XrUiNode) =
            if (shown === child) "$path.children[$i]" else "$path.children[$i].fallback"

        private fun target(n: XrUiNode, path: String, r: RectDp, ctx: Ctx, scrolled: Boolean) {
            val (label, action, enabled, hold) = when (n) {
                is XrUiButton -> {
                    val c = actions.consequenceOf(n.actionId)?.let { limits.confirmationFor(it, n.confirm) }
                    Quad(n.label, n.actionId, c != null, c != null && c != XrUiConfirm.NONE)
                }
                is XrUiToggle -> Quad(n.label, n.actionId, actions.consequenceOf(n.actionId) == XrUiConfirm.NONE, false)
                else -> return
            }
            val slot = ctx.card.slot
            val input = config.inputOf(slot)
            val menu = input == XrUiInput.HAND_MENU
            var index = -1
            if (menu && enabled && !hold && menuLabels.add(label)) index = menuCount++
            out += XrUiPlacedTarget(path, label, action, slot, input, enabled, hold,
                if (menu) null else ctx.panel, if (menu || ctx.panel == null) null else ctx.mapping.toLocal(r), index, scrolled)
        }

        private fun shown(n: XrUiNode): XrUiNode? = kits.shown(n)

        private fun gap(a: XrUiNode, b: XrUiNode) = if (holdsTarget(a) && holdsTarget(b)) TARGET_GAP else GAP

        private fun holdsTarget(n: XrUiNode): Boolean = when (n) {
            is XrUiButton, is XrUiToggle -> true
            is XrUiRow, is XrUiColumn, is XrUiCard -> n.children.any { c -> shown(c)?.let { holdsTarget(it) } == true }
            else -> false
        }
    }

    private data class Quad(val label: String, val action: String, val enabled: Boolean, val hold: Boolean)

    /** A control's extent as seen from the eye, degrees (yaw right, pitch up). */
    private class Angles(val yawMin: Double, val yawMax: Double, val pitchMin: Double, val pitchMax: Double, val sizeDeg: Double) {
        companion object {
            fun of(head: Pose3, panel: Pose3, r: RectM): Angles {
                val eye = head.position
                fun dir(x: Float, y: Float) = head.rotation.inverse().rotate(panel.transformPoint(Vec3(x, y, 0f)) - eye).normalized()
                val cx = (r.left + r.right) / 2f; val cy = (r.bottom + r.top) / 2f
                val corners = arrayOf(dir(r.left, r.bottom), dir(r.left, r.top), dir(r.right, r.bottom), dir(r.right, r.top))
                var yMin = Double.MAX_VALUE; var yMax = -Double.MAX_VALUE; var pMin = Double.MAX_VALUE; var pMax = -Double.MAX_VALUE
                for (d in corners) {
                    val yaw = Math.toDegrees(atan2(d.x.toDouble(), -d.z.toDouble()))
                    val pitch = Math.toDegrees(atan2(d.y.toDouble(), sqrt((d.x * d.x + d.z * d.z).toDouble())))
                    yMin = min(yMin, yaw); yMax = max(yMax, yaw); pMin = min(pMin, pitch); pMax = max(pMax, pitch)
                }
                val w = angle(dir(r.left, cy), dir(r.right, cy))
                val h = angle(dir(cx, r.bottom), dir(cx, r.top))
                return Angles(yMin, yMax, pMin, pMax, min(w, h))
            }

            /**
             * The smallest angle between the line of sight and the face [r] of [panel], degrees: 0 when the line of
             * sight meets the face, otherwise the nearest of 32 points along each edge.
             */
            fun nearestToCentreDeg(head: Pose3, panel: Pose3, r: RectM): Double {
                val forward = head.forward
                val hit = Ray3(head.position, forward).toLocal(panel)
                if (hit.direction.z < 0f) {
                    val p = hit.at(-hit.origin.z / hit.direction.z)
                    if (p.x in r.left..r.right && p.y in r.bottom..r.top) return 0.0
                }
                var best = 180.0
                val n = 32
                for (i in 0..n) {
                    val f = i.toFloat() / n
                    val x = r.left + (r.right - r.left) * f
                    val y = r.bottom + (r.top - r.bottom) * f
                    for (pt in arrayOf(Vec3(x, r.bottom, 0f), Vec3(x, r.top, 0f), Vec3(r.left, y, 0f), Vec3(r.right, y, 0f))) {
                        best = min(best, angle(forward, (panel.transformPoint(pt) - head.position).normalized()))
                    }
                }
                return best
            }

            private fun angle(a: Vec3, b: Vec3) = Math.toDegrees(kotlin.math.acos((a dot b).toDouble().coerceIn(-1.0, 1.0)))
        }
    }

    private companion object {
        /** The note without a scene. */
        const val NO_SCENE = "no scene: cover not checked"
        val SHOULDER = Vec3(0.18f, -0.35f, 0.05f)
        val PALM_AT = Vec3(-0.10f, -0.15f, -0.35f)
        val pointingJoints = HandShapeModel.local(HandSide.RIGHT, HandShape.POINTING)
        val pointingTip: Pose3 = pointingJoints.getValue(HandJoint.INDEX_TIP)
        val pointingThumb: Pose3 = pointingJoints.getValue(HandJoint.THUMB_TIP)
    }
}

/**
 * The toolkit's engines over a view's [placed][XrUiProbe.place] controls, the way an app wires them: one
 * [PokeOrPinchButtons] per [XrUiInput.POKE] panel for the right hand, one [FarPointer] over the [XrUiInput.FAR]
 * panels for the right hand, and a [HandMenuEngine] for the [XrUiInput.HAND_MENU] controls (palm up on either hand,
 * poke with the other). The geometry probe drives it with synthetic frames; a test can drive it with simulated hands
 * (docs/render.md, "The full check"). Feed one [HandsFrame] per frame with [update]: it returns the control triggered
 * on that frame, if any. Nothing is run.
 *
 * Make new engines for each view. They wait for the hands, so a press held when the view changed triggers none of
 * its controls: they trigger nothing for [armDelayMs] (250 ms by default) after their first update, and after that
 * until no finger or pinch holds a control down ([arming]). A press that began while they wait triggers nothing,
 * even when it is released later. [reset] makes them wait again.
 *
 * @param targets the placed controls.
 * @param config the engines' thresholds.
 */
public class XrUiTargetEngines(targets: List<XrUiPlacedTarget>, private val config: XrUiProbeConfig = XrUiProbeConfig()) {
    /**
     * Engines that wait [armDelayMs] (0 or more) after their first update instead of the default 250 ms, and then
     * until the hands let go.
     */
    public constructor(targets: List<XrUiPlacedTarget>, config: XrUiProbeConfig, armDelayMs: Long) : this(targets, config) {
        require(armDelayMs >= 0) { "armDelayMs must not be negative: $armDelayMs" }
        this.armDelayMs = armDelayMs
    }

    /**
     * How long after their first update (and after [reset]) the engines trigger nothing, milliseconds. A starting
     * point (250 ms, the same as the Godot plugin's `ArmDelayMs`); tune it on a device.
     */
    public var armDelayMs: Long = ARM_DELAY_MS
        private set

    /** Whether the engines are still waiting: for [armDelayMs], or for the hands to let go of every control. */
    public val arming: Boolean get() = !gate.armed

    private val gate = XrUiArmGate()
    private var handsHold = false
    private var farHolds = false
    private class Panel(val pose: Pose3, val targets: List<XrUiPlacedTarget>, val buttons: List<PokeButton>)

    private val pokePanels: List<Panel> = panels(targets, XrUiInput.POKE)
    private val pokes = List(pokePanels.size) { PokeOrPinchButtons(config.poke, config.nearPinch) }
    private val farPanels: List<Panel> = panels(targets, XrUiInput.FAR)
    private val farTargets: List<FarTarget> = farPanels.map { FarTarget(it.pose, it.buttons) }
    private val far = FarPointer(config.far)
    private val menuTargets: List<XrUiPlacedTarget> =
        targets.filter { it.input == XrUiInput.HAND_MENU && it.menuIndex in 0 until HandMenuLayout.MaxButtons }.sortedBy { it.menuIndex }
    private val menu = HandMenuEngine(poke = config.poke)
    private val menuCount = menuTargets.size
    private val menuButtons: List<RectDp> = HandMenuLayout.buttons(menuCount)
    private val menuEnabled: (Int) -> Boolean = { true }

    /** The hand menu's latest state. */
    public var menuState: HandMenuEngine.HandMenuState = HandMenuEngine.HandMenuState()
        private set

    /** Feeds one frame of both hands to every engine; returns the control triggered on it, or null. */
    public fun update(frame: HandsFrame): XrUiPlacedTarget? {
        var clicked: XrUiPlacedTarget? = null
        var holds = false
        val hand = frame.right
        for (i in pokePanels.indices) {
            val p = pokePanels[i]
            val r = pokes[i].update(hand, p.pose, p.buttons, frame.timeMs)
            if (r.pressed != null) holds = true
            if (clicked == null) r.clicked?.let { clicked = p.targets[it] }
        }
        if (farTargets.isNotEmpty() && frame.head != null) {
            val r = far.update(hand, frame.head, farTargets, frame.timeMs)
            if (r.pinching) holds = true
            val c = r.clicked
            if (clicked == null && c != null) clicked = farPanels[c.first].targets[c.second]
        }
        if (menuCount > 0) {
            menuState = menu.update(frame, menuCount, menuEnabled, config.handMenuMetresPerDp)
            val visuals = menuState.visuals
            for (i in visuals.indices) if (visuals[i].phase == PressPhase.PRESSED) holds = true
            if (clicked == null) menuState.clicked?.let { clicked = menuTargets[it] }
        }
        handsHold = holds
        return gate(frame.timeMs, clicked)
    }

    /** Feeds the far pointer a ray (null for none) and a pinch directly, without a hand. */
    internal fun updateFar(ray: Ray3?, pinching: Boolean, timeMs: Long): XrUiPlacedTarget? {
        if (farTargets.isEmpty()) return null
        farHolds = pinching
        val c = far.update(ray, pinching, farTargets, timeMs).clicked
        return gate(timeMs, c?.let { farPanels[it.first].targets[it.second] })
    }

    /** [clicked] once the engines are armed; null while they wait for the arm delay and for the hands to let go. */
    private fun gate(timeMs: Long, clicked: XrUiPlacedTarget?): XrUiPlacedTarget? =
        // Armed from the next update, so the release of a press held while waiting clicks nothing.
        if (gate.pass(timeMs, handsHold || farHolds, armDelayMs)) clicked else null

    /**
     * Where hand-menu button [index] is now (its centre, +Z out of the face), or null while the menu is hidden. A
     * simulated hand pokes it there.
     */
    public fun menuButtonPose(index: Int): Pose3? {
        val pose = menuState.pose ?: return null
        if (index !in menuButtons.indices) return null
        val r = PanelMapping(menuState.widthDp, menuState.heightDp, config.handMenuMetresPerDp).toLocal(menuButtons[index])
        return Pose3(pose.transformPoint(Vec3((r.left + r.right) / 2f, (r.bottom + r.top) / 2f, 0f)), pose.rotation)
    }

    /** Drops every press in progress and hides the menu; the engines wait for the hands again ([arming]). */
    public fun reset() {
        pokes.forEach { it.reset() }
        far.reset()
        menu.reset()
        menuState = HandMenuEngine.HandMenuState()
        gate.reset()
        handsHold = false
        farHolds = false
    }

    private companion object {
        fun panels(targets: List<XrUiPlacedTarget>, input: XrUiInput): List<Panel> {
            val out = ArrayList<Panel>()
            val byPanel = LinkedHashMap<Pose3, MutableList<XrUiPlacedTarget>>()
            for (t in targets) {
                if (t.input != input || t.panel == null || t.rect == null) continue
                byPanel.getOrPut(t.panel) { ArrayList() } += t
            }
            for ((pose, ts) in byPanel) out += Panel(pose, ts, ts.map { PokeButton(it.rect!!, it.enabled && !it.scrolled) })
            return out
        }
    }
}

private fun fmt(v: Double): String {
    val s = String.format(Locale.ROOT, "%.2f", v)
    return s.trimEnd('0').trimEnd('.')
}

private const val EPS = 1e-6
/** [XrUiTargetEngines.armDelayMs] by default, milliseconds: the Godot plugin's `ArmDelayMs`. */
private const val ARM_DELAY_MS = 250L
/** Angles within this of a limit pass: the placement is exact only to float precision, degrees. */
private const val ANGLE_SLACK = 0.05

/**
 * How much wider than the layout estimate's span a placed view may measure, as a fraction: a flat card tilted back to
 * face the eye ([XrUiPlacement]'s `below` row) reaches a little farther across at its lower corners than at its edges'
 * middles, which is where the estimate's width is (up to about 1 %).
 */
internal const val SPAN_BULGE = 0.01
private const val REACH_SLACK_M = 0.005
// The layout estimate's arrangement (docs/spec/validation.md, "Layout estimate"); the sizes come from XrUiLayout.
private const val PAD = 24.0
private const val CARD_MIN = 120.0
private const val STACK_GAP = 12.0
private const val GAP = 8.0
private const val TARGET_GAP = 12.0
private const val RING = 3.0
private const val LIST_GAP = 8.0
private const val LIST_MAX = 280.0
private const val APPROACH_FRAMES = 12
private const val APPROACH_M = 0.06f
private const val PUSH_M = -0.02f
private const val REST_MS = 400L
private const val SETTLE_MS = 1500L
