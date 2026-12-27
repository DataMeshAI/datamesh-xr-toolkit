// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;

namespace DataMesh.Xr.Tests;

/// <summary>Builds minimal hands for tests: only the thumb and index tips.</summary>
internal static class TestHands
{
    /// <summary>A hand whose index tip is at <paramref name="index"/> and thumb tip <paramref name="gapM"/> below it.</summary>
    public static HandFrame Pinch(Vec3 index, float gapM, HandSide side = HandSide.Right, bool tracked = true) =>
        new(side, tracked, new Dictionary<HandJoint, Pose3>
        {
            [HandJoint.IndexTip] = new Pose3(index),
            [HandJoint.ThumbTip] = new Pose3(index - new Vec3(0f, gapM, 0f)),
        });

    /// <summary>The pinch point of <see cref="Pinch"/> for the same arguments.</summary>
    public static Vec3 Point(Vec3 index, float gapM) => index - new Vec3(0f, gapM / 2f, 0f);

    /// <summary>A hand reported but not tracked.</summary>
    public static HandFrame Lost(HandSide side = HandSide.Right) => new(side, false, new Dictionary<HandJoint, Pose3>());
}
