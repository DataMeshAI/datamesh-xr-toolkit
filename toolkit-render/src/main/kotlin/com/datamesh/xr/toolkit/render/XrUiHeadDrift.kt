// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.input.isHeadTracked
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import kotlin.math.atan2
import kotlinx.coroutines.delay

/**
 * The thresholds of [XrUiHeadDrift]. Starting points; tune them on a device.
 *
 * @property maxMoveM how far the wearer's neck may move from where it was when the cards were placed, metres: a change
 *   of posture (sitting down, standing up) or a step aside. Turning or tilting the head does not count (see
 *   [XrUiHeadDrift.neck]).
 * @property dwellMs how long the neck must stay past that, tracked all the time, before the cards are placed again,
 *   milliseconds.
 */
public data class XrUiHeadDriftConfig(
    val maxMoveM: Float = 0.25f,
    val dwellMs: Long = 2_000L,
) {
    init {
        require(maxMoveM > 0f) { "maxMoveM must be positive: $maxMoveM" }
        require(dwellMs >= 0) { "dwellMs must not be negative: $dwellMs" }
    }
}

/**
 * Decides when to place the cards again from the live head, for an app whose cards are placed once from a head pose
 * ([XrUiHeadLatch]) but whose wearer changes posture: sits down, stands up or steps aside. Opt-in: the default is still
 * to place once. Pure logic with no Android types; time is the caller's millisecond clock. Use it on one thread.
 *
 * Cards placed in the world stay put when the wearer turns or tilts the head; only a lasting change of where the wearer
 * is counts. The eye itself moves when the head turns (it is in front of the neck), so [update] compares the neck
 * ([neck]: a point [NECK_DOWN_M] below and [NECK_BACK_M] behind the eye, in the head's axes, an approximate model)
 * rather than the eye. It returns the live head once the neck has been more than [XrUiHeadDriftConfig.maxMoveM] from
 * where it was when the cards were placed for [XrUiHeadDriftConfig.dwellMs] in a row, with the head tracked all the
 * time. While the caller says it is busy (a press or a hold on a control, a view transition running) it waits, and
 * returns the head on the first update after. Only the cards move: content fixed in the world (the entities they are
 * about) stays where it is, so the cards are placed again about the same entities. [rememberXrUiDriftingHead] does
 * this for [XrUiSpatialPanels], with the view transition's fade.
 *
 * @param config the thresholds.
 */
public class XrUiHeadDrift @JvmOverloads constructor(public val config: XrUiHeadDriftConfig = XrUiHeadDriftConfig()) {
    private var sinceMs = Long.MIN_VALUE

    /** Whether the neck was past the limit at the last [update] (tracked). */
    public var drifted: Boolean = false
        private set

    /**
     * Compares the [live] head ([liveTracked]: tracked now) with [placedFrom], the head the cards were placed from, at
     * [timeMs]. Returns [live] when the cards should be placed again from it, otherwise null. Returning it starts the
     * count again, as does a neck back within the limit or a head not tracked.
     */
    public fun update(placedFrom: Pose3, live: Pose3?, liveTracked: Boolean, timeMs: Long, busy: Boolean): Pose3? {
        if (live == null || !liveTracked || !XrUiHeadLatch.plausible(live)) {
            sinceMs = Long.MIN_VALUE
            drifted = false
            return null
        }
        drifted = moveM(placedFrom, live) > config.maxMoveM
        if (!drifted) {
            sinceMs = Long.MIN_VALUE
            return null
        }
        if (sinceMs == Long.MIN_VALUE) sinceMs = timeMs
        if (timeMs - sinceMs < config.dwellMs || busy) return null
        sinceMs = Long.MIN_VALUE
        return live
    }

    /** Forgets the count: after the cards were placed again by other means. */
    public fun reset() {
        sinceMs = Long.MIN_VALUE
        drifted = false
    }

    /** The neck model and pure helpers. */
    public companion object {
        /** How far below the eye the neck's pivot is taken, in the head's axes, metres (an approximate model). */
        public const val NECK_DOWN_M: Float = 0.10f

        /** How far behind the eye the neck's pivot is taken, in the head's axes, metres (an approximate model). */
        public const val NECK_BACK_M: Float = 0.08f

        /** The neck's pivot of [head]: [NECK_DOWN_M] below and [NECK_BACK_M] behind the eye, in the head's axes. */
        @JvmStatic
        public fun neck(head: Pose3): Vec3 = head.position + head.rotation.rotate(Vec3(0f, -NECK_DOWN_M, NECK_BACK_M))

        /** How far the neck of [b] is from that of [a], metres: how far the wearer moved, turning the head aside. */
        @JvmStatic
        public fun moveM(a: Pose3, b: Pose3): Float = (neck(b) - neck(a)).length

        /**
         * How far the heading of [b] is turned from that of [a], degrees, -180 to 180 (positive: to the left). A head
         * looking straight up or down has no heading: 0.
         */
        @JvmStatic
        public fun headingDeltaDeg(a: Pose3, b: Pose3): Double {
            val fa = a.forward
            val fb = b.forward
            if (fa.x * fa.x + fa.z * fa.z < 1e-6f || fb.x * fb.x + fb.z * fb.z < 1e-6f) return 0.0
            val ha = atan2(-fa.x.toDouble(), -fa.z.toDouble())
            val hb = atan2(-fb.x.toDouble(), -fb.z.toDouble())
            var d = Math.toDegrees(hb - ha)
            while (d > 180.0) d -= 360.0
            while (d < -180.0) d += 360.0
            return d
        }
    }
}

/**
 * The head to place [host]'s cards from ([XrUiSpatialPanels]): [latched] at first, then the live head from [hands]
 * each time [XrUiHeadDrift] says the wearer has changed posture (never for turning the head). Opt-in; pass [latched] straight to [XrUiSpatialPanels] to
 * place once.
 *
 * When the head changes, the current view is submitted again, so it goes through the host's view transition: it waits
 * while a hand holds a control in the transition's arbiter, and the cards that move fade in at their new place instead
 * of jumping. The new head takes effect in the same frame as the view it is shown with. It never starts while
 * [XrUiViewTransition] has a view waiting or fading in, while a button is armed for its second step, or while [busy]
 * says so: pass the app's own knowledge of a press in progress there (the system's pointer claims nothing in the
 * arbiter). The view's fields keep their values; an armed confirmation would be cancelled, so none is armed then.
 *
 * Only the cards are placed again: entities fixed in the world stay put, and the cards are placed about them as before.
 * [onReplace] gets the head before and after, once each time, for a log.
 *
 * @param host the host whose view is shown.
 * @param latched the head taken once ([XrUiHeadLatch]); null before. A new one starts over from it.
 * @param hands the live hands and head, or null: then [latched] is returned. Its head counts only while tracked
 *   (`HandSource.isHeadTracked()`).
 * @param config the thresholds.
 * @param sampleMs how often the live head is compared, milliseconds.
 */
@Composable
public fun rememberXrUiDriftingHead(
    host: XrUiHost,
    latched: Pose3?,
    hands: HandSource?,
    config: XrUiHeadDriftConfig = XrUiHeadDriftConfig(),
    busy: () -> Boolean = { false },
    sampleMs: Long = 100L,
    onReplace: (from: Pose3, to: Pose3) -> Unit = { _, _ -> },
): Pose3? {
    val state = remember(latched, host) { DriftState(latched) }
    val appBusy by rememberUpdatedState(busy)
    val report by rememberUpdatedState(onReplace)
    // The new head goes with the view submitted for it, in the same composition.
    val view = host.current
    val waiting = state.pending
    if (waiting != null && view !== state.requestedOn) {
        val from = state.placedFrom
        state.placedFrom = waiting
        state.pending = null
        if (from != null) state.replaced = from to waiting
    }
    SideEffect { state.replaced?.let { (a, b) -> state.replaced = null; report(a, b) } }
    LaunchedEffect(state, hands) {
        val source = hands ?: return@LaunchedEffect
        val drift = XrUiHeadDrift(config)
        while (true) {
            delay(sampleMs)
            val from = state.placedFrom ?: continue
            val now = host.clockMs()
            if (state.pending != null) {
                // The view was refused or never shown: give up on this head and start counting again.
                if (now - state.requestedAtMs > GIVE_UP_MS) { state.pending = null; drift.reset() }
                continue
            }
            val tr = host.transition
            val hostBusy = tr.pendingId != null || tr.handsBusy || tr.fade(now) < 1f || host.awaitingConfirmation != null
            val f = source.frames.value
            val next = drift.update(from, f.head, source.isHeadTracked(), now, hostBusy || appBusy()) ?: continue
            val doc = host.doc ?: continue
            state.requestedOn = host.current
            state.requestedAtMs = now
            state.pending = next
            host.submit(doc)
        }
    }
    return state.placedFrom
}

/** Read and written on the main thread only: in composition and in the effect. Not state: the view's change recomposes. */
private class DriftState(latched: Pose3?) {
    var placedFrom: Pose3? = latched
    var pending: Pose3? = null
    var requestedOn: RenderView? = null
    var requestedAtMs = 0L
    var replaced: Pair<Pose3, Pose3>? = null
}

/** How long a view submitted for a new head may take to be shown before the head is given up, milliseconds. */
private const val GIVE_UP_MS = 5_000L
