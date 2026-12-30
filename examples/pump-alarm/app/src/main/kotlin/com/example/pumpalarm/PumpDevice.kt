// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.pumpalarm

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.xr.runtime.Session
import androidx.xr.runtime.SessionCreateSuccess
import androidx.xr.runtime.math.FloatSize2d
import androidx.xr.scenecore.SpatialCapability
import androidx.xr.scenecore.scene
import com.datamesh.xr.toolkit.device.DetectedDevice
import com.datamesh.xr.toolkit.device.DeviceProfiles
import com.datamesh.xr.toolkit.device.detect
import com.datamesh.xr.toolkit.input.ArCoreHandSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The Android XR side of the app: the Jetpack XR session, Full Space (for the pump models), device tracking (for the
 * head pose), the device's hands and the detected device profile. Off Android XR (a phone, Robolectric) [xrCapable]
 * is false and nothing here runs: the app is then a flat card.
 *
 * Call [open] once the hand- and head-tracking permissions have been asked for ([Permissions]).
 */
class PumpDevice(private val activity: ComponentActivity) {
    /** Whether the device has the Android XR spatial API. */
    val xrCapable: Boolean = activity.packageManager.hasSystemFeature(DeviceProfiles.SPATIAL_FEATURE)

    /** The session, once it is created and Full Space has been asked for; null before, or without Android XR. */
    var session by mutableStateOf<Session?>(null)
        private set

    /** The device's hands and head, or null without a session or without the hand-tracking permission. */
    var hands by mutableStateOf<ArCoreHandSource?>(null)
        private set

    /** The detected device profile; read before the session too, so the card is checked against it from the start. */
    var detected by mutableStateOf(DeviceProfiles.detect(activity, null))
        private set

    /** Creates the session, asks for Full Space, turns device tracking on, creates the hand source and detects again. */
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
            // Without device tracking HandsFrame.head stays null and nothing can be placed from the head.
            if (granted(activity, Permissions.HEAD) && !ArCoreHandSource.enableDeviceTracking(s)) {
                Log.w(LogTag, "device tracking not supported")
            }
            if (granted(activity, Permissions.HANDS)) {
                hands = ArCoreHandSource(s, hasPermission = { granted(activity, Permissions.HANDS) })
            }
            detected = DeviceProfiles.detect(activity, s).also { logDevice(it) }
            session = s
        }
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
        const val LogTag = "PumpAlarm"

        fun granted(context: Context, permission: String): Boolean =
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

        private fun logDevice(d: DetectedDevice) {
            Log.i(LogTag, "device ${d.summary()}")
            for (line in d.evidence) Log.i(LogTag, "  $line")
        }
    }
}

/**
 * Waits until the app is in Full Space and the change has settled. Entering Full Space moves ActivitySpace, so a
 * head pose read before it does not match where content is drawn after it.
 */
suspend fun awaitFullSpace(session: Session) {
    while (runCatching { SpatialCapability.SPATIAL_3D_CONTENT !in session.scene.spatialCapabilities }.getOrDefault(false)) delay(100)
    delay(FullSpaceSettleMs)
}

private const val FullSpaceSettleMs = 500L

/** A landscape window's least width for its height: a window that turns square or portrait is a configuration change. */
private const val MinAspect = 1.15f

/** Whether the main panel was sized in this process. */
private var mainPanelSized = false

/**
 * Sizes the main panel to [widthPx] x [heightPx] of content, once per process and never square or portrait, so the
 * system draws no empty panel around the card (docs/android-xr-gotchas.md, "Don't leave an empty main panel").
 */
fun sizeMainPanelToContent(session: Session, widthPx: Int, heightPx: Int) {
    if (mainPanelSized || widthPx <= 0 || heightPx <= 0) return
    runCatching {
        val panel = session.scene.mainPanelEntity
        val pixelsPerMetre = panel.sizeInPixels.width / panel.size.width
        val h = heightPx / pixelsPerMetre
        val w = (widthPx / pixelsPerMetre).coerceAtLeast(h * MinAspect)
        Log.i(PumpDevice.LogTag, "main panel ${panel.size.width} x ${panel.size.height} m -> $w x $h m")
        panel.size = FloatSize2d(w, h)
        mainPanelSized = true
    }.onFailure { Log.w(PumpDevice.LogTag, "main panel not resized", it) }
}
