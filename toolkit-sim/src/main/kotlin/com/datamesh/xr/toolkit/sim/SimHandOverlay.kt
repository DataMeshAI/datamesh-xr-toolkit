// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sim

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3

/** The bones drawn between joints: each finger from the wrist out to its tip. */
private val bones: List<List<HandJoint>> = listOf(
    listOf(HandJoint.WRIST, HandJoint.THUMB_METACARPAL, HandJoint.THUMB_PROXIMAL, HandJoint.THUMB_DISTAL, HandJoint.THUMB_TIP),
    listOf(HandJoint.WRIST, HandJoint.INDEX_METACARPAL, HandJoint.INDEX_PROXIMAL, HandJoint.INDEX_INTERMEDIATE, HandJoint.INDEX_DISTAL, HandJoint.INDEX_TIP),
    listOf(HandJoint.WRIST, HandJoint.MIDDLE_METACARPAL, HandJoint.MIDDLE_PROXIMAL, HandJoint.MIDDLE_INTERMEDIATE, HandJoint.MIDDLE_DISTAL, HandJoint.MIDDLE_TIP),
    listOf(HandJoint.WRIST, HandJoint.RING_METACARPAL, HandJoint.RING_PROXIMAL, HandJoint.RING_INTERMEDIATE, HandJoint.RING_DISTAL, HandJoint.RING_TIP),
    listOf(HandJoint.WRIST, HandJoint.LITTLE_METACARPAL, HandJoint.LITTLE_PROXIMAL, HandJoint.LITTLE_INTERMEDIATE, HandJoint.LITTLE_DISTAL, HandJoint.LITTLE_TIP),
)

/**
 * [joints] (ActivitySpace) projected straight onto the plane of a panel at [panelPose] (its local x right, y up, +z out
 * of the face), in dp at [metresPerDp]. The result is in dp with the ORIGIN AT THE PANEL'S CENTRE, x right and y DOWN
 * (Compose's direction): add (width / 2, height / 2) for top-left coordinates. Depth is dropped.
 */
public fun projectToPanel(joints: Map<HandJoint, Pose3>, panelPose: Pose3, metresPerDp: Float): Map<HandJoint, Offset> =
    joints.mapValues { (_, p) ->
        val local = panelPose.inverseTransformPoint(p.position)
        Offset(local.x / metresPerDp, -local.y / metresPerDp)
    }

/** A point (ActivitySpace) projected onto a panel's plane like [projectToPanel]: dp from the panel's centre, y down. */
public fun projectToPanel(point: Vec3, panelPose: Pose3, metresPerDp: Float): Offset {
    val local = panelPose.inverseTransformPoint(point)
    return Offset(local.x / metresPerDp, -local.y / metresPerDp)
}

/**
 * One simulated hand drawn flat over a panel, for debugging on the emulator: a line along each finger, a dot per joint
 * and a ring on the index tip (the poking finger), light cyan and white for a dark additive display. [joints] are dp
 * from the centre of this composable, y down (what [projectToPanel] returns); [caption] is drawn at the bottom (pass
 * your own, localised label, or an empty string for none). [ray], when given, is a far ray drawn as a line from its
 * first point to its second (the same dp frame; project the ray's origin and end with [projectToPanel]).
 */
@Composable
public fun SimHandOverlay(joints: Map<HandJoint, Offset>, caption: String, modifier: Modifier = Modifier, ray: Pair<Offset, Offset>? = null) {
    val line = Color(0xCC80E8FF)
    val dot = Color(0xFFE6FBFF)
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height / 2)
            fun at(j: HandJoint): Offset? = joints[j]?.let { c + Offset(it.x.dp.toPx(), it.y.dp.toPx()) }
            for (bone in bones) {
                bone.zipWithNext().forEach { (a, b) ->
                    val p = at(a); val q = at(b)
                    if (p != null && q != null) drawLine(line, p, q, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                }
            }
            for (j in joints.keys) at(j)?.let { drawCircle(dot, radius = 2.5.dp.toPx(), center = it) }
            at(HandJoint.INDEX_TIP)?.let { drawCircle(Color.White, radius = 7.dp.toPx(), center = it, style = Stroke(2.dp.toPx())) }
            ray?.let { (a, b) ->
                val p = c + Offset(a.x.dp.toPx(), a.y.dp.toPx()); val q = c + Offset(b.x.dp.toPx(), b.y.dp.toPx())
                drawLine(line, p, q, strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(dot, radius = 4.dp.toPx(), center = q)
            }
        }
        if (caption.isNotEmpty()) Text(caption, color = dot, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(4.dp))
    }
}
