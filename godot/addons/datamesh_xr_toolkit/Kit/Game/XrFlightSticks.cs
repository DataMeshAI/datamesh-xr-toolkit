// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using DataMesh.Xr.Nodes;
using Godot;

namespace DataMesh.Xr.Kit.Game;

/// <summary>
/// Two-hand flight sticks in "mode 2": a pinch stick per hand (<see cref="XrPinchStick"/> children named Left and
/// Right), shaped by <see cref="FlightSticks.Axes"/>. The left hand gives throttle (up) and yaw (right), the right
/// hand pitch (forward, away from the user) and roll (right). Each axis has its own travel, dead zone, cross cone and
/// expo; by default the right hand is shaped radially (<see cref="FlightSticksConfig.RightRadial"/>). The defaults are
/// <see cref="FlightSticks.Mode2Hands"/>: starting points to tune on your device.
/// <para>
/// While a hand is lost its axes are 0 at once; a short loss keeps the stick and it carries on, a longer one releases
/// it and a new pinch is needed. A pinch that presses a button never starts a stick (<see cref="XrHandClaims"/>). The
/// left stick measures in the camera's heading when the pinch started; the right one too, unless
/// <see cref="RightFrame"/> gives another (for example the direction of a map). The left ring stands upright and shows
/// the throttle's travel; the right one lies flat. The axes are approximate, like the hand tracking they come from.
/// </para>
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrFlightSticks : Node3D
{
    private FlightSticksConfig config = FlightSticks.Mode2Hands;
    // The radial shape to restore when RightRadial is turned on again.
    private AxisShape radialShape = FlightSticks.Mode2Hands.RightRadial!;
    private readonly XrPinchStick left = new() { Name = "Left", Side = HandSide.Left, RingUpright = true };
    private readonly XrPinchStick right = new() { Name = "Right", Side = HandSide.Right };

    /// <summary>Creates the node; it reads its sticks after they update (they run at priority 10).</summary>
    public XrFlightSticks()
    {
        ProcessPriority = 20;
        ApplyConfig();
    }

    /// <summary>The whole tuning. Setting it restarts both sticks.</summary>
    public FlightSticksConfig Config
    {
        get => config;
        set
        {
            config = value ?? throw new ArgumentNullException(nameof(value));
            if (value.RightRadial is AxisShape r) radialShape = r;
            ApplyConfig();
        }
    }

    /// <summary>Yaw (left hand x): full deflection, metres.</summary>
    [Export] public float YawTravelM { get => config.Yaw.TravelM; set => Config = config with { Yaw = config.Yaw with { TravelM = value } }; }

    /// <summary>Yaw: dead zone, metres.</summary>
    [Export] public float YawDeadZoneM { get => config.Yaw.DeadZoneM; set => Config = config with { Yaw = config.Yaw with { DeadZoneM = value } }; }

    /// <summary>Yaw: the dead zone grows by this times the throttle drag.</summary>
    [Export] public float YawCrossCone { get => config.Yaw.CrossCone; set => Config = config with { Yaw = config.Yaw with { CrossCone = value } }; }

    /// <summary>Yaw: 0 linear to 1 cubic start.</summary>
    [Export] public float YawExpo { get => config.Yaw.Expo; set => Config = config with { Yaw = config.Yaw with { Expo = value } }; }

    /// <summary>Throttle (left hand y): full deflection, metres.</summary>
    [Export] public float ThrottleTravelM { get => config.Throttle.TravelM; set => Config = config with { Throttle = config.Throttle with { TravelM = value } }; }

    /// <summary>Throttle: dead zone, metres.</summary>
    [Export] public float ThrottleDeadZoneM { get => config.Throttle.DeadZoneM; set => Config = config with { Throttle = config.Throttle with { DeadZoneM = value } }; }

    /// <summary>Throttle: the dead zone grows by this times the yaw drag.</summary>
    [Export] public float ThrottleCrossCone { get => config.Throttle.CrossCone; set => Config = config with { Throttle = config.Throttle with { CrossCone = value } }; }

    /// <summary>Shape the right hand by the drag's length, keeping its direction (default); off: pitch and roll each on their own.</summary>
    [Export]
    public bool RightRadial
    {
        get => config.RightRadial != null;
        set => Config = config with { RightRadial = value ? config.RightRadial ?? radialShape : null };
    }

    /// <summary>Left stick smoothing for a still hand, hertz.</summary>
    [Export] public float LeftSmoothingHz { get => config.Left.SmoothingHz; set => Config = config with { Left = config.Left with { SmoothingHz = value } }; }

    /// <summary>Right stick smoothing for a still hand, hertz.</summary>
    [Export] public float RightSmoothingHz { get => config.Right.SmoothingHz; set => Config = config with { Right = config.Right with { SmoothingHz = value } }; }

    /// <summary>Show the sticks' dots, rings and poles.</summary>
    [Export] public bool ShowVisuals { get => left.ShowVisuals; set => left.ShowVisuals = right.ShowVisuals = value; }

    /// <summary>
    /// The right hand's reference orientation in tracking space, read every frame (x right, y up, z toward the user),
    /// or null (the default) for the camera's heading when the pinch started. Only its rotation is used.
    /// </summary>
    public Func<Basis>? RightFrame { get; set; }

    /// <summary>An app-level owner of the hands shared with other engines, passed to both sticks (see <see cref="XrPinchStick.Arbiter"/>).</summary>
    public InputArbiter? Arbiter
    {
        get => left.Arbiter;
        set => left.Arbiter = right.Arbiter = value;
    }

    /// <summary>The left stick.</summary>
    public XrPinchStick LeftStick => left;

    /// <summary>The right stick.</summary>
    public XrPinchStick RightStick => right;

    /// <summary>The latest axes; <see cref="FlightAxes.Active"/> is false while no hand holds a stick.</summary>
    public FlightAxes Axes { get; private set; }

    /// <summary>Ends both sticks now (a pause, a reset, a crash); a hand still pinching must open first.</summary>
    public void Release()
    {
        left.Release();
        right.Release();
        Axes = FlightAxes.None;
    }

    /// <inheritdoc />
    public override void _Ready()
    {
        if (left.GetParent() == null) AddChild(left);
        if (right.GetParent() == null) AddChild(right);
    }

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        Quat rightFrame = RightFrame is { } f ? f().Orthonormalized().GetRotationQuaternion().ToXr() : right.Frame.Rotation;
        Axes = FlightSticks.Axes(left.State, left.TrackedNow, left.Frame.Rotation, right.State, right.TrackedNow, rightFrame, config);
    }

    /// <inheritdoc />
    public override void _Notification(int what)
    {
        // Sticks never added (the node freed before _Ready) are not freed with it.
        if (what != NotificationPredelete) return;
        if (left.GetParent() == null) left.Free();
        if (right.GetParent() == null) right.Free();
    }

    private void ApplyConfig()
    {
        // The sticks' own travel only sizes their rings: the axes come from the shapes.
        left.Config = config.Left with { TravelM = config.Throttle.TravelM };
        right.Config = config.Right with { TravelM = (config.RightRadial ?? config.Roll).TravelM };
    }
}
