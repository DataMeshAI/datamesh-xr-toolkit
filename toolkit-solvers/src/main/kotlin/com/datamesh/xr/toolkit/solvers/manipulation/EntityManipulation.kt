// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.solvers.manipulation

import androidx.xr.runtime.math.BoundingBox
import androidx.xr.runtime.math.Pose
import androidx.xr.runtime.math.Quaternion
import androidx.xr.runtime.math.Vector3
import androidx.xr.scenecore.Entity
import androidx.xr.scenecore.GltfModelEntity
import androidx.xr.scenecore.Space
import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3

/*
 * The SceneCore adapter: the toolkit's manipulation works in ActivitySpace poses and a uniform scale; these write them
 * to (and read them from) a SceneCore entity, in ActivitySpace whatever the entity's parent, and read a glTF model's
 * bounds ([ModelBounds]).
 */

/** Places [this] entity at [transform]: its pose and uniform scale, both in ActivitySpace. */
public fun Entity.applyManipulation(transform: ManipulationTransform) {
    setPose(transform.pose.toXrPose(), Space.ACTIVITY)
    setScale(transform.scale, Space.ACTIVITY)
}

/** [this] entity's pose and uniform scale in ActivitySpace, to start an [ObjectManipulator] from. */
public fun Entity.manipulationTransform(): ManipulationTransform =
    ManipulationTransform(getPose(Space.ACTIVITY).toPose3(), getScale(Space.ACTIVITY))

/**
 * This glTF model's [ModelBounds]: SceneCore's bounding box of the model (`getGltfModelBoundingBox`), in model space and
 * unscaled. Available as soon as the entity is created.
 */
public fun GltfModelEntity.modelBounds(): ModelBounds = getGltfModelBoundingBox().toModelBounds()

/** These SceneCore bounds as [ModelBounds]. */
public fun BoundingBox.toModelBounds(): ModelBounds =
    ModelBounds.of(Vec3(min.x, min.y, min.z), Vec3(max.x, max.y, max.z))

/**
 * Places [this] model so the centre of its [bounds] is at [transform]'s pose, with its rotation and uniform scale, all
 * in ActivitySpace: use it for a model whose origin is not the centre of its bounds (see [ModelBounds]).
 */
public fun Entity.applyManipulation(transform: ManipulationTransform, bounds: ModelBounds) {
    setPose(bounds.entityPose(transform).toXrPose(), Space.ACTIVITY)
    setScale(transform.scale, Space.ACTIVITY)
}

/**
 * [this] model's transform for an [ObjectManipulator]: the centre of its [bounds] and its uniform scale, in
 * ActivitySpace.
 */
public fun Entity.manipulationTransform(bounds: ModelBounds): ManipulationTransform =
    bounds.transformOf(getPose(Space.ACTIVITY).toPose3(), getScale(Space.ACTIVITY))

internal fun Pose3.toXrPose(): Pose =
    Pose(Vector3(position.x, position.y, position.z), Quaternion(rotation.x, rotation.y, rotation.z, rotation.w))

internal fun Pose.toPose3(): Pose3 =
    Pose3(Vec3(translation.x, translation.y, translation.z), Quat(rotation.x, rotation.y, rotation.z, rotation.w))
