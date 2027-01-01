// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import android.annotation.SuppressLint
import android.util.Log
import androidx.xr.arcore.ArDevice
import androidx.xr.arcore.Hand
import androidx.xr.arcore.HandJointType
import androidx.xr.arcore.TrackingState
import androidx.xr.runtime.Config
import androidx.xr.runtime.DeviceTrackingMode
import androidx.xr.runtime.HandTrackingMode
import androidx.xr.runtime.Session
import androidx.xr.runtime.SessionConfigureSuccess
import androidx.xr.runtime.math.Pose
import androidx.xr.scenecore.scene
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Hands from ARCore for Jetpack XR (`androidx.xr.arcore.Hand`, Jetpack XR 1.0.0) on a device.
 *
 * [start] checks the hand-tracking permission ([hasPermission]; your app requests it), turns hand tracking on in the
 * session configuration (keeping every other setting, such as device tracking for head follow), then samples both
 * hands and the head every [tickMs] into [frames], converted from perception space to ActivitySpace. It samples rather
 * than waiting for changes so [HandsFrame.timeMs] keeps moving while the hands are still (time-based recognizers such
 * as the palm-up dwell and grace depend on it). [stop] ends sampling and turns hand tracking off again (other settings
 * kept); the last frame stays, with both hands untracked. Call both from the main thread.
 *
 * The head pose ([HandsFrame.head]) needs device tracking, which this class does not turn on: without it the head is
 * null, and anything relative to the head (the palm-up hand menu, solvers that follow the head) does nothing. Call
 * [enableDeviceTracking] once with the session, before or after [start]. While device tracking is lost the last head
 * pose is kept and [headTracked] is false ([HeadTrackingSource]).
 *
 * Logs under [TAG] at most once a second: availability, which hands are tracked, each palm's position and its
 * palm-to-eye angle (useful for checking the joint-axis contract on a new device).
 *
 * @param session the Jetpack XR session.
 * @param hasPermission whether the hand-tracking permission is granted.
 * @param tickMs the sampling period in milliseconds.
 * @param clock milliseconds, monotonic (`SystemClock.uptimeMillis` by default).
 */
public class ArCoreHandSource(
    private val session: Session,
    private val hasPermission: () -> Boolean,
    private val tickMs: Long = 16L,
    private val clock: () -> Long = { android.os.SystemClock.uptimeMillis() },
) : HandSource, HeadTrackingSource {
    private val _frames = MutableStateFlow(HandsFrame.EMPTY)
    private val _availability = MutableStateFlow(HandAvailability.OFF)
    override val frames: StateFlow<HandsFrame> = _frames.asStateFlow()
    override val availability: StateFlow<HandAvailability> = _availability.asStateFlow()
    private val _headTracked = MutableStateFlow(false)
    override val headTracked: StateFlow<Boolean> = _headTracked.asStateFlow()

    private var job: Job? = null
    private var enabledHandTracking = false

    override fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        _availability.value = HandAvailability.STARTING
        job = scope.launch {
            if (!hasPermission()) { set(HandAvailability.NO_PERMISSION); return@launch }
            val configured = runCatching {
                val config = session.config
                config.handTracking == HandTrackingMode.BOTH ||
                    session.configure(withHandTracking(config, HandTrackingMode.BOTH)) is SessionConfigureSuccess
            }.onFailure { Log.w(TAG, "session configure failed", it) }
            if (configured.exceptionOrNull() is SecurityException) { set(HandAvailability.NO_PERMISSION); return@launch }
            if (configured.getOrDefault(false) != true) { set(HandAvailability.UNSUPPORTED); return@launch }
            enabledHandTracking = true
            val left = runCatching { Hand.left(session) }.onFailure { Log.w(TAG, "no left hand", it) }.getOrNull()
            val right = runCatching { Hand.right(session) }.onFailure { Log.w(TAG, "no right hand", it) }.getOrNull()
            if (left == null && right == null) { set(HandAvailability.UNSUPPORTED); return@launch }
            val device = runCatching { ArDevice.getInstance(session) }.onFailure { Log.w(TAG, "no ArDevice: no head pose", it) }.getOrNull()
            set(HandAvailability.RUNNING)
            sample(left, right, device)
        }
    }

    override fun stop() {
        job?.cancel(); job = null
        if (enabledHandTracking) {
            enabledHandTracking = false
            runCatching { session.configure(withHandTracking(session.config, HandTrackingMode.DISABLED)) }
                .onFailure { Log.w(TAG, "could not turn hand tracking off", it) }
        }
        val f = _frames.value
        _frames.value = f.copy(left = f.left?.copy(tracked = false), right = f.right?.copy(tracked = false), timeMs = clock())
        set(HandAvailability.OFF)
    }

    /**
     * [config] with hand tracking set to [mode] and every other setting kept: the `Config.copy(handTracking = ...)`
     * call Jetpack XR documents for changing one setting. Lint reports it as restricted API in xr-runtime 1.0.0, so
     * the check is suppressed for this call only.
     */
    @SuppressLint("RestrictedApi")
    private fun withHandTracking(config: Config, mode: HandTrackingMode): Config = config.copy(handTracking = mode)

    private fun set(a: HandAvailability) { _availability.value = a; Log.i(TAG, "availability=$a") }

    private suspend fun CoroutineScope.sample(left: Hand?, right: Hand?, device: ArDevice?) {
        // Convert only when the runtime hands over a new state; re-stamp the time every tick.
        var lastL: Hand.State? = null; var lastR: Hand.State? = null; var lastD: ArDevice.State? = null
        var frameL: HandFrame? = null; var frameR: HandFrame? = null; var head: Pose3? = null
        var lastLog = 0L
        while (isActive) {
            val l = left?.state?.value; val r = right?.state?.value; val d = device?.state?.value
            if (l !== lastL) { lastL = l; frameL = l?.let { hand(HandSide.LEFT, it) } }
            if (r !== lastR) { lastR = r; frameR = r?.let { hand(HandSide.RIGHT, it) } }
            if (d !== lastD) {
                lastD = d
                // While tracking is lost the last pose is kept, marked as not tracked: it may be stale.
                val tracked = d != null && d.trackingState == TrackingState.TRACKING
                if (tracked) head = toActivity(d!!.devicePose)
                _headTracked.value = tracked
            }
            val frame = HandsFrame(frameL, frameR, head, clock())
            _frames.value = frame
            if (frame.timeMs - lastLog >= 1_000) { lastLog = frame.timeMs; log(frame) }
            delay(tickMs)
        }
    }

    private fun hand(side: HandSide, state: Hand.State): HandFrame {
        val tracked = state.trackingState == TrackingState.TRACKING
        if (!tracked) return HandFrame(side, false, emptyMap())
        val joints = HashMap<HandJoint, Pose3>(32)
        for ((type, pose) in state.handJoints) joints[jointOf(type)] = toActivity(pose)
        return HandFrame(side, joints.isNotEmpty(), joints)
    }

    private fun toActivity(pose: Pose): Pose3 {
        val scene = session.scene
        val p = scene.perceptionSpace.transformPoseTo(pose, scene.activitySpace)
        return Pose3(Vec3(p.translation.x, p.translation.y, p.translation.z), Quat(p.rotation.x, p.rotation.y, p.rotation.z, p.rotation.w))
    }

    private fun log(f: HandsFrame) {
        fun palm(h: HandFrame?): String {
            val palm = h?.takeIf { it.tracked }?.get(HandJoint.PALM) ?: return "-"
            val p = palm.position
            val angle = f.head?.let { "%.0f°".format(PalmUpRecognizer.palmFacingAngleDeg(palm, HeadPose.eye(it))) } ?: "no head"
            return "(%.3f, %.3f, %.3f) facing %s".format(p.x, p.y, p.z, angle)
        }
        Log.i(TAG, "availability=${_availability.value} left=${f.left?.tracked == true} right=${f.right?.tracked == true} " +
            "head=${if (f.head == null) "none" else if (_headTracked.value) "tracked" else "stale"} palmL=${palm(f.left)} palmR=${palm(f.right)}")
    }

    /** Constants. */
    public companion object {
        /** The logcat tag. */
        public const val TAG: String = "XrToolkitHands"

        /**
         * Turns on device tracking ([DeviceTrackingMode.LAST_KNOWN]) in [session]'s configuration, keeping every other
         * setting, so that [HandsFrame.head] has the head pose. Returns whether it is on (also when it already was);
         * false, logged, when the session refuses or throws. Call it from the main thread, once per session.
         */
        public fun enableDeviceTracking(session: Session): Boolean = runCatching {
            val config = session.config
            config.deviceTracking != DeviceTrackingMode.DISABLED ||
                session.configure(withDeviceTracking(config)) is SessionConfigureSuccess
        }.onFailure { Log.w(TAG, "device tracking configure failed", it) }.getOrDefault(false)

        /** [config] with device tracking on and every other setting kept (restricted API, as for hand tracking). */
        @SuppressLint("RestrictedApi")
        private fun withDeviceTracking(config: Config): Config = config.copy(deviceTracking = DeviceTrackingMode.LAST_KNOWN)
        private val joints = HandJoint.entries.associateBy { it.name }
        private fun jointOf(type: HandJointType): HandJoint = joints.getValue(type.name)
    }
}
