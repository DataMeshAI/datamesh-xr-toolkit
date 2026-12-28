// Copyright 2026 DataMesh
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
import androidx.xr.runtime.math.FloatSize2d
import androidx.xr.runtime.math.Pose
import androidx.xr.scenecore.Entity
import androidx.xr.scenecore.GltfModel
import androidx.xr.scenecore.Space
import androidx.xr.scenecore.SpatialCapability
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
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.debounce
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
 * palm up, the hand ray and the near menu), plane tracking and [ArCoreWorldAnchors] (for tap to place), and the 3D
 * [model] the manipulation, placement and solver pages show. Kept above the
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

    /**
     * Whether the app can show 3D content (SceneCore's `SPATIAL_3D_CONTENT`): only in Full Space. In Home Space no
     * entity but the main panel is drawn, so Device mode asks for Full Space again whenever it is lost.
     */
    var fullSpace by mutableStateOf(true)
        private set

    /** The sample's 3D model ([SampleModel]), once loaded: shared by the pages that show it. */
    var model by mutableStateOf<GltfModel?>(null)
        private set

    /** The anchors and hit tests, once there is a session. */
    var anchors: ArCoreWorldAnchors? = null
        private set

    private var source: ArCoreHandSource? = null
    private var modelJob: Job? = null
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
        requestFullSpace(s)
        if (capabilities == null) {
            capabilities = java.util.function.Consumer<Set<SpatialCapability>> { caps ->
                fullSpace = SpatialCapability.SPATIAL_3D_CONTENT in caps
                Log.i(ArCoreHandSource.TAG, "spatial capabilities: $caps")
                if (fullSpace) sizeMainPanel(s)
                // Back in Home Space (the system, or a restart, put the app there) while Device mode runs: ask again.
                if (!fullSpace && jobs.isNotEmpty()) requestFullSpace(s)
            }.also { runCatching { s.scene.addSpatialCapabilitiesChangedListener(it) } }
        }
        fullSpace = runCatching { SpatialCapability.SPATIAL_3D_CONTENT in s.scene.spatialCapabilities }.getOrDefault(true)
        sizeMainPanel(s)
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
        jobs = jobs + fitJob()
        // After Full Space is asked for: entering it restarts the renderer, which cancels models still loading.
        if (model == null && modelJob?.isActive != true) modelJob = activity.lifecycleScope.launch { model = SampleModel.load(s) }
        Log.i(ArCoreHandSource.TAG, "device mode: head=$head planes=$planes")
    }

    private var capabilities: java.util.function.Consumer<Set<SpatialCapability>>? = null

    private fun requestFullSpace(s: Session) =
        runCatching { s.scene.requestFullSpace() }.onFailure { Log.w(ArCoreHandSource.TAG, "full space refused", it) }

    /** Asks for Full Space again if Device mode runs and the app is not in it (call when the activity resumes). */
    fun resume() {
        val s = session ?: return
        if (jobs.isNotEmpty() && runCatching { SpatialCapability.SPATIAL_3D_CONTENT !in s.scene.spatialCapabilities }.getOrDefault(false)) requestFullSpace(s)
    }

    /** Stops the hands (hand tracking costs power). Head and plane tracking stay as configured. */
    fun stop() {
        jobs.forEach { it.cancel() }; jobs = emptyList()
        session?.let { restoreMainPanel(it) }
        source?.stop()
        hands = HandAvailability.OFF
    }

    /** Whether a hand was tracked within the last [withinMs]. */
    fun handSeen(nowMs: Long, withinMs: Long = 500L): Boolean = lastHandMs != 0L && nowMs - lastHandMs <= withinMs

    /** The one-line status, as a string resource. */
    @StringRes
    fun status(nowMs: Long): Int = when {
        session == null -> R.string.device_status_no_session
        !fullSpace -> R.string.device_status_home_space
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
        Log.i(ArCoreHandSource.TAG, "perception origin in ActivitySpace: $origin; raw head (perception): $raw".replace('\n', ' '))
        Log.i(ArCoreHandSource.TAG, "main panel: ${mainPanel()}, ${scene.mainPanelEntity.sizeInPixels.let { "${it.width} x ${it.height} px" }}")
    }.onFailure { Log.w(ArCoreHandSource.TAG, "spaces not logged", it) }

    /** An empty entity at the main panel's centre, a child of it: it reads where the main panel really is ([mainPanel]). */
    private var probe: Entity? = null
    private var loggedMain: MainPanel? = null

    /**
     * The main panel's pose (ActivitySpace) and size as drawn, or null without a session. Secondary panels go beside it
     * ([SidePanels]).
     *
     * Read through [probe], a child of the main panel: in Full Space the system can draw the main panel scaled up in
     * ActivitySpace (about 1.75 times on the Android XR emulator) while the panel's own `getPose(ACTIVITY)`,
     * `getScale(ACTIVITY)` and `size` report it unscaled. A child's pose and scale in ActivitySpace include that
     * scale, so the probe gives the panel's real centre and its size as the wearer sees it.
     */
    fun mainPanel(): MainPanel? = runCatching {
        val s = session ?: return@runCatching null
        val e = s.scene.mainPanelEntity
        val at = probe ?: Entity.create(s, "main-panel-probe", Pose.Identity, e).also { probe = it }
        val p = at.getPose(Space.ACTIVITY)
        val k = at.getScale(Space.ACTIVITY)
        val size = e.size
        MainPanel(Pose3(Vec3(p.translation.x, p.translation.y, p.translation.z), Quat(p.rotation.x, p.rotation.y, p.rotation.z, p.rotation.w)),
            size.width * k, size.height * k).also { m ->
            // Logged when it changes, to check the side slots against the main panel on a new device.
            if (m.movedFrom(loggedMain)) { loggedMain = m; Log.i(ArCoreHandSource.TAG, "main panel as drawn: $m (scale $k), head ${frame.head?.position}") }
        }
    }.onFailure { Log.w(ArCoreHandSource.TAG, "main panel not read", it) }.getOrNull()

    /**
     * Makes the main panel at least [MainPanelWidthM] x [MainPanelHeightM] (as SceneCore reports it, before the system's
     * Full Space scale). An XREAL Aura opens it at 0.53 m x 0.33 m, drawn about 0.95 m wide at 1.75 m (some 31
     * degrees); this makes it about 1.5 m wide there (some 46 degrees, inside the glasses' view). SceneCore keeps the
     * pixel density, so the window grows in dp, and [xrContentScale] spends the room on larger text and targets. A
     * panel that is already larger (the emulator's 1.28 m) is left alone.
     */
    private fun sizeMainPanel(s: Session) = runCatching {
        // Once per process: a resize that changes the window's shape restarts the activity, and the next one would
        // otherwise undo the fit (fitMainPanel) that caused it, and so on without end. Only in Full Space: in Home
        // Space the size does not take, so it is tried again when Full Space comes (start's capabilities listener).
        if (mainPanelSized || !fullSpace) return@runCatching
        mainPanelSized = true
        val e = s.scene.mainPanelEntity
        if (e.size.width < MainPanelWidthM) e.size = FloatSize2d(MainPanelWidthM, MainPanelHeightM)
    }.onFailure { Log.w(ArCoreHandSource.TAG, "main panel not resized", it) }

    /**
     * The panels the shown tab puts in the column right of the main panel (width, height, metres as placed in the
     * slot), set through [SideColumn]; empty for a tab without any. The main panel is fitted to them ([fitMainPanel]).
     */
    var sideColumn by mutableStateOf<List<Pair<Float, Float>>>(emptyList())

    /** The main panel's own pose and size before any fitting, to fit from and to go back to. */
    private var home: Pair<Pose, FloatSize2d>? = null

    /** Fits the main panel whenever the tab's column changes and then stays put for a moment (tab changes pass by 0). */
    @OptIn(FlowPreview::class)
    private fun fitJob(): Job = activity.lifecycleScope.launch {
        snapshotFlow { sideColumn }.debounce(300).collect { fitMainPanel(it) }
    }

    /**
     * Makes the main panel narrower and turns it about the eye so that it and the tab's [column] of side panels fit in
     * [SidePanels.ViewBudgetDeg] (see [SidePanels.fit]); with no column, puts it back as it was. The secondary panels
     * follow the main panel, as when the system moves it.
     */
    fun fitMainPanel(column: List<Pair<Float, Float>>) = runCatching {
        val s = session ?: return@runCatching
        val e = s.scene.mainPanelEntity
        val drawn = mainPanel() ?: return@runCatching
        // The system draws the main panel k times the size it reports (see mainPanel).
        val k = if (e.size.width > 0f) drawn.widthM / e.size.width else 1f
        // Copied: the size SceneCore hands back may follow later changes.
        val (pose, size) = home ?: (e.getPose() to e.size.let { FloatSize2d(it.width, it.height) }).also { home = it }
        if (column.isEmpty()) { restoreMainPanel(s); return@runCatching }
        val from = MainPanel(Pose3(Vec3(pose.translation.x, pose.translation.y, pose.translation.z),
            Quat(pose.rotation.x, pose.rotation.y, pose.rotation.z, pose.rotation.w)), size.width * k, size.height * k)
        val fitted = SidePanels.fit(from, SidePanels.eye(from, frame.head?.position), column)
        e.size = FloatSize2d(landscapeWidth(fitted.widthM / k, size.height), size.height)
        e.setPose(fitted.pose.toRuntime())
        Log.i(ArCoreHandSource.TAG, "main panel fitted to a ${column.size}-panel column: ${fitted.widthM} m wide as drawn (scale $k), at ${fitted.pose.position}")
    }.onFailure { Log.w(ArCoreHandSource.TAG, "main panel not fitted", it) }

    /** Puts the main panel back to its pose and size before fitting. */
    private fun restoreMainPanel(s: Session) = runCatching {
        val (pose, size) = home ?: return@runCatching
        val e = s.scene.mainPanelEntity
        e.size = size
        e.setPose(pose)
    }.onFailure { Log.w(ArCoreHandSource.TAG, "main panel not restored", it) }

    /** Whether the ray from a hand (or the gaze) meets the main panel or [others]: a pinch there belongs to the system's input. */
    fun rayOnSystemPanel(ray: Ray3, others: List<FarTarget>): Boolean {
        val main = mainPanel()?.let { m ->
            FarTarget(m.pose, emptyList(), RectM(-m.widthM / 2, -m.heightM / 2, m.widthM / 2, m.heightM / 2))
        }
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
        /** A landscape window's least width for its [heightM]: the main panel is never fitted narrower than this. */
        const val MinAspect = 1.15f

        /**
         * [widthM], or more so that a main panel [heightM] tall stays landscape (at least [MinAspect] times as wide as
         * tall). A window that turns square or portrait is a configuration change: on the emulator it restarts the
         * activity, and on an XREAL Aura it crashed in the system's layout (a null child in DecorView.onMeasure).
         */
        fun landscapeWidth(widthM: Float, heightM: Float): Float = widthM.coerceAtLeast(heightM * MinAspect)

        /** Whether [sizeMainPanel] has run in this process. */
        private var mainPanelSized = false

        /** The least main panel size in Device mode, metres as SceneCore reports it: landscape, 16:10. */
        const val MainPanelWidthM = 0.85f
        const val MainPanelHeightM = 0.53f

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
