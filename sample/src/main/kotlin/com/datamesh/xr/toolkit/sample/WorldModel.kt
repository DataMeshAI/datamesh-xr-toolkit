// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.sample

import android.annotation.SuppressLint
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.xr.runtime.Session
import androidx.xr.scenecore.Component
import androidx.xr.scenecore.Entity
import androidx.xr.scenecore.GltfModel
import androidx.xr.scenecore.GltfModelEntity
import androidx.xr.scenecore.InputEvent
import androidx.xr.scenecore.scene
import com.datamesh.xr.toolkit.input.ArCoreHandSource
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3
import com.datamesh.xr.toolkit.solvers.manipulation.ManipulationTransform
import com.datamesh.xr.toolkit.solvers.manipulation.ModelBounds
import com.datamesh.xr.toolkit.solvers.manipulation.SystemRayInput
import com.datamesh.xr.toolkit.solvers.manipulation.applyManipulation
import com.datamesh.xr.toolkit.solvers.manipulation.interactableComponent
import com.datamesh.xr.toolkit.solvers.manipulation.modelBounds
import java.nio.file.Paths
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/**
 * The sample's 3D model: a bench vice, 17 cm long, 12 cm tall and 9 cm deep, with its origin at the middle of its
 * base, so it stands on a table or the floor where it is placed. It is "Bench Vice 01" from Poly Haven (CC0), with the
 * rig removed, scaled down to about the size of the panel card, and its textures reduced (see NOTICE and docs/manipulation.md).
 */
internal object SampleModel {
    /** The model in the app's assets. */
    const val Asset = "models/bench_vice.glb"

    /**
     * The model's bounds in model space (as `GltfModelEntity.modelBounds()` reports them once it is loaded), known
     * ahead so a page can lay out round the model before it has loaded. `SampleModelTest` checks them against the
     * asset.
     */
    val Bounds: ModelBounds = ModelBounds.of(Vec3(-0.085f, 0f, -0.043063f), Vec3(0.085f, 0.122498f, 0.043063f))

    /**
     * Loads the model, or returns null (logged) when SceneCore cannot. A load is cancelled when the renderer restarts,
     * as it does when the app enters Full Space; it is then tried again, a few times.
     */
    suspend fun load(session: Session): GltfModel? {
        repeat(LoadAttempts) { attempt ->
            try {
                return GltfModel.create(session, Paths.get(Asset))
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                Log.i(ArCoreHandSource.TAG, "model $Asset load cancelled by the renderer (attempt ${attempt + 1}), trying again")
                delay(LoadRetryMs)
            } catch (e: Exception) {
                Log.w(ArCoreHandSource.TAG, "model $Asset not loaded", e)
                return null
            }
        }
        Log.w(ArCoreHandSource.TAG, "model $Asset not loaded after $LoadAttempts attempts")
        return null
    }

    private const val LoadAttempts = 5
    private const val LoadRetryMs = 500L
}

/**
 * A SceneCore glTF entity of [model], shown while [visible]. [place] positions it on every composition (for example
 * with the toolkit's `applyManipulation(transform, bounds)`), given the entity and its [ModelBounds].
 *
 * The entity is a child of [parent] (a SceneCore `AnchorSpace`, so that it stays on an anchor) or of ActivitySpace.
 * Always give a glTF entity a parent: one made without a parent has none, and reading its pose in ActivitySpace throws.
 * glTF entities are drawn at their real size in metres, unlike Full Space's main panel (docs/android-xr-gotchas.md).
 *
 * Returns the entity and its bounds, or null without a session or a model. Hidden, then disposed, when it leaves
 * the composition. It is named as the entity it places, hence the suppressed naming check.
 */
@Suppress("ComposableNaming")
@Composable
internal fun WorldModel(
    device: DeviceXr,
    model: GltfModel?,
    name: String,
    visible: Boolean,
    parent: Entity? = null,
    place: (GltfModelEntity, ModelBounds) -> Unit,
): Pair<GltfModelEntity, ModelBounds>? {
    val session = device.session ?: return null
    val made = remember(session, model) {
        model?.let { m ->
            runCatching {
                val e = GltfModelEntity.create(session, m, androidx.xr.runtime.math.Pose.Identity, session.scene.activitySpace)
                e.setEnabled(false)
                e to e.modelBounds()
            }.onFailure { Log.w(ArCoreHandSource.TAG, "model entity $name not created", it) }.getOrNull()
        }
    }
    DisposableEffect(made) { onDispose { made?.first?.let(::disposeEntity) } }
    SideEffect {
        val (e, bounds) = made ?: return@SideEffect
        runCatching {
            val target = parent ?: session.scene.activitySpace
            if (e.parent != target) e.parent = target
            if (visible) place(e, bounds)
            e.setEnabled(visible)
        }.onFailure { Log.w(ArCoreHandSource.TAG, "model entity $name not updated", it) }
    }
    return made
}

/**
 * The edges of a box of [halfExtents] (unscaled, metres) drawn as thin [rgba] bars, centred at [transform]'s pose and
 * scaled with it: the bounds the toolkit hit tests, drawn round the model. A small glTF model made in code
 * ([OutlineGlb]), so the sample ships no extra asset. Shown while [transform] is not null.
 */
// GltfModel.create from bytes is restricted API in SceneCore 1.0.1 (as Entity.dispose is, see WorldPanel); it is the
// way to load a model made in code without writing a file.
@SuppressLint("RestrictedApi")
@Composable
internal fun BoxOutline(device: DeviceXr, halfExtents: Vec3?, transform: ManipulationTransform?, rgba: Long, name: String) {
    val session = device.session ?: return
    val model by produceState<GltfModel?>(null, session, halfExtents, rgba) {
        value = halfExtents?.let { h ->
            runCatching { GltfModel.create(session, OutlineGlb.box(h, OutlineThicknessM, rgba), "$name-${h.hashCode()}") }
                .onFailure { Log.w(ArCoreHandSource.TAG, "outline $name not made", it) }.getOrNull()
        }
    }
    WorldModel(device, model, name, visible = transform != null) { e, _ -> transform?.let { e.applyManipulation(it) } }
}

/**
 * A white dot [diameterM] across at [pose] (turned to face the eye), shown while [pose] is not null: the cursor where a
 * ray meets a 3D model. A glTF model made in code ([OutlineGlb.dot]); unlike a panel, the system's ray passes through
 * it, so the dot never takes the system's pointer off the model behind it.
 */
// GltfModel.create from bytes is restricted API in SceneCore 1.0.1 (see BoxOutline).
@SuppressLint("RestrictedApi")
@Composable
internal fun RayDot(device: DeviceXr, pose: Pose3?, diameterM: Float, name: String) {
    val session = device.session ?: return
    val model by produceState<GltfModel?>(null, session) {
        value = runCatching { GltfModel.create(session, OutlineGlb.dot(0xFFFFFFFFL), "ray-dot") }
            .onFailure { Log.w(ArCoreHandSource.TAG, "dot $name not made", it) }.getOrNull()
    }
    WorldModel(device, model, name, visible = pose != null) { e, _ -> pose?.let { e.applyManipulation(ManipulationTransform(it, diameterM)) } }
}

/** The outline's bar thickness, metres before scaling. */
private const val OutlineThicknessM = 0.002f

/** A pose at [at] turned to face [eye] (its +Z toward the eye, upright): for a handle or a marker drawn as a panel. */
internal fun facing(at: Vec3, eye: Vec3?): Pose3 {
    val e = eye ?: return Pose3(at)
    val away = at - e
    val flat = Vec3(away.x, 0f, away.z).normalized()
    // Upright when the eye is level with it or nearly so; tilted toward the eye otherwise (a handle above or below).
    val dir = if (flat == Vec3.ZERO) Vec3.FORWARD else away.normalized()
    return Pose3(at, Quat.lookRotation(dir))
}

/**
 * Lets the system's own pointer grab [entity] (a glTF model) from afar: an `InteractableComponent` gives the entity a
 * hit area for the system's ray (without one the ray passes through the model onto a panel behind it) and feeds its
 * events to [input], which the model's [ObjectManipulator][com.datamesh.xr.toolkit.solvers.manipulation.ObjectManipulator]
 * takes as its `systemRay`. Logs each press and release, and one in 30 moves, under `XrToolkitHands`.
 */
internal fun attachSystemRay(session: Session, entity: Entity, input: SystemRayInput) {
    runCatching {
        var moves = 0
        entity.addComponent(input.interactableComponent(session) { e ->
            val streaming = e.action == InputEvent.Action.MOVE
            if (streaming) moves++ else if (e.action != InputEvent.Action.HOVER_MOVE) moves = 0
            if (e.action == InputEvent.Action.DOWN || e.action == InputEvent.Action.UP || e.action == InputEvent.Action.CANCEL ||
                (streaming && moves % 30 == 1)) {
                Log.i(ArCoreHandSource.TAG, "system pointer on model: ${e.action} ${e.source} ${e.pointerType} origin=${e.origin} " +
                    "direction=${e.direction} hit=${e.hitInfoList.firstOrNull()?.hitPosition} moves=$moves")
            }
        })
    }.onFailure { Log.w(ArCoreHandSource.TAG, "model interactable not added", it) }
}

/**
 * An `InteractableComponent` feeding [input], for a panel that belongs to the model (a bounds handle, named [name]):
 * the system's pointer on it then counts as on the model, and a press there can drag the handle. Logs each press and
 * release with the hit's offset from the panel's centre. Empty if SceneCore refuses it.
 */
internal fun systemRayComponents(session: Session, input: SystemRayInput, name: String): List<Component> =
    runCatching {
        listOf<Component>(input.interactableComponent(session) { e ->
            if (e.action == InputEvent.Action.DOWN || e.action == InputEvent.Action.UP || e.action == InputEvent.Action.CANCEL) {
                val hit = e.hitInfoList.firstOrNull()
                val m = hit?.transform
                Log.i(ArCoreHandSource.TAG, "system pointer on $name: ${e.action} ${e.pointerType} hit=${hit?.hitPosition} " +
                    "panel=${m?.let { "(${it.translation.x}, ${it.translation.y}, ${it.translation.z})" }}")
            }
        })
    }
        .onFailure { Log.w(ArCoreHandSource.TAG, "handle interactable not made", it) }.getOrDefault(emptyList())
