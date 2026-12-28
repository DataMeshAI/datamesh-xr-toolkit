// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.theme.LocalXrTheme

/** The fingertips marked, per hand: the thumb and index tips, the two a pinch and a poke use. */
private val MarkedTips = listOf(HandJoint.THUMB_TIP, HandJoint.INDEX_TIP)

/** The number of markers: every marked tip of both hands. */
val FingertipSlots: Int = HandSide.entries.size * MarkedTips.size

/**
 * Where each fingertip marker goes in [frame]: [FingertipSlots] slots (left thumb, left index, right thumb, right
 * index), each the tip's position, or null while that hand is not tracked.
 */
fun fingertips(frame: HandsFrame): List<Vec3?> = HandSide.entries.flatMap { side ->
    val hand = frame.hand(side)?.takeIf { it.tracked }
    MarkedTips.map { joint -> hand?.get(joint)?.position }
}

/** A marker's diameter, dp, and its scale: 10 dp at 1 mm per dp is a 1 cm dot. */
private const val MarkerDp = 10f
private const val MarkerMetresPerDp = 0.001f

/**
 * Small dots at the fingertips of [hands], each a panel of its own turned like the head, so it faces the wearer.
 * For simulated hands, which no one can see: the dots show where they poke and pinch. Nothing without a session.
 */
@Composable
fun FingertipMarkers(xr: AppXr, hands: HandSource) {
    if (xr.session == null) return
    val frame by hands.frames.collectAsState()
    val facing = frame.head?.rotation ?: Quat.IDENTITY
    val tips = fingertips(frame)
    for (i in 0 until FingertipSlots) {
        key(i) {
            WorldPanel(xr, tips[i]?.let { Pose3(it, facing) }, MarkerDp, MarkerDp, MarkerMetresPerDp, "fingertip-$i") {
                StarterTheme {
                    val colors = LocalXrTheme.current.colors
                    Box(Modifier.fillMaxSize().background(colors.backplate, CircleShape).border(2.dp, colors.accent, CircleShape))
                }
            }
        }
    }
}
