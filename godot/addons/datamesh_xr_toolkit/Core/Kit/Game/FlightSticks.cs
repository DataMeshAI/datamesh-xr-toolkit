// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;

namespace DataMesh.Xr.Kit.Game;

/// <summary>
/// Tuning for <see cref="FlightSticks"/>: two pinch sticks in "mode 2" (left hand: throttle up and down, yaw left and
/// right; right hand: pitch forward and back, roll left and right). <c>new FlightSticksConfig()</c> is
/// <see cref="FlightSticks.Mode2Hands"/>: starting points to tune on your device. Change a value with <c>with</c>.
/// </summary>
public sealed record FlightSticksConfig
{
    /// <summary>The left stick: pinch thresholds, smoothing (3 Hz), opening freeze and loss grace. Its own travel, dead zone and cones are not used.</summary>
    public PinchDragStickConfig Left { get; init; } = new(new PinchConfig(), new AdaptivePinchRelease(), SmoothingHz: 3f);

    /// <summary>The right stick, likewise (6 Hz).</summary>
    public PinchDragStickConfig Right { get; init; } = new(new PinchConfig(), new AdaptivePinchRelease(), SmoothingHz: 6f);

    /// <summary>The shape of the left hand's x (right is +1): 7 cm, 15 mm, cone 0.45, expo 0.5.</summary>
    public AxisShape Yaw { get; init; } = new(0.07f, 0.015f, 0.45f, 0.5f);

    /// <summary>The shape of the left hand's y (up is +1): 6 cm, 8 mm, cone 0.3.</summary>
    public AxisShape Throttle { get; init; } = new(0.06f, 0.008f, 0.3f);

    /// <summary>The shape of the right hand's x (right is +1) when <see cref="RightRadial"/> is null.</summary>
    public AxisShape Roll { get; init; } = new(0.06f, 0.008f);

    /// <summary>The shape of the right hand's z when <see cref="RightRadial"/> is null; forward (away from the user) is +1.</summary>
    public AxisShape Pitch { get; init; } = new(0.06f, 0.008f);

    /// <summary>
    /// When set (the default: 6 cm, 8 mm), the right hand is shaped by its drag's length in the horizontal plane
    /// (<see cref="StickShaping.Radial"/>), keeping the direction, and <see cref="Roll"/> and <see cref="Pitch"/> are not
    /// used. Null: each axis on its own (<see cref="StickShaping.Shape"/>).
    /// </summary>
    public AxisShape? RightRadial { get; init; } = new(0.06f, 0.008f);
}

/// <summary>What <see cref="FlightSticks"/> reports: each axis -1..1, 0 while its hand holds no stick or is not tracked this frame.</summary>
/// <param name="Throttle">The left hand up (+) or down (-).</param>
/// <param name="Yaw">The left hand right (+) or left (-).</param>
/// <param name="Pitch">The right hand forward, away from the user (+), or back (-).</param>
/// <param name="Roll">The right hand right (+) or left (-).</param>
/// <param name="LeftActive">Whether the left hand holds a stick (also during a short tracking loss, when its axes are 0).</param>
/// <param name="RightActive">Whether the right hand holds a stick, likewise.</param>
public readonly record struct FlightAxes(float Throttle, float Yaw, float Pitch, float Roll, bool LeftActive, bool RightActive)
{
    /// <summary>No stick held.</summary>
    public static readonly FlightAxes None = default;

    /// <summary>Whether either hand holds a stick.</summary>
    public bool Active => LeftActive || RightActive;
}

/// <summary>
/// Two-hand flight sticks: a <see cref="PinchDragStick"/> per hand, each axis shaped on its own (<see cref="AxisShape"/>:
/// travel, dead zone, cross cone and expo) or the right hand radially. While a hand is not tracked its axes are 0 at
/// once; within the stick's loss grace the stick stays placed and carries on when the hand returns, after it a new
/// pinch is needed. Pure logic: time is <see cref="HandsFrame.TimeMs"/>, and the frames are the caller's. The maths is the
/// <c>flight-sticks</c> conformance subject; <c>XrFlightSticks</c> is the node.
/// </summary>
public sealed class FlightSticks
{
    private static readonly AxisShape Unused = new();
    private FlightSticksConfig config;
    private PinchDragStick left, right;

    /// <summary>Two-hand mode 2 flight (the defaults of <see cref="FlightSticksConfig"/>): values a game uses on optical see-through glasses, as starting points.</summary>
    public static readonly FlightSticksConfig Mode2Hands = new();

    /// <summary>Sticks with <paramref name="config"/> (default <see cref="Mode2Hands"/>).</summary>
    public FlightSticks(FlightSticksConfig? config = null)
    {
        this.config = config ?? Mode2Hands;
        left = new PinchDragStick(this.config.Left);
        right = new PinchDragStick(this.config.Right);
    }

    /// <summary>The tuning; setting it restarts both sticks.</summary>
    public FlightSticksConfig Config
    {
        get => config;
        set
        {
            config = value;
            left = new PinchDragStick(value.Left);
            right = new PinchDragStick(value.Right);
        }
    }

    /// <summary>The left stick's state after the latest <see cref="Update"/>.</summary>
    public StickState Left { get; private set; } = StickState.Inactive;

    /// <summary>The right stick's state after the latest <see cref="Update"/>.</summary>
    public StickState Right { get; private set; } = StickState.Inactive;

    /// <summary>
    /// Feeds both hands and returns the axes. The frames are the reference orientations (only their rotations are used;
    /// identity when null; the right frame defaults to the left one).
    /// </summary>
    public FlightAxes Update(HandsFrame hands, Pose3? leftFrame = null, Pose3? rightFrame = null)
    {
        Pose3 lf = leftFrame ?? Pose3.Identity, rf = rightFrame ?? lf;
        Left = left.Update(hands.Left, hands.TimeMs, lf);
        Right = right.Update(hands.Right, hands.TimeMs, rf);
        return Axes(Left, HandFrame.IsTracked(hands.Left), lf.Rotation, Right, HandFrame.IsTracked(hands.Right), rf.Rotation, config);
    }

    /// <summary>Ends both sticks now (a pause or a reset); a hand still pinching must open before a new stick.</summary>
    public void Release()
    {
        left.Release();
        right.Release();
        Left = Right = StickState.Inactive;
    }

    /// <summary>
    /// The axes of two sticks' states as their sticks returned them this frame, whether each hand is tracked this
    /// frame, and the frames their offsets are measured in. For callers that run the sticks themselves (the node does).
    /// </summary>
    public static FlightAxes Axes(StickState left, bool leftTracked, Quat leftFrame, StickState right, bool rightTracked, Quat rightFrame, FlightSticksConfig config)
    {
        if (!left.Active && !right.Active) return FlightAxes.None;
        float throttle = 0f, yaw = 0f, pitch = 0f, roll = 0f;
        if (left.Active && leftTracked)
        {
            Vec3 a = StickShaping.Shape(left.Offset, leftFrame, config.Yaw, config.Throttle, Unused);
            yaw = a.X;
            throttle = a.Y;
        }
        if (right.Active && rightTracked)
        {
            Vec3 a = config.RightRadial is AxisShape radial
                ? StickShaping.Radial(right.Offset, rightFrame, radial)
                : StickShaping.Shape(right.Offset, rightFrame, config.Roll, Unused, config.Pitch);
            roll = a.X;
            pitch = -a.Z;
        }
        return new FlightAxes(throttle, yaw, pitch, roll, left.Active, right.Active);
    }
}
