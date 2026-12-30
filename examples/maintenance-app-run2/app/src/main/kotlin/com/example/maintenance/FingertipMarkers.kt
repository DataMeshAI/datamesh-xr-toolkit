// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.xr.runtime.Session
import androidx.xr.scenecore.PanelEntity
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.theme.LocalXrTheme

/**
 * Small dots at the fingertips of [hands], each a tiny SceneCore panel facing the head. For the debug build's
 * simulated hands, which nobody can see otherwise: the dots show where the hands are and, turning green, when a hand
 * pinches. The system draws real hands itself, so this is not used for them.
 */
@Composable
fun FingertipMarkers(session: Session, hands: HandSource) {
    val activity = LocalContext.current as ComponentActivity
    val parent = rememberCompositionContext()
    val pinching = remember { HandSide.entries.associateWith { mutableStateOf(false) } }
    val markers = remember(session) {
        HandSide.entries.flatMap { side ->
            Tips.map { joint ->
                val d = if (joint == HandJoint.INDEX_TIP || joint == HandJoint.THUMB_TIP) KeyDotM else DotM
                Marker(side, joint, composePanel(session, activity, parent, d, d, "tip-${side.name}-${joint.name}") {
                    Dot(pinching.getValue(side))
                })
            }
        }
    }
    DisposableEffect(markers) { onDispose { markers.forEach { runCatching { it.entity?.dispose() } } } }
    LaunchedEffect(hands, markers) {
        hands.frames.collect { frame ->
            for (side in HandSide.entries) pinching.getValue(side).value = isPinching(frame, side)
            for (m in markers) {
                val e = m.entity ?: continue
                val pose = markerPose(frame, m.side, m.joint)
                runCatching {
                    if (pose != null) e.setPose(pose.toRuntime())
                    e.setEnabled(pose != null)
                }
            }
        }
    }
}

/** The fingertips marked. */
val Tips: List<HandJoint> = listOf(
    HandJoint.THUMB_TIP, HandJoint.INDEX_TIP, HandJoint.MIDDLE_TIP, HandJoint.RING_TIP, HandJoint.LITTLE_TIP,
)

/** The dot's diameter: small, so it marks the tip rather than hides what it touches. Thumb and index a bit larger. */
const val DotM = 0.008f
const val KeyDotM = 0.012f

/** Thumb and index tips this close count as a pinch, for the marker colour only. */
const val PinchShownM = 0.02f

/** Where a marker goes: at the tip of a tracked hand, its face (+Z) turned to the head; null when not tracked. */
fun markerPose(frame: HandsFrame, side: HandSide, joint: HandJoint): Pose3? {
    val hand = frame.hand(side)?.takeIf { it.tracked } ?: return null
    val tip = hand[joint]?.position ?: return null
    val eye = frame.head?.position ?: return Pose3(tip)
    val away = tip - eye
    if (away.length < 1e-4f) return Pose3(tip)
    return Pose3(tip, Quat.lookRotation(away.normalized())) // -Z away from the eye: the face looks at it
}

/** Whether the [side] hand's thumb and index tips touch. */
fun isPinching(frame: HandsFrame, side: HandSide): Boolean {
    val hand = frame.hand(side)?.takeIf { it.tracked } ?: return false
    val thumb = hand[HandJoint.THUMB_TIP]?.position ?: return false
    val index = hand[HandJoint.INDEX_TIP]?.position ?: return false
    return thumb.distanceTo(index) < PinchShownM
}

private class Marker(val side: HandSide, val joint: HandJoint, val entity: PanelEntity?)

@Composable
private fun Dot(pinching: MutableState<Boolean>) {
    val on by pinching
    StarterTheme {
        val colors = LocalXrTheme.current.colors
        Box(Modifier.fillMaxSize().background(if (on) colors.pass else colors.accent, CircleShape))
    }
}
