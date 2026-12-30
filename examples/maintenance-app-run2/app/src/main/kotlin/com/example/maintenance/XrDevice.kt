// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.xr.runtime.Session
import androidx.xr.runtime.SessionCreateSuccess
import androidx.xr.scenecore.scene
import com.datamesh.xr.toolkit.input.ArCoreHandSource
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.solvers.RenderedPanel
import com.datamesh.xr.toolkit.solvers.RenderedPanelProbe
import kotlinx.coroutines.launch

/**
 * The Android XR side of the app: the Jetpack XR session, Full Space (so the 3D model can be shown), the head pose and
 * the device's hands. On a phone, the Android XR emulator without the spatial API, or in Robolectric, [xrCapable] is
 * false and nothing here runs: the app is then a 2D panel with a dock and voice.
 *
 * Call [open] once the hand-tracking and head-tracking permissions have been asked for ([Permissions]).
 */
class XrDevice(private val activity: ComponentActivity) {
    /** Whether the device has the Android XR spatial API. */
    val xrCapable: Boolean = activity.packageManager.hasSystemFeature(FeatureXrSpatial)

    /** The session, once it is created and Full Space has been asked for; null before, or without Android XR. */
    var session by mutableStateOf<Session?>(null)
        private set

    /** The device's hands and head, or null without a session or without the hand-tracking permission. */
    var hands by mutableStateOf<ArCoreHandSource?>(null)
        private set

    /** Creates the session, asks for Full Space, turns on device tracking and creates the hand source. */
    fun open() {
        if (!xrCapable || session != null) return
        activity.lifecycleScope.launch {
            val result = runCatching { Session.create(context = activity, lifecycleOwner = activity) }
                .onFailure { Log.w(LogTag, "session not created", it) }.getOrNull()
            val s = (result as? SessionCreateSuccess)?.session
            if (s == null) {
                Log.w(LogTag, "no session: ${result?.javaClass?.simpleName}")
                return@launch
            }
            // Entering Full Space restarts the renderer, which cancels models still loading: ask before loading.
            runCatching { s.scene.requestFullSpace() }.onFailure { Log.w(LogTag, "full space refused", it) }
            // Without device tracking HandsFrame.head is null: the palm-up menu never appears.
            if (granted(activity, Permissions.HEAD)) {
                if (!ArCoreHandSource.enableDeviceTracking(s)) Log.w(LogTag, "device tracking not supported")
            }
            if (granted(activity, Permissions.HANDS)) {
                hands = ArCoreHandSource(s, hasPermission = { granted(activity, Permissions.HANDS) })
            }
            session = s
        }
    }

    private var probe: RenderedPanelProbe? = null
    private var viewEyeAt = 0L
    private var viewEyeCache: Pose3? = null

    /** The main panel as it is drawn (Full Space draws it larger than it reports), or null without a session. */
    fun mainPanel(): RenderedPanel? {
        val s = session ?: return null
        return runCatching {
            val p = probe ?: RenderedPanelProbe(s, s.scene.mainPanelEntity).also { probe = it }
            p.read()
        }.onFailure { Log.w(LogTag, "main panel not read", it) }.getOrNull()
    }

    /**
     * Where the wearer's eye probably is, from the drawn main panel ([ViewEstimate.eye]); null without a session.
     * Read at most every [ViewEyeRefreshMs], so simulated hands can call it every frame and still follow the panel when
     * it is moved.
     */
    fun viewEye(): Pose3? {
        val now = SystemClock.uptimeMillis()
        if (viewEyeCache == null || now - viewEyeAt >= ViewEyeRefreshMs) {
            mainPanel()?.let { viewEyeCache = ViewEstimate.eye(it) }
            viewEyeAt = now
        }
        return viewEyeCache
    }

    /**
     * The device's [head] when it looks at the main panel ([ViewEstimate.plausible]), else null. On a headset the
     * head is trusted; on the emulator its fixed head pose is not where its camera is, so the panel is used instead.
     */
    fun trustedHead(head: Pose3?): Pose3? {
        head ?: return null
        val panel = mainPanel() ?: return null
        return head.takeIf { ViewEstimate.plausible(it, panel) }
    }

    /** Asks for Full Space again, for example when the app returns from Home Space. */
    fun resume() {
        session?.let { s -> runCatching { s.scene.requestFullSpace() } }
    }

    /** The runtime permissions Android XR needs for hands and the head pose. */
    object Permissions {
        const val HANDS = "android.permission.HAND_TRACKING"
        const val HEAD = "android.permission.HEAD_TRACKING"
        val ALL = arrayOf(HANDS, HEAD)
    }

    companion object {
        const val LogTag = "MaintenanceXr"
        const val ViewEyeRefreshMs = 250L
        private const val FeatureXrSpatial = "android.software.xr.api.spatial"

        fun granted(context: Context, permission: String): Boolean =
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}
