// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Solvers;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// Content held beside one hand (the core's <see cref="HandConstraintSolver"/>): on the hand's ulnar side, facing the
/// eye without rolling with the wrist, smoothed. With <see cref="OnlyWhenPalmUp"/> it shows only while that palm is
/// up (as a hand menu does); otherwise whenever the hand is tracked. Put the content under this node; it moves itself
/// in world space and hides itself when the hand is gone. For a menu of commands, use <see cref="XrHandMenu"/>.
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrHandConstraint : Node3D
{
    private PalmUpRecognizer palm = new();
    private HandSide side = HandSide.Left;
    private Pose3? pose;
    private long lastMs;

    /// <summary>The hand to hold the content.</summary>
    [Export]
    public HandSide Side
    {
        get => side;
        set
        {
            side = value;
            palm.Sides = new HashSet<HandSide> { value };
        }
    }

    /// <summary>The content's size in its XY plane, metres: it is kept clear of the hand by half its width.</summary>
    [Export] public Vector2 SizeM { get; set; } = new(0.1f, 0.08f);

    /// <summary>Show only while the palm is up (see <see cref="PalmUp"/>); off: whenever the hand is tracked.</summary>
    [Export] public bool OnlyWhenPalmUp { get; set; } = true;

    /// <summary>How quickly the content follows the hand: after this long it has moved half of the way, milliseconds.</summary>
    [Export] public long SmoothingHalfLifeMs { get; set; } = 60;

    /// <summary>Where the content sits beside the palm (the core's defaults; tune per device).</summary>
    public HandConstraintConfig Config { get; set; } = HandConstraintConfig.Default;

    /// <summary>Palm-up thresholds for <see cref="OnlyWhenPalmUp"/> (the core's defaults; tune per device).</summary>
    public PalmUpConfig PalmUp
    {
        get => palmUpConfig;
        set
        {
            palmUpConfig = value;
            palm = new PalmUpRecognizer(value) { Sides = new HashSet<HandSide> { side } };
        }
    }

    private PalmUpConfig palmUpConfig = new();

    /// <summary>Whether the content is shown (the hand is there, and its palm is up when required).</summary>
    public bool Active { get; private set; }

    /// <inheritdoc />
    public override void _Ready()
    {
        TopLevel = true;
        Visible = false;
        palm.Sides = new HashSet<HandSide> { side };
    }

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        HandsFrame frame = XrHandSource.Shared;
        Pose3? palmPose = null;
        if (OnlyWhenPalmUp)
        {
            PalmUpState s = palm.Update(frame);
            if (s.Shown) palmPose = s.Palm;
        }
        else if (frame.Hand(side) is { Tracked: true } hand)
        {
            palmPose = hand[HandJoint.Palm];
        }
        if (palmPose is not Pose3 p || frame.Head is not Pose3 head)
        {
            if (Active) Visible = false;
            Active = false;
            pose = null;
            return;
        }
        Pose3 target = HandConstraintSolver.Solve(p, side, head.Position, SizeM.X, SizeM.Y, Config);
        long dt = System.Math.Clamp(frame.TimeMs - lastMs, 0, 200);
        lastMs = frame.TimeMs;
        pose = HandConstraintSolver.Smooth(pose, target, dt, SmoothingHalfLifeMs);
        GlobalTransform = pose.Value.ToGodot();
        if (!Active) Visible = true;
        Active = true;
    }
}
