// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.ui.coach

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.datamesh.xr.toolkit.input.HandJoint
import com.datamesh.xr.toolkit.input.HandShapeModel
import com.datamesh.xr.toolkit.input.HandSide
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.theme.LocalXrTheme
import com.datamesh.xr.toolkit.theme.XrType
import com.datamesh.xr.toolkit.ui.xrGlass
import com.datamesh.xr.toolkit.ui.xrMinTargetSize

/**
 * A hand coach: an animated, translucent hand looping a gesture, with [text] (your hint, in your app's language) under
 * it, to show new users what to do. Decide when it shows with [HandCoachPolicy] and pass the result as [visible] (it
 * fades in and out).
 *
 * ```kotlin
 * val policy = remember { HandCoachPolicy(startMs = SystemClock.uptimeMillis()) }
 * val visible = policy.update(SystemClock.uptimeMillis(), handTracked = frame.left.tracked || frame.right.tracked)
 * XrHandCoach("Turn your palm up to open the menu", visible = visible,
 *     dismissLabel = "Got it", onDismiss = { policy.dismiss(SystemClock.uptimeMillis()) })
 * ```
 *
 * The hand is drawn from the toolkit's hand model ([HandShapeModel]) in perspective; it is decorative, so TalkBack
 * reads only the text (announced when the coach appears) and the dismiss button.
 *
 * @param text the hint under the hand.
 * @param modifier the coach's modifier.
 * @param visible whether the coach shows.
 * @param gestures the gestures to loop through, one per [loopMs].
 * @param side which hand to draw.
 * @param loopMs how long one gesture loop lasts, ms.
 * @param handSize the size of the square the hand is drawn in.
 * @param dismissLabel the dismiss button's label; with [onDismiss], a button is shown under the text.
 * @param onDismiss called when the dismiss button is pressed.
 */
@Composable
public fun XrHandCoach(
    text: String,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
    gestures: List<HandCoachGesture> = listOf(HandCoachGesture.PALM_UP),
    side: HandSide = HandSide.RIGHT,
    loopMs: Int = 2_400,
    handSize: Dp = 160.dp,
    dismissLabel: String? = null,
    onDismiss: (() -> Unit)? = null,
) {
    AnimatedVisibility(visible, modifier, enter = fadeIn(), exit = fadeOut()) {
        val theme = LocalXrTheme.current
        val count = gestures.size.coerceAtLeast(1)
        val loop by rememberInfiniteTransition(label = "coach").animateFloat(
            0f, count.toFloat(), infiniteRepeatable(tween(loopMs * count, easing = LinearEasing), RepeatMode.Restart), label = "loop",
        )
        Column(
            Modifier.xrGlass(theme.colors.backplate, RoundedCornerShape(16.dp), theme.colors, theme.shapes.edgeWidth)
                .widthIn(max = 320.dp).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val gesture = gestures.getOrElse(loop.toInt().coerceIn(0, count - 1)) { HandCoachGesture.PALM_UP }
            val phase = loop - loop.toInt()
            CoachHand(gesture, phase, side, theme.colors.accent, Modifier.size(handSize))
            Text(text, style = XrType.Body, color = theme.colors.textHi, textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (dismissLabel != null && onDismiss != null) {
                Box(
                    Modifier.xrMinTargetSize().clickable(role = Role.Button, onClick = onDismiss)
                        .xrGlass(theme.colors.tonalFill, theme.shapes.button, theme.colors, theme.shapes.edgeWidth)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(dismissLabel, style = XrType.ButtonLabel, color = theme.colors.textHi) }
            }
        }
    }
}

/** The bones drawn as fingers: each from its metacarpal out to its tip. */
private val fingers: List<List<HandJoint>> = listOf(
    listOf(HandJoint.THUMB_METACARPAL, HandJoint.THUMB_PROXIMAL, HandJoint.THUMB_DISTAL, HandJoint.THUMB_TIP),
    listOf(HandJoint.INDEX_PROXIMAL, HandJoint.INDEX_INTERMEDIATE, HandJoint.INDEX_DISTAL, HandJoint.INDEX_TIP),
    listOf(HandJoint.MIDDLE_PROXIMAL, HandJoint.MIDDLE_INTERMEDIATE, HandJoint.MIDDLE_DISTAL, HandJoint.MIDDLE_TIP),
    listOf(HandJoint.RING_PROXIMAL, HandJoint.RING_INTERMEDIATE, HandJoint.RING_DISTAL, HandJoint.RING_TIP),
    listOf(HandJoint.LITTLE_PROXIMAL, HandJoint.LITTLE_INTERMEDIATE, HandJoint.LITTLE_DISTAL, HandJoint.LITTLE_TIP),
)

/** The outline of the palm. */
private val palmOutline: List<HandJoint> = listOf(
    HandJoint.WRIST, HandJoint.THUMB_METACARPAL, HandJoint.INDEX_PROXIMAL, HandJoint.MIDDLE_PROXIMAL,
    HandJoint.RING_PROXIMAL, HandJoint.LITTLE_PROXIMAL, HandJoint.LITTLE_METACARPAL,
)

/** The coach camera's distance from the hand, metres: close enough for some perspective on the poke. */
internal const val CoachCameraM: Float = 0.45f

/** The height of the view the hand is fitted into, metres. */
internal const val CoachViewM: Float = 0.2f

/**
 * [joints] (the coach's view frame, metres) in perspective from a camera [CoachCameraM] in front, as fractions of the
 * drawing's size: (0, 0) top-left, (1, 1) bottom-right, [CoachViewM] tall at the hand's depth.
 */
internal fun projectCoach(joints: Map<HandJoint, Pose3>): Map<HandJoint, Offset> = joints.mapValues { (_, p) ->
    val v = p.position
    val s = CoachCameraM / (CoachCameraM - v.z).coerceAtLeast(0.05f)
    Offset(0.5f + v.x * s / CoachViewM, 0.5f - v.y * s / CoachViewM)
}

@Composable
private fun CoachHand(gesture: HandCoachGesture, phase: Float, side: HandSide, color: Color, modifier: Modifier) {
    val pose = coachPose(gesture, phase)
    val points = projectCoach(HandShapeModel.joints(side, pose.palm, pose.shape))
    val depth = if (gesture == HandCoachGesture.POKE) pokeDepth(phase) else 0f
    Canvas(modifier) { drawHand(points, color, depth) }
}

private fun DrawScope.drawHand(points: Map<HandJoint, Offset>, color: Color, pokeDepth: Float) {
    fun at(j: HandJoint): Offset? = points[j]?.let { Offset(it.x * size.width, it.y * size.height) }
    val outline = palmOutline.mapNotNull { at(it) }
    if (outline.size == palmOutline.size) {
        val path = Path().apply { moveTo(outline[0].x, outline[0].y); outline.drop(1).forEach { lineTo(it.x, it.y) }; close() }
        drawPath(path, color.copy(alpha = 0.22f))
        drawPath(path, color.copy(alpha = 0.6f), style = Stroke(1.5.dp.toPx()))
    }
    for (finger in fingers) {
        val pts = finger.mapNotNull { at(it) }
        pts.zipWithNext().forEach { (a, b) -> drawLine(color.copy(alpha = 0.22f), a, b, strokeWidth = 11.dp.toPx(), cap = StrokeCap.Round) }
        pts.zipWithNext().forEach { (a, b) -> drawLine(color.copy(alpha = 0.75f), a, b, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round) }
    }
    // The poke target: a ring at the fingertip that fills as the press goes in.
    if (pokeDepth > 0f) at(HandJoint.INDEX_TIP)?.let {
        drawCircle(color.copy(alpha = 0.3f + 0.5f * pokeDepth), radius = 9.dp.toPx(), center = it, style = Stroke(2.dp.toPx()))
        drawCircle(color.copy(alpha = 0.35f * pokeDepth), radius = 9.dp.toPx() * pokeDepth, center = it)
    }
}
