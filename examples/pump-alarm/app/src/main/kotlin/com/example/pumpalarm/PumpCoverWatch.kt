// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.datamesh.xr.toolkit.entity.FixedPoseLocator
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.input.isHeadTracked
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.render.XrUiCoverConfig
import com.datamesh.xr.toolkit.render.XrUiHeadDrift
import com.datamesh.xr.toolkit.render.XrUiPlacement
import kotlinx.coroutines.delay

/**
 * The rough cover check while the app runs: once a second, the cards where [placement] put them against the pumps'
 * fixes in [locator], seen from where the wearer's live, tracked eye is ([hands]), not from the eye the cards were
 * placed from (the pre-display check's `probe.cover` sees them from that eye, where they are clear by construction).
 * The angles are measured facing the way the cards were placed (`XrUiPlacement.covers` with an eye position), and
 * only while the wearer faces roughly that way (within [PumpCoverWatchFacingDeg]): looking elsewhere, the wearer does
 * not see the cards over the pumps. It logs a change of state only, once it has held for two checks in a row: a
 * warning when a card starts to cover a pump (with how far the live eye is from the eye the pumps were placed from,
 * [latched]), a line when none does any more; at most one line every [PumpCoverWatchQuietMs]. A rough check: see
 * `XrUiPlacement.covers`.
 */
@Composable
fun PumpCoverWatch(placement: XrUiPlacement, hands: HandSource?, locator: FixedPoseLocator, latched: Pose3?) {
    LaunchedEffect(placement, hands) {
        val source = hands ?: return@LaunchedEffect
        var reported: Set<String> = emptySet()
        var seen: Set<String>? = null
        var loggedAt = Long.MIN_VALUE
        while (true) {
            delay(1_000)
            val f = source.frames.value
            val live = f.head?.takeIf { source.isHeadTracked() } ?: continue
            if (kotlin.math.abs(XrUiHeadDrift.headingDeltaDeg(placement.head, live)) > PumpCoverWatchFacingDeg) continue
            val fixes = PumpViews.sceneEntities.associateWith { locator.fix(it) }
            val found = placement.covers(fixes, XrUiCoverConfig.DEFAULT, live.position).covers
            val ids = found.mapTo(sortedSetOf()) { it.entityId }
            val stable = ids == seen
            seen = ids
            val now = SystemClock.uptimeMillis()
            if (!stable || ids == reported || (loggedAt != Long.MIN_VALUE && now - loggedAt < PumpCoverWatchQuietMs)) continue
            if (ids.isEmpty()) {
                Log.i(PumpDevice.LogTag, "cover watch: no card covers a pump any more")
            } else {
                val delta = latched?.let {
                    "live eye ${"%.2f".format((live.position - it.position).length)} m from the eye the pumps were placed from " +
                        "(${"%+.2f".format(live.position.y - it.position.y)} m up)"
                } ?: "no latched eye"
                Log.w(PumpDevice.LogTag, "COVER: a card may cover a pump as seen from where the wearer's eye is now (a rough check): " +
                    found.joinToString("; ") + "; $delta")
            }
            reported = ids
            loggedAt = now
        }
    }
}

/** The cover watch checks only while the wearer's heading is within this of the cards' heading, degrees. */
const val PumpCoverWatchFacingDeg = 30.0

/** The least time between two lines of the cover watch, milliseconds. */
const val PumpCoverWatchQuietMs = 10_000L
