// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.annotation.SuppressLint
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.xr.runtime.DeviceTrackingMode
import androidx.xr.runtime.Session
import androidx.xr.runtime.SessionConfigureSuccess
import androidx.xr.runtime.SessionCreateSuccess
import androidx.xr.scenecore.SpatialCapability
import androidx.xr.scenecore.scene
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.RenderedPanel
import com.datamesh.xr.toolkit.solvers.RenderedPanelProbe
import java.util.function.Consumer
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The log tag of the app's XR side: the session, the model, the panels. */
const val XrLogTag: String = "MaintenanceXr"

/**
 * The Jetpack XR side of the app, one per activity: the [session] (made only where the device has the Android XR
 * spatial API, so phones and Robolectric tests never touch the XR runtime) and whether the app is in Full Space.
 */
@Stable
class AppXr internal constructor(val activity: ComponentActivity?, val supported: Boolean) {
    /** The session, once made; null where XR is not [supported], while it is being made, or if making it failed. */
    var session by mutableStateOf<Session?>(null)
        internal set

    /** Making the session failed. */
    var failed by mutableStateOf(false)
        internal set

    /**
     * The app can show 3D content (SceneCore's `SPATIAL_3D_CONTENT`): only in Full Space. SceneCore draws no entity but
     * the main panel in Home Space, so the app asks for Full Space again whenever it loses it.
     */
    var fullSpace by mutableStateOf(false)
        internal set

    /**
     * The main panel as the system first drew it in Full Space, before the app resized or moved it: what
     * [SceneLayout] keeps everything inside. Null until then, and without a session.
     */
    var home by mutableStateOf<RenderedPanel?>(null)
        internal set

    internal var probe: RenderedPanelProbe? = null

    /**
     * The main panel's pose and size as drawn now, or null without a session. Read through the toolkit's
     * [RenderedPanelProbe]: in Full Space the system can draw the main panel larger than its own pose and size
     * report (about 1.75 times on the Android XR emulator).
     */
    fun mainPanel(): RenderedPanel? = runCatching { probe?.read() }
        .onFailure { Log.w(XrLogTag, "main panel not read", it) }.getOrNull()
}

/** The app's [AppXr]: makes the session and asks for Full Space, and keeps asking while this is composed. */
@Composable
fun rememberAppXr(): AppXr {
    val activity = LocalContext.current.findActivity()
    val xr = remember(activity) {
        AppXr(activity, activity?.packageManager?.hasSystemFeature(SpatialFeature) == true)
    }
    LaunchedEffect(xr) {
        val a = xr.activity
        if (a == null || !xr.supported) return@LaunchedEffect
        val session = runCatching { Session.create(context = a, lifecycleOwner = a) }
            .onFailure { Log.w(XrLogTag, "session create failed", it) }
            .getOrNull()
            .let { (it as? SessionCreateSuccess)?.session }
        if (session == null) {
            xr.failed = true
            return@LaunchedEffect
        }
        Log.i(XrLogTag, "session created")
        // Manual fix (not from the agent): the head pose, which the palm-up check needs, comes from device tracking,
        // and Jetpack XR leaves it off. The toolkit's sample turns it on the same way.
        if (!enableDeviceTracking(session)) Log.w(XrLogTag, "device tracking not on: no head pose for the hand menu")
        val scene = session.scene
        fun requestFullSpace() = runCatching { scene.requestFullSpace() }.onFailure { Log.w(XrLogTag, "Full Space refused", it) }
        val listener = Consumer<Set<SpatialCapability>> { caps ->
            val full = SpatialCapability.SPATIAL_3D_CONTENT in caps
            if (full != xr.fullSpace) Log.i(XrLogTag, "Full Space: $full")
            xr.fullSpace = full
            if (!full) requestFullSpace()
        }
        scene.addSpatialCapabilitiesChangedListener(listener)
        try {
            xr.probe = runCatching { RenderedPanelProbe(session, scene.mainPanelEntity) }
                .onFailure { Log.w(XrLogTag, "main panel probe not made", it) }.getOrNull()
            requestFullSpace()
            xr.fullSpace = runCatching { SpatialCapability.SPATIAL_3D_CONTENT in scene.spatialCapabilities }.getOrDefault(false)
            Log.i(XrLogTag, "Full Space: ${xr.fullSpace}")
            xr.session = session
            launch {
                // Home: the main panel once Full Space has settled (entering it can change how the panel is drawn).
                snapshotFlow { xr.fullSpace }.first { it }
                delay(HomeSettleMs)
                xr.home = xr.mainPanel()?.also {
                    Log.i(XrLogTag, "main panel as first drawn: ${it.widthM} x ${it.heightM} m at ${it.pose.position}, " +
                        "facing ${it.pose.rotation.rotate(Vec3(0f, 0f, 1f))}, drawn ${it.scale}x reported")
                }
            }
            awaitCancellation()
        } finally {
            scene.removeSpatialCapabilitiesChangedListener(listener)
        }
    }
    return xr
}

private const val SpatialFeature = "android.software.xr.api.spatial"

/** How long after entering Full Space the main panel is read as home. */
private const val HomeSettleMs = 500L

internal tailrec fun Context.findActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Device tracking on, other settings kept. `Config.copy` is restricted API in xr-runtime 1.0.0, as in the toolkit. */
@SuppressLint("RestrictedApi")
private fun enableDeviceTracking(s: Session): Boolean = runCatching {
    val config = s.config
    config.deviceTracking != DeviceTrackingMode.DISABLED ||
        s.configure(config.copy(deviceTracking = DeviceTrackingMode.LAST_KNOWN)) is SessionConfigureSuccess
}.onFailure { Log.w(XrLogTag, "device tracking configure failed", it) }.getOrDefault(false)
