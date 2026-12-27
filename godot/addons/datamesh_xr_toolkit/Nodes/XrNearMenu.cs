// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Solvers;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// A near menu's placement (the core's <see cref="NearMenuPlacement"/>): it follows the user like
/// <see cref="XrFollow"/> until pinned, then stays where it is; unpinned, it follows again from there. Put the menu's
/// content (for example an <see cref="XrButtonGroup"/> with a pin button calling <see cref="TogglePin"/>) under this
/// node; it moves itself in world space.
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrNearMenu : Node3D
{
    private NearMenuPlacement placement = new();

    /// <summary>The follow thresholds (the core's defaults; tune per device). Setting it keeps the pin state.</summary>
    public FollowConfig Config
    {
        get => placement.Follow.Config;
        set => placement.Follow.Config = value;
    }

    /// <summary>Whether the menu stays where it is instead of following.</summary>
    [Export]
    public bool Pinned
    {
        get => placement.Pinned;
        set => placement.SetPinned(value);
    }

    /// <summary>The placement state (pose, follow solver).</summary>
    public NearMenuPlacement Placement => placement;

    /// <inheritdoc />
    public override void _Ready() => TopLevel = true;

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        XrFollow.HandsFrameHead(out Pose3? head, out long t);
        if (head is Pose3 h) GlobalTransform = placement.Update(h, t).ToGodot();
    }

    /// <summary>Pins or unpins the menu; returns whether it is pinned now.</summary>
    public bool TogglePin() => placement.TogglePin();

    /// <summary>Moves the menu to <paramref name="pose"/> (world space, for example after a drag) and pins it there.</summary>
    public void MoveTo(Transform3D pose)
    {
        placement.MoveTo(pose.ToXr(), XrHandSource.Shared.TimeMs);
        GlobalTransform = pose;
    }
}
