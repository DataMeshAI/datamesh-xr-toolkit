// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.entity.EntityFix
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.BesideAnchor
import com.datamesh.xr.toolkit.solvers.BesideAnchorConfig
import com.datamesh.xr.toolkit.spec.LayoutLimits
import com.datamesh.xr.toolkit.spec.XrUi
import com.datamesh.xr.toolkit.spec.XrUiAnchor
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiIssue
import com.datamesh.xr.toolkit.spec.XrUiLayout
import com.datamesh.xr.toolkit.spec.XrUiSizeDp
import com.datamesh.xr.toolkit.spec.XrUiSlot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Tuning of [XrUiPlacement], in metres. Starting points: tune them on your device. Every distance is kept inside the
 * layout limits' `panelDistanceM`.
 *
 * @property distanceM how far from the eye the `below` and `dock` cards are.
 * @property worldDistanceM how far ahead the `world` cards are.
 * @property withinReach put the `below` and `dock` cards near enough that every corner is within arm's reach (the
 *   limits' `nearReachM`) instead of at [distanceM], for an app whose cards are poked; the nearest allowed distance
 *   when that is closer than `panelDistanceM` allows.
 * @property anchorGapDeg the gap between an anchored entity's edge and its `beside-anchor` card, seen from the eye,
 *   degrees ([BesideAnchorConfig.gapDeg]).
 * @property rowTopDeg where the top of the `below` and `dock` row goes, degrees below the centre of view, for an app
 *   that puts that row somewhere of its own (a pre-display probe then checks it there); null for the larger of the band's
 *   top and the keep-out, lowered until clear of the keep-out.
 * @property reference the line the `below` and `dock` row is centred on, and its keep-out, band and angles measured
 *   from: [XrUiPlacementReference.ANCHORED_ENTITY] (the line of sight to the view's anchored entity, when one has a
 *   fix; the heading otherwise) or [XrUiPlacementReference.HEADING].
 */
public data class XrUiPlacementConfig(
    val distanceM: Float = 1.0f,
    val worldDistanceM: Float = 1.5f,
    val withinReach: Boolean = false,
    val anchorGapDeg: Float = 2f,
    val rowTopDeg: Double? = null,
    val reference: XrUiPlacementReference = XrUiPlacementReference.ANCHORED_ENTITY,
) {
    /** Constants. */
    public companion object {
        /** The default tuning. */
        public val DEFAULT: XrUiPlacementConfig = XrUiPlacementConfig()
    }
}

/**
 * What the centre of view is when [XrUiPlacement] places the `below` and `dock` row: the line the row is centred on and
 * lowered from, the keep-out's centre and the line the card angles are measured from.
 */
public enum class XrUiPlacementReference {
    /** The head's heading, level. */
    HEADING,

    /**
     * The line of sight from the eye to the view's anchored entity, with its pitch: the first of the document's
     * `anchors` whose entity has a found fix. The heading when none has one, or when the entity is at the eye or
     * nearly straight above or below it.
     */
    ANCHORED_ENTITY,
}

/**
 * One card of a view and where [XrUiPlacement] put it.
 *
 * Angles are degrees from the centre of view ([XrUiPlacement.head]: the head's heading, level, or the line of sight to
 * the anchored entity), seen from the eye: [leftDeg] and [rightDeg] across (right positive, the angle out of the plane
 * through the centre of view and its up), [topDeg] and [bottomDeg] up and down (up positive, the angle out of the plane
 * through the centre of view and its right). They are NaN when [pose] is null.
 *
 * @property index the card's index in the view, in document order (the cards `XrUiHostContent` draws).
 * @property slot the card's slot.
 * @property anchorId the card's `anchor`, or null.
 * @property sizeDp the card's size by the layout estimate (text scaled by the limits' `fontScale`). The panel is this
 *   large: the renderer draws no node larger than its estimate.
 * @property pose the card's centre in ActivitySpace, its +Z facing the eye and its +Y as near world up as it can be; null
 *   for a `hand` card (it follows the hand, drawn by the hand menu) and for a `world` card the limits do not allow.
 * @property distanceM the card's distance from the eye, metres; 0 without a pose.
 * @property metresPerDp the metres one dp covers at [distanceM] (a dp is an angle); 0 without a pose.
 * @property widthM the card's width as drawn, metres.
 * @property heightM the card's height as drawn, metres.
 * @property leftDeg the card's left edge.
 * @property rightDeg the card's right edge.
 * @property topDeg the card's top edge.
 * @property bottomDeg the card's bottom edge.
 * @property nearestToCentreDeg the true angle from the centre of view to the card's nearest point (0 when the card
 *   covers the centre); NaN without a pose.
 * @property clearOfKeepOut whether [nearestToCentreDeg] is at least the limits' `centralKeepOutDeg`. Always true for
 *   the slots the keep-out exempts (`beside-anchor`, `hand`, `world`) and without a pose; a `beside-anchor` card
 *   [inRowInstead] is not exempt.
 * @property inRowInstead whether this `beside-anchor` card was put in the `below` row instead, as a `below` card: its
 *   entity was not found, or it fitted on neither side of it within the field of view ([XrUiPlacement.notes] says
 *   which).
 */
public class XrUiCardPose internal constructor(
    public val index: Int,
    public val slot: XrUiSlot,
    public val anchorId: String?,
    public val sizeDp: XrUiSizeDp,
    public val pose: Pose3?,
    public val distanceM: Float,
    public val metresPerDp: Float,
    public val widthM: Float,
    public val heightM: Float,
    public val leftDeg: Double,
    public val rightDeg: Double,
    public val topDeg: Double,
    public val bottomDeg: Double,
    public val nearestToCentreDeg: Double,
    public val clearOfKeepOut: Boolean,
    public val inRowInstead: Boolean,
) {
    /** Whether this card counts in the view span: it has a pose and is not in the `hand` or `world` slot. */
    public val inView: Boolean get() = pose != null && slot != XrUiSlot.HAND && slot != XrUiSlot.WORLD

    override fun toString(): String = "XrUiCardPose(#$index ${slot.json}" +
        ", ${pose?.position ?: "not placed"}, ${f(distanceM.toDouble())} m, ${f(leftDeg)}..${f(rightDeg)} x ${f(topDeg)}..${f(bottomDeg)} deg)"
}

/**
 * Where every card of a view goes: [cards] in document order, seen from [head].
 *
 * @property head the centre of view the cards were placed from and their angles are measured from: at the eye, its -Z
 *   the head's heading, level, or the line of sight to the anchored entity ([reference]), its +X level.
 * @property reference the centre of view used: [XrUiPlacementReference.ANCHORED_ENTITY] only when an anchored entity
 *   had a fix.
 * @property cards each card's pose.
 * @property spanHDeg the in-view cards' horizontal span ([XrUiCardPose.inView]), from the leftmost edge to the
 *   rightmost; 0 without one.
 * @property spanVDeg their vertical span, from the highest edge to the lowest; 0 without one.
 * @property inBudget whether the span is within the limits' view budget, as the validator's `V-LAYOUT-001` estimated:
 *   the budget is a span (the cards may sit anywhere), not a window centred on the gaze.
 * @property clearOfKeepOut whether every card is [XrUiCardPose.clearOfKeepOut].
 * @property notes what the placement changed from the slots, in English: a `beside-anchor` card put in the row because
 *   its entity was not found or it fitted on neither side of it ([XrUiCardPose.inRowInstead]).
 */
public class XrUiPlacement internal constructor(
    public val head: Pose3,
    public val reference: XrUiPlacementReference,
    public val cards: List<XrUiCardPose>,
    public val spanHDeg: Double,
    public val spanVDeg: Double,
    public val inBudget: Boolean,
    public val clearOfKeepOut: Boolean,
    public val notes: List<String>,
    /** The limits' horizontal view budget: an entity's box wider than this is not checked by [covers]. */
    internal val viewBudgetHDeg: Double,
) {
    /**
     * A rough, conservative check of which in-view cards may cover which of [entities] (docs/render.md, "Pre-display
     * checks"), seen from the eye at [head]: the card's corners as yaw and pitch from the centre of view against the
     * yaw and pitch of the corners of each entity's box ([EntityFix.extentM] along its own axes, or a cube of
     * [XrUiCoverConfig.defaultExtentM]) in front of the eye, widened by a margin that depends on the fix's confidence.
     * A card may cover an entity when the two overlap by more than 0.05 degrees across and up and down. Depth does not
     * count: on optical see-through glasses a card is drawn over whatever is behind or in front of it.
     *
     * Not checked, with a note: a lost fix, an entity whose box holds the eye or is wider than the view budget, and
     * `world` cards (the wearer walks round them). `hand` cards are not checked (they follow the hand). Pure math, on
     * any thread; the fixes must be from the moment of [head].
     *
     * It shows neither that the entity stays visible (a fix may be off, a box may not hold the whole entity) nor that
     * it is covered (the box is larger than the entity, and widened).
     */
    @JvmOverloads
    public fun covers(entities: Map<String, EntityFix>, config: XrUiCoverConfig = XrUiCoverConfig.DEFAULT): XrUiCoverReport =
        XrUiCovers.check(this, entities, config, head)

    /**
     * [covers] seen from the eye at [eyePosition] instead of [head]'s: the cards where this placement put them, from
     * where the wearer's eye is now. The angles are still measured in [head]'s axes, as if the wearer faced the same
     * way as when the cards were placed, so turning the head changes nothing: only where the eye is counts (what the
     * wearer sees, facing the cards). For a check while the app runs: a wearer who has moved since the cards were placed
     * (or a head pose that was off when it was taken) can see a card over an entity that [covers] from [head] passes.
     * Pass the live, tracked head's position and the fixes of the same moment.
     */
    public fun covers(entities: Map<String, EntityFix>, config: XrUiCoverConfig, eyePosition: Vec3): XrUiCoverReport =
        XrUiCovers.check(this, entities, config, Pose3(eyePosition, head.rotation))

    override fun toString(): String =
        "XrUiPlacement(${f(spanHDeg)} x ${f(spanVDeg)} deg${if (inBudget) "" else ", over budget"}${if (clearOfKeepOut) "" else ", in keep-out"}:\n" +
            cards.joinToString("\n") + notes.joinToString("") { "\nnote: $it" }

    /** Placement. */
    public companion object {
        /**
         * Places every card of [doc] from [head] under [limits] (docs/render.md, "Slot poses"). Pure math, no Android:
         * call it again when the view changes, with the same head pose.
         *
         * - `below` and `dock`: one row, in document order, [CARDS_GAP_DP] apart and centred on the centre of view
         *   ([XrUiPlacementConfig.reference]: the line of sight to the view's anchored entity when it has a fix, the
         *   head's heading otherwise), at [XrUiPlacementConfig.distanceM]. The tallest card's top is at the larger of
         *   the `below` band's top and the keep-out below that line, lowered until no point of any card is inside the
         *   keep-out. This is the side-by-side model of the
         *   validator's layout estimate, so a view that passed `V-LAYOUT-001` and `V-LAYOUT-002` fits.
         * - `beside-anchor`: beside its entity ([entityPose] of the card's anchor), placed by [BesideAnchor] with the
         *   limits' [besideAnchorConfig] from the centre of view: level with the entity, just past its edge, at its
         *   distance kept inside `panelDistanceM`. Of the sides that keep it within the field of view (the right, then
         *   the left), the first that overlaps none of the row and keeps the view within its budget, or else the first
         *   (the row moves aside). When neither side fits, the card goes in the `below` row as a `below` card
         *   ([XrUiCardPose.inRowInstead], [XrUiPlacement.notes]). So does a card whose entity is not found.
         * - `hand`: not placed (no pose): it follows the hand, on the hand menu's panel.
         * - `world`: when the limits allow it, a row ahead at [XrUiPlacementConfig.worldDistanceM], its bottom at the
         *   keep-out above the centre of view. Not placed otherwise.
         *
         * Sizes come from the layout estimate ([XrUiLayout.sizeDp] with the limits' `fontScale`). Every card faces the
         * eye. A dp covers the same angle at any distance, so a card is as large in view as its estimate.
         *
         * @param head the head pose in ActivitySpace, taken once ([XrUiHeadLatch]); never derived from the main panel.
         * @param entityPose where an anchor's entity is (an [com.datamesh.xr.toolkit.entity.EntityLocator]'s latest
         *   fix), or null when it is not known.
         * @param kits the installed kit renderers: their nodes are sized by the kit's estimate, and the 3D content they
         *   draw in a root column is not a card.
         */
        @JvmStatic
        @JvmOverloads
        public fun place(
            doc: XrUiDoc,
            limits: LayoutLimits,
            head: Pose3,
            entityPose: (XrUiAnchor) -> EntityFix? = { null },
            config: XrUiPlacementConfig = XrUiPlacementConfig.DEFAULT,
            kits: List<XrUiKitRenderer> = emptyList(),
        ): XrUiPlacement = place(doc, limits, head, entityPose, config, limits.defaultSlot, kitSet = XrUiKitSet.from(kits))

        /**
         * [place] with the app's registered [actions]: a button whose action needs a confirmation is sized with its
         * registered name beside it, as the host draws it. Without the registry, every button is sized as if nothing
         * were registered (drawn disabled, without a name).
         */
        @JvmStatic
        public fun place(
            doc: XrUiDoc,
            limits: LayoutLimits,
            head: Pose3,
            entityPose: (XrUiAnchor) -> EntityFix?,
            config: XrUiPlacementConfig,
            kits: List<XrUiKitRenderer>,
            actions: XrActionRegistry,
        ): XrUiPlacement = place(doc, limits, head, entityPose, config, limits.defaultSlot, kitSet = XrUiKitSet.from(kits), actions = actions)

        /**
         * [place] with the host's [defaultSlot]. [exactRowDistance]: the row is at [XrUiPlacementConfig.distanceM] even
         * outside `panelDistanceM`, for a probe told where an app puts it.
         */
        internal fun place(
            doc: XrUiDoc,
            limits: LayoutLimits,
            head: Pose3,
            entityPose: (XrUiAnchor) -> EntityFix?,
            config: XrUiPlacementConfig,
            defaultSlot: XrUiSlot,
            exactRowDistance: Boolean = false,
            kitSet: XrUiKitSet = XrUiKitSet.NONE,
            actions: XrActionRegistry? = null,
        ): XrUiPlacement {
            val kits = kitSet.of(doc, actions)
            val cards = XrUiPipeline.layout(doc, defaultSlot, ArrayList<XrUiIssue>(), kits)
            val inputs = cards.mapIndexed { i, c ->
                val node = XrUi.card(*c.children.toTypedArray(), slot = c.slot, anchor = c.anchorId)
                SlotPlacer.Input(i, c.slot, c.anchorId, kits.sizeDp(node, limits.fontScale))
            }
            val anchors = doc.anchors.associateBy { it.id }
            val referenceFix = if (config.reference == XrUiPlacementReference.ANCHORED_ENTITY) {
                doc.anchors.firstNotNullOfOrNull { a -> entityPose(a)?.takeIf { it.found } }
            } else {
                null
            }
            return SlotPlacer(limits, head, config, exactRowDistance, referenceFix) { id -> anchors[id]?.let(entityPose) }.place(inputs)
        }

        /** The gap between two cards side by side, dp: the layout estimate's (docs/spec/validation.md). */
        public const val CARDS_GAP_DP: Double = 24.0
    }
}

/**
 * Places [XrUiHost]'s current view from [head] with the host's layout limits and default slot; null when nothing is
 * shown or the host has no limits. See [XrUiPlacement.place].
 */
@JvmOverloads
public fun XrUiHost.placement(
    head: Pose3,
    entityPose: (XrUiAnchor) -> EntityFix? = { null },
    config: XrUiPlacementConfig = XrUiPlacementConfig.DEFAULT,
): XrUiPlacement? {
    val doc = doc ?: return null
    val limits = limits ?: return null
    return XrUiPlacement.place(doc, limits, head, entityPose, config, defaultSlot, kitSet = kitSet, actions = actions)
}

/**
 * The thresholds of [XrUiHeadLatch]. Starting points; tune them on a device.
 *
 * @property trackedFrames how many frames in a row ([com.datamesh.xr.toolkit.input.HandsFrame]s with a later time)
 *   must have a tracked, plausible head before one is taken (1 or more).
 * @property timeoutMs how long after the first frame offered in Full Space the latch waits for them, milliseconds; after
 *   that it takes the latest plausible head even if it is not tracked, and says so ([XrUiHeadLatch.timedOut]). 0 waits
 *   for ever.
 */
public data class XrUiHeadLatchConfig(
    val trackedFrames: Int = 5,
    val timeoutMs: Long = 3_000L,
) {
    init {
        require(trackedFrames >= 1) { "trackedFrames must be at least 1: $trackedFrames" }
        require(timeoutMs >= 0) { "timeoutMs must not be negative: $timeoutMs" }
    }
}

/**
 * Takes the head pose once, the way docs/android-xr-gotchas.md says to place from it: a tracked head pose
 * (`HandsFrame.head`, with device tracking on) after the app is in Full Space. It is kept until [reset], so the cards
 * of later views are placed from the same pose and do not follow the head. Never derive a head pose from the main
 * panel: on a device, feed the [HandsFrame]s; an estimate (for the emulator, whose head is fixed and not where its
 * camera is) belongs behind a switch the app owns. Not thread-safe: use it on one thread.
 *
 * A pose at the origin of ActivitySpace (within a millimetre), or with values that are not finite, is never taken: it is
 * what a runtime reports before it knows the head. A head that is not tracked
 * ([com.datamesh.xr.toolkit.input.HeadTrackingSource]) may be a stale pose from before Full Space: [offer] with a frame
 * waits for [XrUiHeadLatchConfig.trackedFrames] tracked frames in a row.
 *
 * @param config the thresholds.
 */
public class XrUiHeadLatch @JvmOverloads constructor(public val config: XrUiHeadLatchConfig = XrUiHeadLatchConfig()) {
    /** The head pose taken, or null before the first one. */
    public var head: Pose3? = null
        private set

    /** Whether the pose taken was taken at [XrUiHeadLatchConfig.timeoutMs] without enough tracked frames. */
    public var timedOut: Boolean = false
        private set

    private var run = 0
    private var lastTimeMs = Long.MIN_VALUE
    private var firstTimeMs = Long.MIN_VALUE
    private var latest: Pose3? = null

    /**
     * Offers the latest [head] pose (null while there is none) and whether the app is in [fullSpace]. Returns the pose
     * taken: the first plausible one offered in Full Space, then the same one until [reset]. It cannot tell a tracked
     * pose from a stale one: on a device, offer the [HandsFrame] instead.
     */
    public fun offer(head: Pose3?, fullSpace: Boolean): Pose3? {
        if (this.head == null && fullSpace && head != null && plausible(head)) this.head = head
        return this.head
    }

    /**
     * Offers [frame], whether its head is [headTracked] (`HandSource.isHeadTracked()`) and whether the app is in
     * [fullSpace]. Returns the pose taken: the head of the
     * [XrUiHeadLatchConfig.trackedFrames]-th frame in a row, in Full Space, whose head is tracked and plausible, then
     * the same one until [reset]. A frame offered again (no later [HandsFrame.timeMs]) does not count twice; a frame
     * without a tracked, plausible head starts the count again. After [XrUiHeadLatchConfig.timeoutMs] the latest
     * plausible head is taken anyway, with [timedOut] set.
     */
    public fun offer(frame: HandsFrame, headTracked: Boolean, fullSpace: Boolean): Pose3? {
        if (this.head != null) return this.head
        if (!fullSpace) { run = 0; return null }
        val t = frame.timeMs
        if (lastTimeMs != Long.MIN_VALUE && t <= lastTimeMs) return null
        lastTimeMs = t
        val h = frame.head
        if (h != null && firstTimeMs == Long.MIN_VALUE) firstTimeMs = t
        val ok = h != null && plausible(h)
        if (ok) latest = h
        run = if (ok && headTracked) run + 1 else 0
        if (run >= config.trackedFrames) {
            this.head = h
        } else if (config.timeoutMs > 0 && firstTimeMs != Long.MIN_VALUE && t - firstTimeMs >= config.timeoutMs && latest != null) {
            this.head = latest
            timedOut = true
        }
        return this.head
    }

    /** Forgets the pose taken, so the next [offer] in Full Space takes a new one: to put the cards in front again. */
    public fun reset() {
        head = null
        timedOut = false
        run = 0
        lastTimeMs = Long.MIN_VALUE
        firstTimeMs = Long.MIN_VALUE
        latest = null
    }

    /** Constants. */
    public companion object {
        /**
         * Whether [head] can be a real head pose: finite, not at the origin of ActivitySpace (within a millimetre, what a
         * runtime reports before it knows the head), with a unit rotation. An identity rotation alone is allowed: the
         * emulator's fixed head looks straight ahead.
         */
        @JvmStatic
        public fun plausible(head: Pose3): Boolean {
            val p = head.position
            val q = head.rotation
            val values = floatArrayOf(p.x, p.y, p.z, q.x, q.y, q.z, q.w)
            if (values.any { !it.isFinite() }) return false
            if (p.x * p.x + p.y * p.y + p.z * p.z < 1e-6f) return false
            val n = q.x * q.x + q.y * q.y + q.z * q.z + q.w * q.w
            return abs(n - 1f) < 1e-2f
        }
    }
}

/** The geometry of [XrUiPlacement.place]. */
internal class SlotPlacer(
    private val limits: LayoutLimits,
    head: Pose3,
    private val config: XrUiPlacementConfig,
    private val exactRowDistance: Boolean,
    referenceFix: EntityFix?,
    private val entity: (String) -> EntityFix?,
) {
    /** [inRow]: a `beside-anchor` card that fits beside its entity on neither side, placed in the row as `below`. */
    class Input(val index: Int, val slot: XrUiSlot, val anchorId: String?, val size: XrUiSizeDp, val inRow: Boolean = false)

    private val eye: Vec3 = head.position

    /** The head's heading, level, at the eye: where `world` cards go. */
    private val headingFrame: Pose3 = heading(head)

    /**
     * The centre of view, at the eye: -Z the line of sight to [referenceFix]'s entity (no roll), or [headingFrame].
     * The row is placed and every card measured in it.
     */
    private val frame: Pose3 = referenceFix?.pose?.let { toward(eye, it.position) } ?: headingFrame
    private val reference = if (frame === headingFrame) XrUiPlacementReference.HEADING else XrUiPlacementReference.ANCHORED_ENTITY
    private val keepOut = limits.centralKeepOutDeg
    private val gapDeg = angleOfDp(XrUiPlacement.CARDS_GAP_DP)

    private class Placed(val input: Input, val placedAs: XrUiSlot, val pose: Pose3?, val distanceM: Float, val mPerDp: Float)

    fun place(inputs: List<Input>): XrUiPlacement {
        val out = arrayOfNulls<Placed>(inputs.size)
        // beside-anchor cards whose entity is found and that fit beside it; the others join the row as below cards.
        // A beside-anchor card that fits on neither side of its entity goes in the row as a below card.
        val beside = ArrayList<Pair<Input, EntityFix>>()
        val row = ArrayList<Input>()
        val world = ArrayList<Input>()
        val notes = ArrayList<String>()
        for (c in inputs) when (c.slot) {
            XrUiSlot.BELOW, XrUiSlot.DOCK -> row += c
            XrUiSlot.BESIDE_ANCHOR -> {
                val e = c.anchorId?.let(entity)
                when {
                    e == null || !e.found -> {
                        row += Input(c.index, c.slot, c.anchorId, c.size, inRow = true)
                        notes += "card ${c.index} (beside-anchor, anchor ${c.anchorId}): its entity is not found; placed in the below row"
                    }
                    besideSides(c, e).isNotEmpty() -> beside += c to e
                    else -> {
                        row += Input(c.index, c.slot, c.anchorId, c.size, inRow = true)
                        notes += "card ${c.index} (beside-anchor, anchor ${c.anchorId}) fits on neither side of its entity " +
                            "within ${f(limits.besideAnchorConfig().maxYawFromGazeDeg.toDouble())} degrees across and " +
                            "${f(limits.besideAnchorConfig().maxPitchFromGazeDeg.toDouble())} up and down: placed in the below row"
                    }
                }
            }
            XrUiSlot.HAND -> out[c.index] = Placed(c, XrUiSlot.HAND, null, 0f, 0f)
            XrUiSlot.WORLD -> if (limits.allowWorld) world += c else out[c.index] = Placed(c, XrUiSlot.WORLD, null, 0f, 0f)
        }
        row.sortBy { it.index }
        val rowDistance = when {
            exactRowDistance -> config.distanceM
            // Every corner within reach: the centre nearer by the cosine of the widest half diagonal.
            config.withinReach -> clampDistance((limits.nearReachM * cos(rad(row.maxOfOrNull { halfDiagonalDeg(it) } ?: 0.0))).toFloat())
            else -> clampDistance(config.distanceM)
        }
        var rowPoses = placeRow(row, rowDistance, 0.0)
        val besidePoses = beside.map { (c, e) -> placeBeside(c, e, rowPoses) }
        // An entity in the band can leave its card on the row whichever side it takes: move the row aside instead.
        var shift = 0.0
        for (i in 0 until 6) {
            val delta = rowShift(rowPoses, besidePoses)
            if (delta == 0.0) break
            shift += delta
            rowPoses = placeRow(row, rowDistance, shift)
        }
        for (p in rowPoses) out[p.input.index] = p
        for (p in besidePoses) out[p.input.index] = p
        for (p in placeWorld(world)) out[p.input.index] = p

        val cards = out.map { measure(it!!) }
        val inView = cards.filter { it.inView }
        var l = Double.MAX_VALUE; var r = -Double.MAX_VALUE; var t = -Double.MAX_VALUE; var b = Double.MAX_VALUE
        for (c in inView) { l = min(l, c.leftDeg); r = max(r, c.rightDeg); t = max(t, c.topDeg); b = min(b, c.bottomDeg) }
        val spanH = if (inView.isEmpty()) 0.0 else r - l
        val spanV = if (inView.isEmpty()) 0.0 else t - b
        val inBudget = spanH <= limits.viewBudgetHDeg + EPS_DEG && spanV <= limits.viewBudgetVDeg + EPS_DEG
        return XrUiPlacement(frame, reference, cards, spanH, spanV, inBudget, cards.all { it.clearOfKeepOut }, notes, limits.viewBudgetHDeg)
    }

    /**
     * The row: the `below` and `dock` cards and the `beside-anchor` cards put in it ([Input.inRow]), side by side in
     * document order and centred on the centre of view (the layout estimate's model). Their centres are level with one
     * another, the tallest one's top at the band's top, lowered until clear of the keep-out (the inner top corners of
     * cards beside the centre come nearer it than their top edges' middles).
     */
    private fun placeRow(row: List<Input>, d: Float, shiftDeg: Double): List<Placed> {
        if (row.isEmpty()) return emptyList()
        val mPerDp = metresPerDp(d)
        val band = row.filter { inBand(it) }
        if (band.isEmpty()) return side(row, { 0.0 }, d, mPerDp, XrUiSlot.BELOW, shiftDeg)
        val tallest = band.maxOf { angleOfDp(it.size.height) }
        config.rowTopDeg?.let { top ->
            return side(row, { c -> if (inBand(c)) -(top + tallest / 2) else 0.0 }, d, mPerDp, XrUiSlot.BELOW, shiftDeg)
        }
        val top = max(limits.belowBandDeg.start, keepOut)
        var pitch = -(top + tallest / 2)
        var placed = emptyList<Placed>()
        repeat(8) {
            val p = pitch
            placed = side(row, { c -> if (inBand(c)) p else 0.0 }, d, mPerDp, XrUiSlot.BELOW, shiftDeg)
            val nearest = placed.filter { inBand(it.input) }.minOf { q -> nearest(q) }
            if (nearest >= keepOut - EPS_DEG) return placed
            pitch -= keepOut - nearest + 0.01
        }
        return placed
    }

    private fun inBand(c: Input) = c.slot == XrUiSlot.BELOW || c.slot == XrUiSlot.DOCK || c.inRow

    /** Half the angle across a card's diagonal. */
    private fun halfDiagonalDeg(c: Input): Double {
        val w = angleOfDp(c.size.width) / 2; val h = angleOfDp(c.size.height) / 2
        return deg(atan(sqrt(tan(rad(w)) * tan(rad(w)) + tan(rad(h)) * tan(rad(h)))))
    }

    /** The `world` cards: one row ahead, its bottom at the keep-out above the centre of view. */
    private fun placeWorld(world: List<Input>): List<Placed> {
        if (world.isEmpty()) return emptyList()
        val d = clampDistance(config.worldDistanceM)
        val tallest = world.maxOf { angleOfDp(it.size.height) }
        return side(world, { keepOut + tallest / 2 }, d, metresPerDp(d), XrUiSlot.WORLD, on = headingFrame)
    }

    /**
     * [cards] side by side, [XrUiPlacement.CARDS_GAP_DP] apart and centred [shiftDeg] right of [on]'s -Z, each card's
     * centre [pitchOf] it degrees up; each faces the eye with no roll. Positions are angles across (out of [on]'s
     * vertical plane) and up (out of its horizontal plane), the measure of [XrUiCardPose] when [on] is [frame].
     */
    private fun side(
        cards: List<Input>,
        pitchOf: (Input) -> Double,
        d: Float,
        mPerDp: Float,
        keep: XrUiSlot,
        shiftDeg: Double = 0.0,
        on: Pose3 = frame,
    ): List<Placed> {
        val widths = cards.map { angleOfDp(it.size.width) }
        val total = widths.sum() + gapDeg * (cards.size - 1)
        var at = -total / 2 + shiftDeg
        return cards.mapIndexed { i, card ->
            val across = rad(at + widths[i] / 2)
            at += widths[i] + gapDeg
            val x = sin(across); val y = sin(rad(pitchOf(card)))
            val local = Vec3(x.toFloat(), y.toFloat(), (-sqrt(max(0.0, 1 - x * x - y * y))).toFloat())
            val dir = on.rotation.rotate(local)
            val placedAs = if (keep != XrUiSlot.BELOW) keep else if (card.inRow) XrUiSlot.BELOW else card.slot
            Placed(card, placedAs, Pose3(eye + dir * d, Quat.lookRotation(dir)), d, mPerDp)
        }
    }

    /**
     * The placements of a `beside-anchor` card beside its entity ([BesideAnchor], from the centre of view) that fit
     * within the field of view: on its right and on its left, the right first; empty when neither fits.
     */
    private fun besideSides(c: Input, fix: EntityFix): List<Placed> {
        // The card's size depends on its distance, which is the entity's kept inside the range.
        val d = clampDistance(fix.pose!!.position.distanceTo(eye))
        val mPerDp = metresPerDp(d)
        val out = ArrayList<Placed>(2)
        for (right in booleanArrayOf(true, false)) {
            val anchor = BesideAnchor(limits.besideAnchorConfig(gapDeg = config.anchorGapDeg, preferRight = right))
            val pose = anchor.update(frame, fix, (c.size.width * mPerDp).toFloat(), (c.size.height * mPerDp).toFloat()) ?: continue
            // A fresh solver takes the other side itself when its side does not fit and the other does.
            if (anchor.fits && anchor.onRight == right) out += Placed(c, XrUiSlot.BESIDE_ANCHOR, pose, pose.position.distanceTo(eye), mPerDp)
        }
        return out
    }

    /**
     * A `beside-anchor` card beside its entity: on the first side of [besideSides] that overlaps none of the row and
     * keeps the view within its budget, or on the first side (the row then moves aside).
     */
    private fun placeBeside(c: Input, fix: EntityFix, row: List<Placed>): Placed {
        val sides = besideSides(c, fix)
        return sides.firstOrNull { fits(it, row) } ?: sides.first()
    }

    /**
     * How far to move the row across (degrees, right positive) so that it clears the first `beside-anchor` card it
     * overlaps: to that card's far side's gap; 0 when it overlaps none.
     */
    private fun rowShift(row: List<Placed>, beside: List<Placed>): Double {
        if (row.isEmpty()) return 0.0
        val rows = row.map { measure(it) }
        val l = rows.minOf { it.leftDeg }; val r = rows.maxOf { it.rightDeg }
        for (p in beside) {
            if (p.pose == null) continue
            val b = measure(p)
            val hit = rows.any { a -> a.leftDeg < b.rightDeg && b.leftDeg < a.rightDeg && a.bottomDeg < b.topDeg && b.bottomDeg < a.topDeg }
            if (!hit) continue
            return if ((b.leftDeg + b.rightDeg) / 2 >= (l + r) / 2) b.leftDeg - gapDeg - r else b.rightDeg + gapDeg - l
        }
        return 0.0
    }

    /** Whether [p] overlaps none of [row] and keeps the in-view span within the horizontal budget. */
    private fun fits(p: Placed, row: List<Placed>): Boolean {
        val a = measure(p)
        var l = a.leftDeg; var r = a.rightDeg
        for (o in row) {
            val b = measure(o)
            if (a.leftDeg < b.rightDeg && b.leftDeg < a.rightDeg && a.bottomDeg < b.topDeg && b.bottomDeg < a.topDeg) return false
            l = min(l, b.leftDeg); r = max(r, b.rightDeg)
        }
        return r - l <= limits.viewBudgetHDeg + EPS_DEG
    }

    // The heading frame's axes and the eye, as floats: measuring allocates nothing per point.
    private val fr = frame.right
    private val fu = frame.up
    private val ff = frame.forward
    private val ex = eye.x; private val ey = eye.y; private val ez = eye.z

    /** A card's face: its centre and its right and up axes, as floats. */
    private class Face(pose: Pose3) {
        val cx = pose.position.x; val cy = pose.position.y; val cz = pose.position.z
        private val r = pose.right; private val u = pose.up
        val rx = r.x; val ry = r.y; val rz = r.z
        val ux = u.x; val uy = u.y; val uz = u.z
    }

    private fun measure(p: Placed): XrUiCardPose {
        val size = p.input.size
        val pose = p.pose
        val wM = (size.width * p.mPerDp).toFloat()
        val hM = (size.height * p.mPerDp).toFloat()
        if (pose == null) {
            return XrUiCardPose(p.input.index, p.input.slot, p.input.anchorId, size, null, 0f, 0f, 0f, 0f,
                Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, true, p.input.inRow)
        }
        val face = Face(pose)
        var l = Double.MAX_VALUE; var r = -Double.MAX_VALUE; var t = -Double.MAX_VALUE; var b = Double.MAX_VALUE
        // The edges' extreme angles are not all at their corners: sample along each edge.
        for (i in 0..EDGE_SAMPLES) {
            val s = i.toFloat() / EDGE_SAMPLES - 0.5f
            for (e in 0 until 4) {
                val x = when (e) { 0 -> -wM / 2; 1 -> wM / 2; else -> s * wM }
                val y = when (e) { 2 -> hM / 2; 3 -> -hM / 2; else -> s * hM }
                val across = angle(face, x, y, AXIS_ACROSS)
                val up = angle(face, x, y, AXIS_UP)
                l = min(l, across); r = max(r, across); t = max(t, up); b = min(b, up)
            }
        }
        val near = nearest(pose, face, wM, hM)
        val exempt = p.placedAs == XrUiSlot.BESIDE_ANCHOR || p.placedAs == XrUiSlot.HAND || p.placedAs == XrUiSlot.WORLD
        return XrUiCardPose(p.input.index, p.input.slot, p.input.anchorId, size, pose, p.distanceM, p.mPerDp, wM, hM,
            l, r, t, b, near, exempt || near >= keepOut - EPS_DEG, p.input.inRow)
    }

    private fun nearest(p: Placed): Double = p.pose!!.let { pose ->
        nearest(pose, Face(pose), (p.input.size.width * p.mPerDp).toFloat(), (p.input.size.height * p.mPerDp).toFloat())
    }

    /** The true angle from the centre of view to the nearest point of a [wM] x [hM] card at [pose]. */
    private fun nearest(pose: Pose3, face: Face, wM: Float, hM: Float): Double {
        // Where the line of sight meets the card's plane: the nearest point when it is inside the card.
        val n = pose.rotation.rotate(Vec3(0f, 0f, 1f))
        val denom = ff dot n
        if (abs(denom) > 1e-6f) {
            val t = ((pose.position - eye) dot n) / denom
            if (t > 0f) {
                val local = pose.inverseTransformPoint(eye + ff * t)
                if (abs(local.x) <= wM / 2 && abs(local.y) <= hM / 2) return 0.0
            }
        }
        // Otherwise on an edge: the angle along a straight edge has one minimum, so a ternary search finds it.
        var best = Double.MAX_VALUE
        for (e in 0 until 4) {
            // Edge e from corner e to corner e + 1: top-left, top-right, bottom-right, bottom-left.
            val ax = if (e == 0 || e == 3) -wM / 2 else wM / 2; val ay = if (e < 2) hM / 2 else -hM / 2
            val bx = if (e == 0 || e == 1) wM / 2 else -wM / 2; val by = if (e == 0 || e == 3) hM / 2 else -hM / 2
            var lo = 0f; var hi = 1f
            repeat(40) {
                val m1 = lo + (hi - lo) / 3; val m2 = hi - (hi - lo) / 3
                val a1 = angle(face, ax + (bx - ax) * m1, ay + (by - ay) * m1, AXIS_CENTRE)
                val a2 = angle(face, ax + (bx - ax) * m2, ay + (by - ay) * m2, AXIS_CENTRE)
                if (a1 < a2) hi = m2 else lo = m1
            }
            val m = (lo + hi) / 2
            best = min(best, angle(face, ax + (bx - ax) * m, ay + (by - ay) * m, AXIS_CENTRE))
        }
        return best
    }

    /**
     * The angle of the point ([x], [y]) of [face], seen from the eye, degrees: [AXIS_ACROSS] out of the vertical plane
     * through the heading (right positive), [AXIS_UP] out of the level plane (up positive), [AXIS_CENTRE] from the
     * centre of view.
     */
    private fun angle(face: Face, x: Float, y: Float, axis: Int): Double {
        val dx = face.cx + face.rx * x + face.ux * y - ex
        val dy = face.cy + face.ry * x + face.uy * y - ey
        val dz = face.cz + face.rz * x + face.uz * y - ez
        val len = sqrt((dx * dx + dy * dy + dz * dz).toDouble())
        if (len < 1e-9) return 0.0
        return when (axis) {
            AXIS_ACROSS -> deg(asin(((dx * fr.x + dy * fr.y + dz * fr.z) / len).coerceIn(-1.0, 1.0)))
            AXIS_UP -> deg(asin(((dx * fu.x + dy * fu.y + dz * fu.z) / len).coerceIn(-1.0, 1.0)))
            else -> deg(acos(((dx * ff.x + dy * ff.y + dz * ff.z) / len).coerceIn(-1.0, 1.0)))
        }
    }

    private fun clampDistance(d: Float): Float =
        d.toDouble().coerceIn(limits.panelDistanceM.start, limits.panelDistanceM.endInclusive).toFloat()

    companion object {
        private const val EPS_DEG = 1e-3
        private const val EDGE_SAMPLES = 16
        private const val AXIS_ACROSS = 0
        private const val AXIS_UP = 1
        private const val AXIS_CENTRE = 2

        /** Degrees one dp covers, as a flat card facing the eye draws it: the layout estimate's dp. */
        private val DP_RAD: Double = rad(XrUiLayout.DEG_PER_DP)

        fun metresPerDp(d: Float): Float = (d * tan(DP_RAD)).toFloat()

        /** The angle a card [dp] wide covers, facing the eye: never more than the estimate's dp times [XrUiLayout.DEG_PER_DP]. */
        fun angleOfDp(dp: Double): Double = deg(2 * atan(dp * tan(DP_RAD) / 2))

        /**
         * [head]'s heading: its forward flattened onto the floor. Looking straight down, the top of the head points
         * ahead (straight up, behind), so its up is flattened instead.
         */
        fun heading(head: Pose3): Pose3 {
            val f = head.forward
            var flat = Vec3(f.x, 0f, f.z).normalized()
            if (flat == Vec3.ZERO) {
                val u = head.up * (if (f.y < 0f) 1f else -1f)
                flat = Vec3(u.x, 0f, u.z).normalized().let { if (it == Vec3.ZERO) Vec3.FORWARD else it }
            }
            return Pose3(head.position, Quat.lookRotation(flat))
        }

        /**
         * The frame at [eye] whose -Z points at [target], with no roll; null when [target] is at the eye or within
         * [MAX_REFERENCE_PITCH_DEG] of straight above or below it, where the frame's roll is not defined well.
         */
        fun toward(eye: Vec3, target: Vec3): Pose3? {
            val to = target - eye
            if (to.length < 1e-3f) return null
            val dir = to.normalized()
            if (abs(dir.y) > sin(rad(MAX_REFERENCE_PITCH_DEG))) return null
            return Pose3(eye, Quat.lookRotation(dir))
        }

        /** The steepest line of sight to an anchored entity that is still a centre of view, degrees. */
        const val MAX_REFERENCE_PITCH_DEG: Double = 80.0

        /** The unit direction [yawDeg] right and [pitchDeg] up of -Z. */
        fun direction(yawDeg: Double, pitchDeg: Double): Vec3 {
            val y = rad(yawDeg); val p = rad(pitchDeg)
            return Vec3((sin(y) * cos(p)).toFloat(), sin(p).toFloat(), (-cos(y) * cos(p)).toFloat())
        }

        fun rad(deg: Double): Double = deg * PI / 180
        fun deg(rad: Double): Double = rad * 180 / PI
    }
}

private fun f(d: Double): String = if (d.isNaN()) "-" else String.format(java.util.Locale.ROOT, "%.1f", d)
