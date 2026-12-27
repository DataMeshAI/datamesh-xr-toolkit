// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Solvers;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// Content placed by a <see cref="SolverChain"/> of pose steps (for example <see cref="PoseSteps.FollowTarget"/>, then
/// <see cref="PoseSteps.FixedDistance"/>, then <see cref="PoseSteps.FaceUser"/>), smoothed once at the end. Set
/// <see cref="Chain"/> from code; each frame the node runs it on the head pose and moves itself in world space. Nothing
/// moves while <see cref="Chain"/> is null or no head pose is known.
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrSolverChain : Node3D
{
    /// <summary>The chain to run, or null.</summary>
    public SolverChain? Chain { get; set; }

    /// <inheritdoc />
    public override void _Ready() => TopLevel = true;

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        XrFollow.HandsFrameHead(out Pose3? head, out long t);
        if (Chain != null && head is Pose3 h) GlobalTransform = Chain.Update(new SolverFrame(h, t)).ToGodot();
    }
}
