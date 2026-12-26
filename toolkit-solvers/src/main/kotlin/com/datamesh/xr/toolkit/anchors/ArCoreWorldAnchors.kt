// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.anchors

import android.annotation.SuppressLint
import android.util.Log
import androidx.xr.arcore.Anchor
import androidx.xr.arcore.AnchorCreateSuccess
import androidx.xr.arcore.Plane
import androidx.xr.arcore.TrackingState
import androidx.xr.arcore.hitTest
import androidx.xr.runtime.PlaneTrackingMode
import androidx.xr.runtime.Session
import androidx.xr.runtime.SessionConfigureSuccess
import androidx.xr.runtime.math.Pose
import androidx.xr.runtime.math.Quaternion
import androidx.xr.runtime.math.Ray
import androidx.xr.runtime.math.Vector3
import androidx.xr.scenecore.scene
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Ray3
import com.datamesh.xr.toolkit.math.Vec3
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * [WorldAnchors] on ARCore for Jetpack XR 1.0 (`androidx.xr.arcore.Anchor`, `androidx.xr.arcore.hitTest`). A thin
 * adapter: it converts between ActivitySpace (what the toolkit uses) and perception space (what ARCore uses) and maps
 * the types; the logic lives in the pure classes ([com.datamesh.xr.toolkit.solvers.WorldLock],
 * [com.datamesh.xr.toolkit.solvers.TapToPlace]).
 *
 * Each anchor's state is converted when ARCore reports a change, collected in [scope] until the anchor is released.
 * Hit tests only see planes, so turn plane tracking on first ([enablePlaneTracking], or your own session
 * configuration). Call from the main thread.
 *
 * @param session the Jetpack XR session.
 * @param scope collects each anchor's state while it lives (for example `lifecycleScope`).
 */
public class ArCoreWorldAnchors(private val session: Session, private val scope: CoroutineScope) : WorldAnchors {

    override fun create(pose: Pose3): WorldAnchor? {
        val result = runCatching { Anchor.create(session, toPerception(pose)) }
            .onFailure { Log.w(TAG, "anchor create failed", it) }.getOrNull()
        val anchor = (result as? AnchorCreateSuccess)?.anchor
        if (anchor == null) { Log.i(TAG, "no anchor: $result"); return null }
        return ArCoreAnchor(anchor)
    }

    override fun hitTest(ray: Ray3): SurfaceHit? {
        val origin = toPerception(ray.origin)
        val dir = toPerception(ray.origin + ray.direction) - origin
        val hits = runCatching { hitTest(session, Ray(vector(origin), vector(dir))) }
            .onFailure { Log.w(TAG, "hit test failed", it) }.getOrDefault(emptyList())
        val hit = hits.filter { val t = it.trackable; t is Plane && t.state.value.trackingState == TrackingState.TRACKING }
            .minByOrNull { it.distance } ?: return null
        val pose = toActivity(hit.hitPose)
        // ARCore hit poses on planes have +Y along the plane normal.
        return SurfaceHit(pose.position, pose.up, pose.position.distanceTo(ray.origin))
    }

    /**
     * Turns plane tracking on (other settings kept) so [hitTest] finds surfaces. Returns whether it is on. Lint reports
     * `Config.copy` as restricted API in xr-runtime 1.0.0, as `ArCoreHandSource` notes, so the check is suppressed here.
     */
    @SuppressLint("RestrictedApi")
    public fun enablePlaneTracking(): Boolean = runCatching {
        val config = session.config
        config.planeTracking == PlaneTrackingMode.HORIZONTAL_AND_VERTICAL ||
            session.configure(config.copy(planeTracking = PlaneTrackingMode.HORIZONTAL_AND_VERTICAL)) is SessionConfigureSuccess
    }.onFailure { Log.w(TAG, "plane tracking configure failed", it) }.getOrDefault(false)

    private inner class ArCoreAnchor(private val anchor: Anchor) : WorldAnchor {
        private val flow = MutableStateFlow(convert(anchor.state.value))
        override val state: StateFlow<AnchorState> = flow.asStateFlow()
        private val job: Job = scope.launch { anchor.state.collect { flow.value = convert(it) } }

        private fun convert(s: Anchor.State): AnchorState {
            val tracking = when {
                s.trackingState == TrackingState.TRACKING -> AnchorTracking.TRACKING
                s.trackingState == TrackingState.PAUSED -> AnchorTracking.PAUSED
                else -> AnchorTracking.STOPPED
            }
            return AnchorState(tracking, toActivity(s.pose))
        }

        override fun release() {
            if (!job.isActive && flow.value.tracking == AnchorTracking.STOPPED) return
            job.cancel()
            flow.value = flow.value.copy(tracking = AnchorTracking.STOPPED)
            runCatching { anchor.detach() }.onFailure { Log.w(TAG, "anchor detach failed", it) }
        }
    }

    private fun toActivity(pose: Pose): Pose3 {
        val scene = session.scene
        val p = scene.perceptionSpace.transformPoseTo(pose, scene.activitySpace)
        return Pose3(Vec3(p.translation.x, p.translation.y, p.translation.z), Quat(p.rotation.x, p.rotation.y, p.rotation.z, p.rotation.w))
    }

    private fun toPerception(pose: Pose3): Pose {
        val scene = session.scene
        val r = pose.rotation
        return scene.activitySpace.transformPoseTo(Pose(vector(pose.position), Quaternion(r.x, r.y, r.z, r.w)), scene.perceptionSpace)
    }

    private fun toPerception(point: Vec3): Vec3 = toPerception(Pose3(point)).translation.let { Vec3(it.x, it.y, it.z) }

    private fun vector(v: Vec3) = Vector3(v.x, v.y, v.z)

    /** Constants. */
    public companion object {
        /** The logcat tag. */
        public const val TAG: String = "XrToolkitAnchors"
    }
}
