// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.interaction.InputArbiter
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.spec.XrUiButton
import com.datamesh.xr.toolkit.spec.XrUiDoc
import com.datamesh.xr.toolkit.spec.XrUiKitNode
import com.datamesh.xr.toolkit.spec.XrUiNode
import com.datamesh.xr.toolkit.spec.XrUiSlot
import com.datamesh.xr.toolkit.spec.XrUiToggle
import com.datamesh.xr.toolkit.spec.XrUiValue
import kotlin.math.acos

/**
 * The thresholds of [XrUiViewTransition]. Starting points; tune them on a device.
 *
 * @property deferMaxMs how long a new view waits for the hands to let go, milliseconds (0 or more). After that it is
 *   swapped in anyway; the new view's engines ([XrUiTargetEngines]) still trigger nothing until the hands let go.
 * @property fadeMs how long the new view's cards fade in, milliseconds (0 or more; 0 for no fade). 150 to 250 ms reads
 *   as a change without slowing the wearer down.
 * @property maxJumpDeg how far, seen from the eye, a card with the same ID in both views may have moved and still be
 *   kept where it was (degrees, 0 or more). A card that would move farther is drawn as new, fading in.
 */
public data class XrUiViewTransitionConfig(
    val deferMaxMs: Long = 2000L,
    val fadeMs: Long = 200L,
    val maxJumpDeg: Double = 2.0,
) {
    init {
        require(deferMaxMs >= 0) { "deferMaxMs must not be negative: $deferMaxMs" }
        require(fadeMs >= 0) { "fadeMs must not be negative: $fadeMs" }
        require(maxJumpDeg >= 0.0) { "maxJumpDeg must not be negative: $maxJumpDeg" }
    }
}

/**
 * Swaps generated views in so that a hand still on the old view never triggers anything in the new one
 * (docs/render.md, "Switching views"). Pure logic with no Android types; time is the caller's millisecond clock.
 *
 * - **Wait for the hands.** A view [submit]ted while a hand has an owner in [arbiter] (a pinch, a poke or a grab, or a
 *   hit an engine claimed), or while the caller says it is [busy][update], is queued, and only the latest one is kept.
 *   It is swapped in on the first [update] with the hands free, or [XrUiViewTransitionConfig.deferMaxMs] after it was
 *   first queued, whichever comes first ([forced] says which).
 * - **Release.** On a swap, every owner the old view registered with [own] is released from both hands in [arbiter].
 *   Owners of other engines keep their hands.
 * - **Arm delay.** The new view's own engines wait for the hands ([XrUiTargetEngines.armDelayMs], 250 ms by default,
 *   and until no press holds a control): make new engines for each view, as before.
 * - **Same IDs.** Nodes keep their identity across the swap by the IDs they already carry ([nodeIds]): [retained] is
 *   the IDs in both views. A card in both views that has not moved more than [XrUiViewTransitionConfig.maxJumpDeg]
 *   keeps its old pose and does not fade; every other card of the new view fades in over
 *   [XrUiViewTransitionConfig.fadeMs] ([alpha]).
 *
 * The first view is shown at once, without a fade. Call it from one thread. [update] allocates nothing while no view
 * is queued.
 *
 * @param config the thresholds.
 * @param arbiter the hands' owners, or null when the caller passes [update]'s `busy` itself.
 * @property config the thresholds.
 */
public class XrUiViewTransition @JvmOverloads constructor(
    public val config: XrUiViewTransitionConfig = XrUiViewTransitionConfig(),
    private val arbiter: InputArbiter? = null,
) {
    private var shown: View? = null
    private var pending: View? = null
    private var pendingSinceMs = Long.MIN_VALUE
    private var shownAtMs = Long.MIN_VALUE
    private var fades = false
    private val owners = ArrayList<Any>()

    /** The view shown now, or null before the first one and after [clear]. */
    public val shownId: String? get() = shown?.id

    /** The view waiting for the hands, or null. */
    public val pendingId: String? get() = pending?.id

    /** Whether the last swap came after [XrUiViewTransitionConfig.deferMaxMs] with a hand still busy. */
    public var forced: Boolean = false
        private set

    /** The node IDs of the view shown now that the view before it had too; empty for the first view. */
    public var retained: Set<String> = emptySet()
        private set

    /** Whether a hand has an owner in [arbiter]. */
    public val handsBusy: Boolean
        get() = arbiter != null && (arbiter.owner(HandSide.LEFT) != null || arbiter.owner(HandSide.RIGHT) != null)

    /**
     * Queues the view [viewId] with the node IDs [nodeIds] (see [nodeIds]). Returns true when it is shown at once:
     * the first view, or right after [clear]. Otherwise it waits for the next [update], replacing any view still
     * waiting (which keeps its place in time: the wait is counted from the first view queued).
     */
    public fun submit(viewId: String, nodeIds: Set<String>): Boolean {
        val v = View(viewId, nodeIds)
        if (shown == null && pending == null) {
            shown = v
            retained = emptySet()
            forced = false
            fades = false
            return true
        }
        pending = v
        return false
    }

    /** [submit] with [doc]'s ID and [nodeIds] of it, its cards in [defaultSlot] when they have no slot. */
    @JvmOverloads
    public fun submit(doc: XrUiDoc, defaultSlot: XrUiSlot = XrUiSlot.BELOW): Boolean = submit(doc.id, nodeIds(doc, defaultSlot))

    /**
     * Registers [owner] (an engine of the view shown now, for example its [XrUiTargetEngines]) as a claimant in
     * [arbiter]: it is released from both hands when the next view is swapped in.
     */
    public fun own(owner: Any) {
        if (owners.none { it == owner }) owners += owner
    }

    /**
     * Swaps the waiting view in when the hands are free (no owner in [arbiter], and not [busy]) or when it has waited
     * [XrUiViewTransitionConfig.deferMaxMs]. Call it every frame while a view is waiting. Returns true on the update
     * that swaps.
     */
    @JvmOverloads
    public fun update(timeMs: Long, busy: Boolean = false): Boolean {
        val next = pending ?: return false
        if (pendingSinceMs == Long.MIN_VALUE) pendingSinceMs = timeMs
        val waiting = busy || handsBusy
        if (waiting && timeMs - pendingSinceMs < config.deferMaxMs) return false
        val old = shown
        if (arbiter != null) {
            for (i in owners.indices) {
                arbiter.release(HandSide.LEFT, owners[i])
                arbiter.release(HandSide.RIGHT, owners[i])
            }
        }
        owners.clear()
        retained = if (old == null) emptySet() else next.ids.intersect(old.ids)
        shown = next
        pending = null
        pendingSinceMs = Long.MIN_VALUE
        shownAtMs = timeMs
        forced = waiting
        fades = old != null && config.fadeMs > 0
        return true
    }

    /** How far the view shown now has faded in at [timeMs], 0 to 1: 1 for the first view and once the fade is over. */
    public fun fade(timeMs: Long): Float {
        if (!fades) return 1f
        return ((timeMs - shownAtMs).toFloat() / config.fadeMs).coerceIn(0f, 1f)
    }

    /** The opacity at [timeMs] of a card of the view shown now: 1 when it [keeps] its place, otherwise [fade]. */
    public fun alpha(keeps: Boolean, timeMs: Long): Float = if (keeps) 1f else fade(timeMs)

    /** Forgets every view: the next one submitted is shown at once. Releases the owners registered with [own]. */
    public fun clear() {
        if (arbiter != null) for (o in owners) { arbiter.release(HandSide.LEFT, o); arbiter.release(HandSide.RIGHT, o) }
        owners.clear()
        shown = null
        pending = null
        pendingSinceMs = Long.MIN_VALUE
        retained = emptySet()
        forced = false
        fades = false
    }

    private class View(val id: String, val ids: Set<String>)

    /** Node identity, and the transition that does nothing. */
    public companion object {
        /**
         * No transition: [XrUiHost] swaps every view in at once, without waiting for the hands, without a fade and
         * without keeping cards in place. The new view's engines still wait for the hands. For tests and tools.
         */
        @JvmField
        public val None: XrUiViewTransition = XrUiViewTransition(XrUiViewTransitionConfig(deferMaxMs = 0, fadeMs = 0, maxJumpDeg = 0.0))

        /**
         * The IDs that identify [doc]'s nodes across views. The format gives nodes no `id` of their own, so a node is
         * known by the ID it carries:
         *  - a button or a switch by its action: `action:<id>`;
         *  - a value by its data: `data:<id>`;
         *  - a card by its slot and its anchor: `card:<slot>:anchor:<id>`; a card without an anchor by its slot and the
         *    first identified node in it: `card:<slot>:<that node's ID>`. A root column's child that is not a card is a
         *    card in [defaultSlot].
         *
         * A key that two nodes of the view share (the same action on two buttons, two cards on one anchor) identifies
         * neither: it is left out, so neither is carried over.
         */
        @JvmStatic
        @JvmOverloads
        public fun nodeIds(doc: XrUiDoc, defaultSlot: XrUiSlot = XrUiSlot.BELOW): Set<String> =
            ids(XrUiPipeline.layout(doc, defaultSlot, ArrayList())).let { (nodes, cards) -> nodes + cards.filterNotNull() }

        /** [nodeIds] of [cards]: the unique node IDs (cards excluded), and each card's ID or null. */
        internal fun ids(cards: List<RenderCard>): Pair<Set<String>, List<String?>> {
            val counts = HashMap<String, Int>()
            val perCard = cards.map { card -> ArrayList<String>().also { out -> card.children.forEach { keys(it, out) } } }
            for (keys in perCard) for (k in keys) counts[k] = (counts[k] ?: 0) + 1
            val nodes = counts.filterValues { it == 1 }.keys
            val cardKeys = cards.mapIndexed { i, card ->
                val slot = card.slot.json
                card.anchorId?.let { "card:$slot:anchor:$it" } ?: perCard[i].firstOrNull { it in nodes }?.let { "card:$slot:$it" }
            }
            val cardCounts = cardKeys.filterNotNull().groupingBy { it }.eachCount()
            return nodes to cardKeys.map { k -> k?.takeIf { cardCounts[it] == 1 } }
        }

        private fun keys(node: XrUiNode, out: MutableList<String>) {
            when (node) {
                is XrUiButton -> out += "action:${node.actionId}"
                is XrUiToggle -> out += "action:${node.actionId}"
                is XrUiValue -> out += "data:${node.dataId}"
                is XrUiKitNode -> node.fallback?.let { keys(it, out) }
                else -> node.children.forEach { keys(it, out) }
            }
        }
    }
}

/**
 * Which cards of [next] keep their place from [previous], and [next] with those cards at their old poses. A card keeps
 * its place when both views were placed from the same centre of view, it has the same card ID, slot and size, it moved
 * no more than [maxJumpDeg] seen from the eye, and at its old place it overlaps none of the cards that do not keep
 * theirs (a neighbour that grew, say).
 */
internal fun settle(
    previous: XrUiPlacement?,
    previousIds: List<String?>,
    next: XrUiPlacement,
    nextIds: List<String?>,
    maxJumpDeg: Double,
): Pair<XrUiPlacement, BooleanArray> {
    val keeps = BooleanArray(next.cards.size)
    if (previous == null || previous.head != next.head) return next to keeps
    val eye = next.head.position
    val from = IntArray(next.cards.size) { -1 }
    val used = BooleanArray(previous.cards.size)
    for ((i, card) in next.cards.withIndex()) {
        val id = nextIds.getOrNull(i) ?: continue
        val pose = card.pose ?: continue
        val j = previousIds.indices.firstOrNull { !used[it] && previousIds[it] == id } ?: continue
        val old = previous.cards.getOrNull(j) ?: continue
        val oldPose = old.pose ?: continue
        if (old.slot != card.slot || old.sizeDp != card.sizeDp) continue
        if (angleDeg(oldPose.position - eye, pose.position - eye) > maxJumpDeg) continue
        used[j] = true
        from[i] = j
        keeps[i] = true
    }
    // A kept card must not overlap a card placed anew; dropping one places it anew too, so repeat until none does.
    var changed = true
    while (changed) {
        changed = false
        for (i in keeps.indices) {
            if (!keeps[i]) continue
            val old = previous.cards[from[i]]
            if (next.cards.indices.any { k -> k != i && !keeps[k] && next.cards[k].pose != null && overlaps(old, next.cards[k]) }) {
                keeps[i] = false
                changed = true
            }
        }
    }
    val cards = next.cards.mapIndexed { i, card ->
        if (!keeps[i]) return@mapIndexed card
        val old = previous.cards[from[i]]
        XrUiCardPose(i, old.slot, old.anchorId, old.sizeDp, old.pose, old.distanceM, old.metresPerDp, old.widthM, old.heightM,
            old.leftDeg, old.rightDeg, old.topDeg, old.bottomDeg, old.nearestToCentreDeg, old.clearOfKeepOut, old.inRowInstead)
    }
    return XrUiPlacement(next.head, next.reference, cards, next.spanHDeg, next.spanVDeg, next.inBudget, next.clearOfKeepOut, next.notes, next.viewBudgetHDeg) to keeps
}

/** Whether two cards placed from the same centre of view overlap in view (their angular boxes). */
private fun overlaps(a: XrUiCardPose, b: XrUiCardPose): Boolean =
    span(a.leftDeg, a.rightDeg, b.leftDeg, b.rightDeg) && span(a.topDeg, a.bottomDeg, b.topDeg, b.bottomDeg)

private fun span(a0: Double, a1: Double, b0: Double, b1: Double): Boolean =
    minOf(a0, a1) < maxOf(b0, b1) && minOf(b0, b1) < maxOf(a0, a1)

private fun angleDeg(a: Vec3, b: Vec3): Double {
    val la = a.length
    val lb = b.length
    if (la < 1e-6f || lb < 1e-6f) return 0.0
    return Math.toDegrees(acos(((a dot b) / (la * lb)).toDouble().coerceIn(-1.0, 1.0)))
}

/**
 * The arm delay of [XrUiTargetEngines]: clicks count only once [armDelayMs] has passed since the first update (and
 * since [reset]) with nothing held, from the next update on, so the release of a press held while waiting counts not.
 */
internal class XrUiArmGate {
    var armed = false
        private set
    private var firstMs = Long.MIN_VALUE

    /** Whether a click on this update counts. */
    fun pass(timeMs: Long, holding: Boolean, armDelayMs: Long): Boolean {
        if (armed) return true
        if (firstMs == Long.MIN_VALUE) firstMs = timeMs
        if (timeMs - firstMs >= armDelayMs && !holding) armed = true
        return false
    }

    fun reset() {
        armed = false
        firstMs = Long.MIN_VALUE
    }
}
