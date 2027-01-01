// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.xr.runtime.Session
import androidx.xr.runtime.math.FloatSize2d
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.render.XrUiPlacement
import com.datamesh.xr.toolkit.solvers.RenderedPanelProbe
import kotlin.math.asin
import kotlin.math.roundToInt

/**
 * The status strip ([StatusStrip]) as a small SceneCore panel of its own, beside the view's cards at their distance
 * ([PumpLayout.statusPose]), its text [PumpLayout.StatusTextScale] of the cards' as seen from the eye. Square
 * corners; the size set is divided by the panel's drawn scale ([RenderedPanelProbe]) and set only when it changes. Hidden
 * while there is no [placement].
 */
@Composable
fun StatusStripPanel(session: Session, placement: XrUiPlacement?, content: @Composable () -> Unit) {
    val activity = LocalContext.current as ComponentActivity
    val parent = rememberCompositionContext()
    val panel = remember(session) {
        composePanel(session, activity, parent, "status strip", 0.1f to 0.1f) {
            FitContent(StripWidthDp.toFloat(), StripHeightDp.toFloat(), content)
        }
    }
    val probe = remember(panel) { panel?.let { RenderedPanelProbe(session, it) } }
    val applied = remember(panel) { floatArrayOf(-1f, -1f) }
    val appliedPose = remember(panel) { arrayOfNulls<com.datamesh.xr.toolkit.math.Pose3>(1) }
    DisposableEffect(panel) { onDispose { runCatching { panel?.setEnabled(false) } } }
    SideEffect {
        val e = panel ?: return@SideEffect
        runCatching {
            val p = placement
            val mpd = p?.let { PumpLayout.statusMetresPerDp(it) }
            val w = (mpd ?: 0f) * StripWidthDp
            val pose = if (p != null && mpd != null) PumpLayout.statusPose(p, w) else null
            if (pose == null || mpd == null) { e.setEnabled(false); return@runCatching }
            val scale = probe?.read()?.scale?.takeIf { it > 0f } ?: 1f
            val h = mpd * StripHeightDp
            if (applied[0] != w || applied[1] != h * scale) {
                e.size = FloatSize2d(w / scale, h / scale)
                applied[0] = w; applied[1] = h * scale
            }
            e.setEnabled(true)
            if (appliedPose[0] == pose) return@runCatching
            e.setPose(pose.toRuntime())
            appliedPose[0] = pose
            val x = pose.rotation.rotate(Vec3(1f, 0f, 0f))
            Log.i(PumpDevice.LogTag, "status strip at ${pose.position}, ${(pose.position - p!!.head.position).length} m from the eye, " +
                "${w} x ${h} m, roll ${"%.2f".format(Math.toDegrees(asin(x.y.toDouble())))} deg")
        }.onFailure { Log.w(PumpDevice.LogTag, "status strip not placed", it) }
    }
}

/** [content] laid out [widthDp] x [heightDp] and scaled to fill the panel, so a dp covers the angle intended. */
@Composable
internal fun FitContent(widthDp: Float, heightDp: Float, content: @Composable () -> Unit) {
    Layout(content = content, modifier = Modifier.fillMaxSize()) { measurables, constraints ->
        val w = (widthDp * density).roundToInt().coerceAtLeast(1)
        val h = (heightDp * density).roundToInt().coerceAtLeast(1)
        val placeable = measurables.first().measure(Constraints(maxWidth = w, maxHeight = h))
        val sx = constraints.maxWidth.toFloat() / w
        val sy = constraints.maxHeight.toFloat() / h
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.placeWithLayer(0, 0) {
                scaleX = sx; scaleY = sy
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
}
