// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionContext
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.xr.runtime.Session
import androidx.xr.runtime.math.FloatSize2d
import androidx.xr.runtime.math.Pose
import androidx.xr.scenecore.PanelEntity
import androidx.xr.scenecore.scene

/**
 * A SceneCore panel in ActivitySpace, [widthM] x [heightM], showing [content], hidden until the caller enables it.
 * The activity owns the panel's lifecycle and saved state, as it does the main panel's; [parent] links its
 * composition to the caller's (theme, state). Square corners: the content draws its own shape. Null (logged) when
 * SceneCore refuses.
 */
fun composePanel(
    session: Session,
    activity: ComponentActivity,
    parent: CompositionContext,
    widthM: Float,
    heightM: Float,
    name: String,
    content: @Composable () -> Unit,
): PanelEntity? {
    val view = ComposeView(activity).apply {
        setViewTreeLifecycleOwner(activity)
        setViewTreeSavedStateRegistryOwner(activity)
        setParentCompositionContext(parent)
        setContent(content)
    }
    return runCatching {
        PanelEntity.create(session, view, FloatSize2d(widthM, heightM), name, Pose.Identity, session.scene.activitySpace)
            .also {
                it.cornerRadius = 0f
                it.setEnabled(false)
            }
    }.onFailure { Log.w(XrDevice.LogTag, "panel $name not created", it) }.getOrNull()
}
