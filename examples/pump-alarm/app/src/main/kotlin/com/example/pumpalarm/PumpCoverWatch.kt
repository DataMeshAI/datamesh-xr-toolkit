// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.datamesh.xr.toolkit.entity.FixedPoseLocator
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.render.XrUiCoverConfig
import com.datamesh.xr.toolkit.render.XrUiHeadDrift
import com.datamesh.xr.toolkit.render.XrUiPlacement
import kotlinx.coroutines.delay

/**
 * The rough cover check while the app runs: once a second, the cards where [placement] put them against the pumps'
 * fixes in [locator], seen from the wearer's live, tracked eye ([hands]), not from the eye the cards were placed from
 * (the pre-display check's `probe.cover` sees them from that eye, where they are clear by construction). A card that
 * may cover a pump is logged as a warning, with how far the live eye is from the one the pumps were placed from
 * ([latched]); again when the set changes, or every [PumpCoverWatchRepeatMs] while it lasts, and once when it clears.
 * A rough check: see `XrUiPlacement.covers`.
 */
@Composable
fun PumpCoverWatch(placement: XrUiPlacement, hands: HandSource?, locator: FixedPoseLocator, latched: Pose3?) {
    LaunchedEffect(placement, hands) {
        val source = hands ?: return@LaunchedEffect
        var last: List<String> = emptyList()
        var loggedAt = Long.MIN_VALUE
        while (true) {
            delay(1_000)
            val f = source.frames.value
            val live = f.head?.takeIf { f.headTracked } ?: continue
            val fixes = PumpViews.sceneEntities.associateWith { locator.fix(it) }
            val found = placement.covers(fixes, XrUiCoverConfig.DEFAULT, live).covers
            val now = SystemClock.uptimeMillis()
            val ids = found.map { "card ${it.cardIndex} over ${it.entityId}" }
            if (ids.isEmpty()) {
                if (last.isNotEmpty()) Log.i(PumpDevice.LogTag, "cover watch: no card covers a pump any more")
                last = ids
                continue
            }
            if (ids == last && now - loggedAt < PumpCoverWatchRepeatMs) continue
            val delta = latched?.let {
                "live eye ${"%.2f".format(XrUiHeadDrift.moveM(it, live))} m from the eye the pumps were placed from " +
                    "(${"%+.2f".format(live.position.y - it.position.y)} m up), heading ${"%+.1f".format(XrUiHeadDrift.headingDeltaDeg(it, live))} deg"
            } ?: "no latched eye"
            Log.w(PumpDevice.LogTag, "COVER: a card may cover a pump as seen from the wearer's eye now (a rough check): " +
                found.joinToString("; ") + "; $delta")
            last = ids
            loggedAt = now
        }
    }
}

/** How often a cover that lasts is logged again, milliseconds. */
const val PumpCoverWatchRepeatMs = 10_000L
