// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Solvers;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// Content that lazily follows the head (the core's <see cref="FollowSolver"/>, as MRTK3's Follow solver for near
/// menus): it stays put while it is inside a view cone and a distance band, then glides back to its rest spot ahead of
/// and a little below the gaze, always facing the user. Put the content under this node; it moves itself in world
/// space (its parent's transform is not used). Nothing moves until a head pose is known.
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrFollow : Node3D
{
    private readonly FollowSolver solver = new();

    /// <summary>The thresholds (the core's defaults suit a near menu; tune per device).</summary>
    public FollowConfig Config { get => solver.Config; set => solver.Config = value; }

    /// <summary>Whether the content is gliding back to its rest spot.</summary>
    public bool CatchingUp => solver.CatchingUp;

    /// <summary>The solver (for <see cref="FollowSolver.Hold"/> after moving the content yourself).</summary>
    public FollowSolver Solver => solver;

    /// <inheritdoc />
    public override void _Ready() => TopLevel = true;

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        HandsFrameHead(out Pose3? head, out long t);
        if (head is Pose3 h) GlobalTransform = solver.Update(h, t).ToGodot();
    }

    /// <summary>Puts the content at its rest spot now, without gliding.</summary>
    public void Snap()
    {
        HandsFrameHead(out Pose3? head, out long t);
        if (head is Pose3 h) GlobalTransform = solver.Snap(h, t).ToGodot();
    }

    internal static void HandsFrameHead(out Pose3? head, out long timeMs)
    {
        var frame = XrHandSource.Shared;
        head = frame.Head;
        timeMs = frame.TimeMs;
    }
}
