// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.xr.runtime.Session
import com.datamesh.xr.toolkit.commands.HandMenuEngine
import com.datamesh.xr.toolkit.commands.HandMenuLayout
import com.datamesh.xr.toolkit.commands.XrCommand
import com.datamesh.xr.toolkit.ui.HandMenu

/**
 * The hand menu on Android XR (real or simulated hands): a SceneCore panel at the engine's `menu.pose` (ActivitySpace, +Z facing the eye),
 * shown while `menu.shown`, drawing [commands] with the engine's press visuals.
 *
 * One activation per button: the engine runs the poke, so the panel takes no system input. Its buttons are drawn
 * with no-op actions and the panel swallows pointer events, so a system pinch on it clicks nothing.
 */
@Composable
fun WorldHandMenu(session: Session, menu: HandMenuEngine.HandMenuState, commands: List<XrCommand>) {
    // The activity owns the panel's lifecycle and saved state, as it does the main panel's.
    val activity = LocalContext.current as ComponentActivity
    val parent = rememberCompositionContext()
    val latestCommands by rememberUpdatedState(commands)
    val latestMenu by rememberUpdatedState(menu)
    val n = commands.size.coerceAtMost(HandMenuLayout.MaxButtons)
    val widthDp = HandMenuLayout.width(n)
    val heightDp = HandMenuLayout.height(n)

    val entity = remember(session, n) {
        composePanel(session, activity, parent, widthDp * MenuMetresPerDp, heightDp * MenuMetresPerDp, "hand-menu") {
            FitDp(widthDp, heightDp) {
                StarterTheme { HandMenu(latestCommands.map { it.copy(onClick = {}) }, latestMenu.visuals) }
            }
        }
    }
    DisposableEffect(entity) { onDispose { runCatching { entity?.dispose() } } }
    SideEffect {
        val e = entity ?: return@SideEffect
        runCatching {
            val pose = menu.pose
            if (menu.shown && pose != null) e.setPose(pose.toRuntime())
            e.setEnabled(menu.shown && pose != null)
        }.onFailure { Log.w(XrDevice.LogTag, "hand menu panel not updated", it) }
    }
}

/**
 * Lays [content] out at [widthDp] x [heightDp] and scales it to fill the panel, whatever pixel size SceneCore gives
 * the panel, and swallows pointer input so the system's pinch does not press the menu's buttons.
 */
@Composable
private fun FitDp(widthDp: Float, heightDp: Float, content: @Composable () -> Unit) {
    BoxWithConstraints(
        Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        val scale = minOf(maxWidth.value / widthDp, maxHeight.value / heightDp).takeIf { it.isFinite() && it > 0f } ?: 1f
        Box(Modifier.requiredSize(widthDp.dp, heightDp.dp).graphicsLayer { scaleX = scale; scaleY = scale }) {
            content()
        }
    }
}
