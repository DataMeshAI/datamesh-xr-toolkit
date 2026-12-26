// Copyright 2026 DataMesh Inc.
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.xr.arcore.ArDevice
import androidx.xr.runtime.DeviceTrackingMode
import androidx.xr.runtime.Session
import androidx.xr.runtime.SessionConfigureSuccess
import androidx.xr.runtime.SessionCreateSuccess
import androidx.xr.runtime.math.Pose
import androidx.xr.scenecore.Space
import androidx.xr.scenecore.scene
import com.datamesh.xr.toolkit.anchors.ArCoreWorldAnchors
import com.datamesh.xr.toolkit.input.ArCoreHandSource
import com.datamesh.xr.toolkit.input.FarPointer
import com.datamesh.xr.toolkit.input.FarTarget
import com.datamesh.xr.toolkit.input.RectM
import com.datamesh.xr.toolkit.input.HandAvailability
import com.datamesh.xr.toolkit.input.HandsFrame
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Where the sample's hand pages get their input: the simulated hand and room, or the device's hands and ARCore. */
internal enum class SampleMode {
    /** Simulated hand and head, simulated room: runs on any phone or emulator. */
    SIMULATED,

    /** Real hand tracking, head pose, planes and anchors from the Android XR runtime. */
    DEVICE,
}

/** Whether a runtime feature the device pages use is on. */
internal enum class Feature {
    /** Not asked for yet. */
    OFF,

    /** On. */
    ON,

    /** The permission was denied. */
    NO_PERMISSION,

    /** The runtime refused it. */
    UNSUPPORTED,
}

/**
 * The device side of the sample, one per activity: the Jetpack XR session, one [ArCoreHandSource], head tracking (for
 * palm up, the hand ray and the near menu), plane tracking and [ArCoreWorldAnchors] (for tap to place). Kept above the
 * pages so switching tabs does not reconfigure the session. Everything runs on the main thread.
 *
 * [create] makes the session only when the device has the Android XR spatial API, so phones and the screenshot tests
 * never touch the XR runtime. [start] (after the permission answer) turns the features on; [stop] stops the hands.
 */
internal class DeviceXr(val activity: ComponentActivity) {
    /** The device has the Android XR spatial API. */
    val xrCapable: Boolean = activity.packageManager.hasSystemFeature(FEATURE_XR_SPATIAL)

    /** The XR session, once made. */
    var session by mutableStateOf<Session?>(null)
        private set

    /** Why there is no session, if making one failed. */
    var sessionProblem by mutableStateOf<String?>(null)
        private set

    /** The latest hands and head (ActivitySpace). */
    var frame by mutableStateOf(HandsFrame.EMPTY)
        private set

    /** The hand source's availability. */
    var hands by mutableStateOf(HandAvailability.OFF)
        private set

    /** Head tracking (device tracking), which gives [HandsFrame.head]. */
    var head by mutableStateOf(Feature.OFF)
        private set

    /** Plane tracking, which tap to place hit-tests against. */
    var planes by mutableStateOf(Feature.OFF)
        private set

    /** When a hand was last tracked ([SystemClock.uptimeMillis]), or 0. */
    var lastHandMs by mutableStateOf(0L)
        private set

    /** The anchors and hit tests, once there is a session. */
    var anchors: ArCoreWorldAnchors? = null
        private set

    private var source: ArCoreHandSource? = null
    private var jobs: List<Job> = emptyList()

    /** Makes the session (Android XR devices only). Calls [onReady] with the outcome. */
    fun create(onReady: (Session?) -> Unit) {
        if (!xrCapable) { onReady(null); return }
        activity.lifecycleScope.launch {
            val result = runCatching { Session.create(context = activity, lifecycleOwner = activity) }
                .onFailure { Log.w(ArCoreHandSource.TAG, "session create failed", it) }.getOrNull()
            val s = (result as? SessionCreateSuccess)?.session
            if (s == null) sessionProblem = result?.javaClass?.simpleName ?: "error"
            session = s
            if (s != null) anchors = ArCoreWorldAnchors(s, activity.lifecycleScope)
            onReady(s)
        }
    }

    /** Turns on Full Space, head tracking, plane tracking and the hands, each as far as its permission allows. */
    fun start() {
        val s = session ?: return
        if (jobs.isNotEmpty()) return
        runCatching { s.scene.requestFullSpace() }.onFailure { Log.w(ArCoreHandSource.TAG, "full space refused", it) }
        head = when {
            !granted(activity, PERMISSION_HEAD) -> Feature.NO_PERMISSION
            enableDeviceTracking(s) -> Feature.ON
            else -> Feature.UNSUPPORTED
        }
        planes = when {
            !granted(activity, PERMISSION_SCENE) -> Feature.NO_PERMISSION
            anchors?.enablePlaneTracking() == true -> Feature.ON
            else -> Feature.UNSUPPORTED
        }
        val src = source ?: ArCoreHandSource(s, hasPermission = { granted(activity, PERMISSION_HANDS) }).also { source = it }
        src.start(activity.lifecycleScope)
        jobs = listOf(
            activity.lifecycleScope.launch { src.availability.collect { hands = it } },
            activity.lifecycleScope.launch {
                var logged = false
                src.frames.collect { f ->
                    frame = f
                    if (f.anyTracked) lastHandMs = SystemClock.uptimeMillis()
                    if (!logged && f.head != null) { logged = true; logSpaces(s) }
                }
            },
        )
        Log.i(ArCoreHandSource.TAG, "device mode: head=$head planes=$planes")
    }

    /** Stops the hands (hand tracking costs power). Head and plane tracking stay as configured. */
    fun stop() {
        jobs.forEach { it.cancel() }; jobs = emptyList()
        source?.stop()
        hands = HandAvailability.OFF
    }

    /** Whether a hand was tracked within the last [withinMs]. */
    fun handSeen(nowMs: Long, withinMs: Long = 500L): Boolean = lastHandMs != 0L && nowMs - lastHandMs <= withinMs

    /** The one-line status, as a string resource. */
    @StringRes
    fun status(nowMs: Long): Int = when {
        session == null -> R.string.device_status_no_session
        hands == HandAvailability.NO_PERMISSION -> R.string.device_status_denied
        hands == HandAvailability.UNSUPPORTED -> R.string.device_status_unsupported
        hands != HandAvailability.RUNNING -> R.string.device_status_starting
        handSeen(nowMs) -> R.string.device_status_ok
        else -> R.string.device_status_no_hands
    }

    /** Logs once where perception space sits in ActivitySpace and the raw head pose, to check placement on a new device. */
    private fun logSpaces(s: Session) = runCatching {
        val scene = s.scene
        val origin = scene.perceptionSpace.transformPoseTo(Pose.Identity, scene.activitySpace)
        val raw = ArDevice.getInstance(s).state.value.devicePose
        Log.i(ArCoreHandSource.TAG, "perception origin in ActivitySpace: $origin; raw head (perception): $raw")
    }.onFailure { Log.w(ArCoreHandSource.TAG, "spaces not logged", it) }

    /** Whether the ray from a hand meets the main panel or [others]: a pinch there belongs to the system's input. */
    fun rayOnSystemPanel(ray: Ray3, others: List<FarTarget>): Boolean {
        val main = runCatching {
            val e = session?.scene?.mainPanelEntity ?: return@runCatching null
            val p = e.getPose(Space.ACTIVITY)
            val size = e.size
            FarTarget(Pose3(Vec3(p.translation.x, p.translation.y, p.translation.z), Quat(p.rotation.x, p.rotation.y, p.rotation.z, p.rotation.w)),
                emptyList(), RectM(-size.width / 2, -size.height / 2, size.width / 2, size.height / 2))
        }.getOrNull()
        return FarPointer.hitTest(ray, listOfNotNull(main) + others) != null
    }

    /** Device tracking on (other settings kept). `Config.copy` is restricted API in xr-runtime 1.0.0, as in the library. */
    @SuppressLint("RestrictedApi")
    private fun enableDeviceTracking(s: Session): Boolean = runCatching {
        val config = s.config
        config.deviceTracking != DeviceTrackingMode.DISABLED ||
            s.configure(config.copy(deviceTracking = DeviceTrackingMode.LAST_KNOWN)) is SessionConfigureSuccess
    }.onFailure { Log.w(ArCoreHandSource.TAG, "device tracking configure failed", it) }.getOrDefault(false)

    companion object {
        /** The Android XR spatial API (`PackageManager.FEATURE_XR_API_SPATIAL`). */
        const val FEATURE_XR_SPATIAL = "android.software.xr.api.spatial"
        const val PERMISSION_HANDS = "android.permission.HAND_TRACKING"
        const val PERMISSION_HEAD = "android.permission.HEAD_TRACKING"
        const val PERMISSION_SCENE = "android.permission.SCENE_UNDERSTANDING_COARSE"

        /** The permissions Device mode asks for: hands, head pose, and planes and anchors. */
        val PERMISSIONS = arrayOf(PERMISSION_HANDS, PERMISSION_HEAD, PERMISSION_SCENE)

        fun granted(context: Context, permission: String): Boolean =
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}
