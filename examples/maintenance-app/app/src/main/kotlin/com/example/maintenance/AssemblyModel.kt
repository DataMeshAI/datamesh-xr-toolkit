// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.example.maintenance

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.xr.runtime.Session
import androidx.xr.runtime.math.Pose
import androidx.xr.scenecore.GltfModel
import androidx.xr.scenecore.GltfModelEntity
import androidx.xr.scenecore.scene
import com.datamesh.xr.toolkit.input.HandSource
import com.datamesh.xr.toolkit.input.HeadPose
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationTransform
import com.datamesh.xr.toolkit.solvers.manipulation.ModelBounds
import com.datamesh.xr.toolkit.solvers.manipulation.SystemRayInput
import com.datamesh.xr.toolkit.solvers.manipulation.interactableComponent
import com.datamesh.xr.toolkit.solvers.manipulation.applyManipulation
import com.datamesh.xr.toolkit.solvers.manipulation.modelBounds
import java.nio.file.Paths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

/** The assembly the procedure is about, under `src/main/assets`: a CC0 bench vice (frame, clamp, bar and dial). */
const val AssemblyAsset: String = "models/bench_vice.glb"

/** Whether the assembly is in the room. */
enum class ModelStatus { UNSUPPORTED, LOADING, SHOWN, FAILED }

/**
 * The bench vice ([AssemblyAsset]) as a glTF entity beside the main panel, which the wearer grabs, moves and scales
 * with two hands ([AssemblyManipulation] on [hands]). Needs the [xr] session: elsewhere (a phone, Robolectric) it
 * returns [ModelStatus.UNSUPPORTED] and does nothing.
 *
 * It loads once the app is in Full Space (entering it restarts the renderer, which cancels a load: it is retried),
 * at [ModelSizeM] across its largest side, centred on its bounds (its origin is at its base). Until the wearer moves
 * it, it follows the main panel, which is resized and can be moved by the system.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Composable
fun rememberAssemblyModel(xr: AppXr, hands: HandSource, withinReach: Boolean = false): ModelStatus {
    var status by remember { mutableStateOf(if (xr.supported) ModelStatus.LOADING else ModelStatus.UNSUPPORTED) }
    val currentHands by rememberUpdatedState(hands)
    val session = xr.session
    LaunchedEffect(session) {
        if (session == null) return@LaunchedEffect
        snapshotFlow { xr.fullSpace }.first { it }
        val scene = session.scene
        var model: GltfModel? = null
        var entity: GltfModelEntity? = null
        try {
            model = loadModel(session)
            val e = GltfModelEntity.create(session, model, Pose.Identity, scene.activitySpace).also { entity = it }
            val bounds = e.modelBounds()
            val scale = scaleFor(bounds)
            Log.i(XrLogTag, "model loaded: ${bounds.halfExtents * 2f} m, drawn at ${scale}x")
            // Manual fix (not from the agent): with real hands the vice must be within arm's reach (the toolkit's
            // sample puts its model 0.6 m from the eye), not beside the main panel about 2 m away. The eye is taken once.
            var head: Vec3? = null
            fun start() = ManipulationTransform(
                modelPose(xr, bounds.halfExtents * scale).let { if (withinReach) withinReach(it, head) else it }, scale)
            val vice = AssemblyManipulation(bounds.halfExtents, start(), realHands = withinReach)
            if (withinReach) {
                // Upgraded to toolkit 0.10.1 by hand (not from the agent): the system's cursor stops at the vice and
                // grabs it from afar, so there is one pointer, not the system's and the toolkit's.
                val ray = SystemRayInput()
                e.addComponent(ray.interactableComponent(session))
                vice.systemRay = ray
            }
            Log.i(XrLogTag, "model placed at ${vice.transform.pose.position}")
            var shown: ManipulationTransform? = null
            fun show() {
                val t = vice.transform
                if (t != shown) { e.applyManipulation(t, bounds); shown = t }
            }
            show()
            status = ModelStatus.SHOWN
            coroutineScope {
                // Follow the main panel until the wearer takes the model (also when no hand frames come).
                launch {
                    while (true) {
                        if (vice.place(start())) Log.i(XrLogTag, "model placed at ${vice.transform.pose.position}")
                        show()
                        delay(250)
                    }
                }
                snapshotFlow { currentHands }.flatMapLatest { it.frames }.collect { frame ->
                    if (head == null) head = frame.head?.position   // once: a vice that follows the head is hard to grab
                    vice.update(frame); show()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(XrLogTag, "could not show $AssemblyAsset", e)
            status = ModelStatus.FAILED
        } finally {
            entity?.let(::disposeEntity)
            model?.close()
        }
    }
    return if (xr.failed) ModelStatus.FAILED else status
}

/** The model's largest side as drawn at the start, in metres. */
const val ModelSizeM: Float = 0.35f

private const val LoadAttempts = 5

/** The uniform scale that draws a model of [bounds] at [ModelSizeM]. */
fun scaleFor(bounds: ModelBounds): Float {
    val h = bounds.halfExtents
    val largest = 2f * maxOf(h.x, h.y, h.z)
    return if (largest > 0f) ModelSizeM / largest else 1f
}

/**
 * The centre of a model of [halfDrawn] beside the main panel as it is drawn now, kept inside where the system first
 * put the panel ([SceneLayout.modelPose]); before that is known, ahead of the usual eye.
 */
private fun modelPose(xr: AppXr, halfDrawn: Vec3): Pose3 {
    val home = xr.home
    val now = xr.mainPanel()
    if (home != null && now != null) return SceneLayout.modelPose(home, now, halfDrawn)
    val eye = (home ?: now)?.let { SceneLayout.eye(it) } ?: HeadPose.DEFAULT
    return SceneLayout.modelPoseAhead(eye, halfDrawn)
}

/** How far from the eye the vice starts when real hands should reach it, metres (the toolkit sample's distance). */
const val ReachM: Float = 0.6f

/** [pose] moved toward [eye] along the line between them until it is at most [ReachM] away. Unchanged without an eye. */
fun withinReach(pose: Pose3, eye: Vec3?): Pose3 {
    if (eye == null || pose.position.distanceTo(eye) <= ReachM) return pose
    return Pose3(eye + (pose.position - eye).normalized() * ReachM, pose.rotation)
}

/** [GltfModel.create], retried when the renderer restart on entering Full Space cancels it. */
private suspend fun loadModel(session: Session): GltfModel {
    var attempt = 0
    while (true) {
        try {
            return GltfModel.create(session, Paths.get(AssemblyAsset))
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive() // our own cancellation: stop
            if (++attempt >= LoadAttempts) throw IllegalStateException("model load cancelled $attempt times", e)
            Log.i(XrLogTag, "model load cancelled by a renderer restart; retrying")
            delay(500)
        }
    }
}
