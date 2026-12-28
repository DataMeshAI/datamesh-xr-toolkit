// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Vec3

/**
 * A 3D model's bounding box in its own model space, unscaled: where its centre is relative to the model's origin, and
 * its half size, metres.
 *
 * [ObjectManipulator] and [BoundsControl] treat a [ManipulationTransform]'s pose as the centre of the object's bounds.
 * A model's origin is often elsewhere (a glTF model of a machine usually has it at its base), so the entity's own pose
 * is not the manipulated pose. [entityPose] and [transformOf] convert between the two;
 * `Entity.applyManipulation(transform, bounds)` and `Entity.manipulationTransform(bounds)` use them on a SceneCore
 * entity.
 *
 * Get one from a glTF entity with `GltfModelEntity.modelBounds()` (the SceneCore adapter, EntityManipulation.kt), or
 * from a box's corners with [of]. Pure math: the unit tests check the round trip at any pose and scale.
 *
 * @property centre the centre of the bounds in model space (relative to the model's origin, before any scale).
 * @property halfExtents half the bounds' size along the model's x, y and z axes, metres, before any scale: pass it to
 *   [ObjectManipulator] as its `halfExtents`.
 */
public data class ModelBounds(val centre: Vec3, val halfExtents: Vec3) {
    /**
     * The model's own pose (its origin) when the centre of its bounds is at [transform]'s pose: the centre offset,
     * turned and scaled like the model, taken back from the pose. Write it to the entity, or use [applyManipulation].
     */
    public fun entityPose(transform: ManipulationTransform): Pose3 {
        val p = transform.pose
        return Pose3(p.position - p.rotation.rotate(centre * transform.scale), p.rotation)
    }

    /**
     * The manipulated transform (the centre of the bounds and the scale) of a model whose origin is at [entityPose],
     * scaled by [scale]: the inverse of [entityPose].
     */
    public fun transformOf(entityPose: Pose3, scale: Float = 1f): ManipulationTransform =
        ManipulationTransform(Pose3(entityPose.transformPoint(centre * scale), entityPose.rotation), scale)

    /** The bounds at [transform], in ActivitySpace: what [ObjectManipulator.box] reports for this model. */
    public fun box(transform: ManipulationTransform): OrientedBox = OrientedBox.of(transform, halfExtents)

    /** Constructors. */
    public companion object {
        /** The bounds of a box from its [min] to its [max] corner, in model space. */
        public fun of(min: Vec3, max: Vec3): ModelBounds =
            ModelBounds((min + max) * 0.5f, Vec3((max.x - min.x) / 2, (max.y - min.y) / 2, (max.z - min.z) / 2))
    }
}
