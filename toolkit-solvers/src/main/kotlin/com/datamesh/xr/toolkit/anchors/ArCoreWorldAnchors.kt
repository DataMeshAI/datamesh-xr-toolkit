// Copyright 2026 DataMesh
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
import androidx.xr.scenecore.AnchorSpace
import androidx.xr.scenecore.Space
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
 * Rendering on the anchor: [anchorSpace] gives the SceneCore `AnchorSpace` of an anchor made here. Parent a panel or
 * a 3D entity to it and SceneCore keeps it on the anchor, so the app does not set its pose every frame from
 * [com.datamesh.xr.toolkit.solvers.WorldLock]. [arCoreAnchor] gives the ARCore anchor itself, for APIs that take one
 * (for example Compose for XR's anchor follow target). The toolkit still decides *where* (hit tests,
 * [com.datamesh.xr.toolkit.solvers.TapToPlace]); Jetpack XR anchors and renders. See docs/placement.md.
 *
 * @param session the Jetpack XR session.
 * @param scope collects each anchor's state while it lives (for example `lifecycleScope`).
 */
public class ArCoreWorldAnchors(private val session: Session, private val scope: CoroutineScope) : WorldAnchors {
    // For the log line on each create and release: anchors not yet released, and spaces left behind empty.
    private var liveAnchors = 0
    private var emptySpaces = 0

    override fun create(pose: Pose3): WorldAnchor? {
        val result = runCatching { Anchor.create(session, toPerception(pose)) }
            .onFailure { Log.w(TAG, "anchor create failed", it) }.getOrNull()
        val anchor = (result as? AnchorCreateSuccess)?.anchor
        if (anchor == null) { Log.i(TAG, "no anchor: $result"); return null }
        liveAnchors++
        Log.i(TAG, "anchor created; live anchors $liveAnchors, empty anchor spaces $emptySpaces")
        return ArCoreAnchor(anchor)
    }

    /**
     * The ARCore for Jetpack XR anchor behind [anchor], or null when [anchor] was not made by this instance or has been
     * released. Do not detach it yourself: [WorldAnchor.release] does.
     */
    public fun arCoreAnchor(anchor: WorldAnchor): Anchor? =
        (anchor as? ArCoreAnchor)?.takeIf { it.owner === this && !it.released }?.anchor

    /**
     * A SceneCore `AnchorSpace` on [anchor] (made on the first call, the same one after), or null when [anchor] was not
     * made by this instance, has been released, or SceneCore refused. Parent content to it (`entity.parent = space`)
     * with a local pose: identity puts the content exactly at the anchor's pose (the pose given to [create], for
     * example the tap-to-place preview).
     *
     * When the anchor is released ([WorldAnchor.release], or [com.datamesh.xr.toolkit.solvers.TapToPlace] replacing or
     * clearing it), the content still parented to the space is moved to ActivitySpace where it is, and the space is
     * left empty. The ARCore anchor itself is detached, so the runtime stops tracking it; the empty `AnchorSpace`
     * entity stays until the session ends, because SceneCore 1.0 gives apps no way to remove a space (`Entity.dispose`
     * is restricted to SceneCore, a space's parent cannot be changed, and an `AnchorSpace` cannot be moved to another
     * anchor). It is a small object per placement; each create and release logs the counts (tag [TAG]). Re-parent the
     * content to the next anchor's space, or hide it.
     */
    public fun anchorSpace(anchor: WorldAnchor): AnchorSpace? {
        val a = (anchor as? ArCoreAnchor)?.takeIf { it.owner === this && !it.released } ?: return null
        a.space?.let { return it }
        return runCatching { AnchorSpace.create(session, a.anchor) }
            .onFailure { Log.w(TAG, "anchor space create failed", it) }.getOrNull()
            ?.also { a.space = it }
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

    private inner class ArCoreAnchor(val anchor: Anchor) : WorldAnchor {
        val owner: ArCoreWorldAnchors get() = this@ArCoreWorldAnchors
        var space: AnchorSpace? = null
        var released = false
            private set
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
            if (released) return
            released = true
            job.cancel()
            flow.value = flow.value.copy(tracking = AnchorTracking.STOPPED)
            space?.let { emptySpace(it); emptySpaces++ }
            space = null
            runCatching { anchor.detach() }.onFailure { Log.w(TAG, "anchor detach failed", it) }
            liveAnchors--
            Log.i(TAG, "anchor released and detached; live anchors $liveAnchors, empty anchor spaces $emptySpaces")
        }
    }

    /** Moves the space's children to ActivitySpace where they are, so they outlive the released anchor. */
    private fun emptySpace(space: AnchorSpace) = runCatching {
        val activity = session.scene.activitySpace
        space.children.toList().forEach { child ->
            val at = child.getPose(Space.ACTIVITY)
            child.parent = activity
            child.setPose(at, Space.ACTIVITY)
        }
    }.onFailure { Log.w(TAG, "anchor space children not moved", it) }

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
