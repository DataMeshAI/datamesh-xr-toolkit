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
import androidx.xr.runtime.Session
import androidx.xr.runtime.math.Pose
import androidx.xr.scenecore.GltfModel
import androidx.xr.scenecore.GltfModelEntity
import androidx.xr.scenecore.scene
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.manipulation.ModelBounds
import com.datamesh.xr.toolkit.solvers.manipulation.SystemRayInput
import com.datamesh.xr.toolkit.solvers.manipulation.applyManipulation
import com.datamesh.xr.toolkit.solvers.manipulation.interactableComponent
import com.datamesh.xr.toolkit.solvers.manipulation.modelBounds
import java.nio.file.Paths
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withTimeoutOrNull

/** Where the 3D model is. */
enum class ModelStatus { NO_XR, LOADING, SHOWN, FAILED }

/** The mechanical assembly: a bench vice (CC0), its asset path and where it goes. */
object Assembly {
    /** The model in the app's assets. */
    const val Asset = "models/bench_vice.glb"

    /**
     * The vice's box in model space (the origin is at the bottom of the base), as the toolkit's sample gives it for
     * its bench vice. The app uses the box SceneCore reports for the loaded model; this one is for tests, and in case
     * SceneCore cannot report one.
     */
    val Bounds: ModelBounds = ModelBounds.of(Vec3(-0.085f, 0f, -0.043063f), Vec3(0.085f, 0.122498f, 0.043063f))

    /** About arm's reach from the eye, so a near pinch can reach it; beside the panel, not in front of it. */
    const val DistanceM = 0.6f
    const val RightM = 0.18f
    const val BelowEyeM = 0.15f

    /** A quarter turn less a little, so the wearer sees the jaws and the screw at once. */
    val Turn: Quat = Quat.axisAngle(Vec3.UP, -0.45f)

    /** How long to wait for a trusted head pose before placing the vice from the panel instead. */
    const val HeadWaitMs = 2_000L

    /**
     * The entity pose that puts the centre of [bounds] [DistanceM] ahead of [eye], a little right of and below the
     * line of sight, upright and facing the wearer. [eye] is in ActivitySpace (+Y up, -Z ahead). Taken once, when the
     * model is placed: the model then stays where it is until the wearer moves it.
     */
    fun pose(eye: Pose3, bounds: ModelBounds = Bounds): Pose3 {
        val f = eye.forward
        val heading = atan2(-f.x, -f.z)
        val ahead = Vec3(-sin(heading), 0f, -cos(heading))
        val right = Vec3(cos(heading), 0f, -sin(heading))
        val centre = eye.position + ahead * DistanceM + right * RightM + Vec3(0f, -BelowEyeM, 0f)
        val rotation = Quat.lookRotation(ahead) * Turn
        // The glTF origin is not the model's centre (the vice's is at the bottom of its base).
        return Pose3(centre - rotation.rotate(bounds.centre), rotation)
    }

    /** Loads the model, trying again when a renderer restart cancels the load; null (logged) when it cannot. */
    suspend fun load(session: Session): GltfModel? {
        repeat(LoadAttempts) { attempt ->
            try {
                return GltfModel.create(session, Paths.get(Asset))
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                Log.i(XrDevice.LogTag, "model load cancelled by the renderer (attempt ${attempt + 1}), trying again")
                delay(LoadRetryMs)
            } catch (e: Exception) {
                Log.w(XrDevice.LogTag, "model $Asset not loaded", e)
                return null
            }
        }
        return null
    }

    private const val LoadAttempts = 5
    private const val LoadRetryMs = 500L
}

/**
 * Shows the bench vice as a SceneCore glTF entity in [session]'s ActivitySpace and lets the wearer move it.
 *
 * It is placed once, from [eye] (a trusted eye, or null while unknown) or, after [Assembly.HeadWaitMs] without one,
 * from [fallbackEye]. [vice] then takes the hand frames and this applies its transform to the entity. With real hands,
 * [systemRay] lets the system's cursor stop at the vice and grab it (one pointer, SKILL.md).
 *
 * Without a session (no Android XR) it shows nothing and returns [ModelStatus.NO_XR]. The entity is disposed when this
 * leaves the composition.
 */
@Composable
fun AssemblyModel(
    session: Session?,
    description: String,
    vice: ViceManipulation,
    eye: () -> Pose3?,
    fallbackEye: () -> Pose3?,
    systemRay: SystemRayInput?,
): ModelStatus {
    if (session == null) return ModelStatus.NO_XR
    val currentEye by rememberUpdatedState(eye)
    val currentFallback by rememberUpdatedState(fallbackEye)
    val currentRay by rememberUpdatedState(systemRay)
    var status by remember(session) { mutableStateOf(ModelStatus.LOADING) }
    LaunchedEffect(session) {
        val model = Assembly.load(session)
        if (model == null) {
            status = ModelStatus.FAILED
            return@LaunchedEffect
        }
        var entity: GltfModelEntity? = null
        try {
            entity = runCatching {
                GltfModelEntity.create(session, model, Pose.Identity, session.scene.activitySpace)
                    .also { it.setEnabled(false) }
            }.onFailure { Log.w(XrDevice.LogTag, "model entity not created", it) }.getOrNull()
            val e = entity
            if (e == null) {
                status = ModelStatus.FAILED
                return@LaunchedEffect
            }
            if (currentRay != null) awaitFullSpace(session)   // real hands: read the head in Full Space's ActivitySpace
            // The eye once, at placement; the vice then stays put rather than following the head.
            // Polled: the eye can come from snapshot state (the device head) or from reading the panel (not state).
            val at = withTimeoutOrNull(Assembly.HeadWaitMs) {
                var found = currentEye()
                while (found == null) {
                    delay(EyePollMs)
                    found = currentEye()
                }
                found
            } ?: currentFallback()
            val bounds = runCatching { e.modelBounds() }.getOrDefault(Assembly.Bounds)
            val placed = runCatching {
                e.contentDescription = description
                val start = bounds.transformOf(at?.let { Assembly.pose(it, bounds) } ?: Pose3(), 1f)
                val ray = currentRay
                if (ray != null) e.addComponent(ray.interactableComponent(session))
                vice.place(start, bounds, ray)
                e.applyManipulation(start, bounds)
                e.setEnabled(true)
                Log.i(XrDevice.LogTag, "vice placed at ${start.pose.position} from ${if (at == null) "nothing" else "eye ${at.position}"}")
            }.onFailure { Log.w(XrDevice.LogTag, "model not placed", it) }.isSuccess
            if (!placed) {
                status = ModelStatus.FAILED
                return@LaunchedEffect
            }
            status = ModelStatus.SHOWN
            vice.transform.filterNotNull().collect { t ->
                runCatching { e.applyManipulation(t, bounds) }
            }
        } finally {
            runCatching { entity?.dispose() }
            runCatching { model.close() }
        }
    }
    return status
}

private const val EyePollMs = 100L
