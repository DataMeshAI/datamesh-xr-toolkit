// Copyright 2026 The DataMesh XR Toolkit Authors
// SPDX-License-Identifier: Apache-2.0

package com.datamesh.xr.toolkit.input

import com.datamesh.xr.toolkit.math.Pose3
import com.datamesh.xr.toolkit.math.Quat
import com.datamesh.xr.toolkit.math.Vec3

/**
 * The head pose as the recognizers read it. The device pose (`ArDevice`) sits between the eyes, so the eye is the
 * pose's position (no per-eye offset: a few centimetres do not matter for palm facing or poke) and the gaze is its -Z.
 */
public object HeadPose {
    /** A head at (0, 1.6, 0) looking along -Z: the stand-in when no head pose is known (tests, the simulator). */
    public val DEFAULT: Pose3 = Pose3(Vec3(0f, 1.6f, 0f), Quat.IDENTITY)

    /** The eye point (ActivitySpace). */
    public fun eye(head: Pose3): Vec3 = head.position

    /** The gaze direction, unit length. */
    public fun forward(head: Pose3): Vec3 = head.forward

    /** A point of the head's frame (x right, y up, -z ahead, metres) in ActivitySpace. */
    public fun toWorld(head: Pose3, local: Vec3): Vec3 = head.transformPoint(local)

    /** An ActivitySpace point in the head's frame. */
    public fun toHead(head: Pose3, world: Vec3): Vec3 = head.inverseTransformPoint(world)
}
