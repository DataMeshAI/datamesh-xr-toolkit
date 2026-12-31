// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using DataMesh.Xr.Input;
using DataMesh.Xr.Nodes;
using Godot;

// Godot's C# binding marks SetInput obsolete on XRPositionalTracker and points at XRControllerTracker, which is what
// this tracker is; the call is the controller tracker's input.
#pragma warning disable CS0618

namespace DataMesh.Xr.Arcade;

/// <summary>
/// Lets Godot XR Tools' <c>function_pickup</c> work with bare hands, simulated or tracked, without changing it: a
/// controller tracker of its own whose pose follows the toolkit's pinch point and whose <c>grip</c> input is 1 while the
/// hand pinches. An <see cref="XRController3D"/> bound to <see cref="TrackerName"/> carries the pickup; XR Tools then
/// grabs, carries and throws as it does for a controller, release velocity included. Real controllers keep their own
/// <see cref="XRController3D"/> nodes and pickups.
/// </summary>
public partial class HandGripTracker : Node
{
    private XRControllerTracker? tracker;
    private readonly PinchRecognizer pinch = new();

    /// <summary>Which hand.</summary>
    [Export] public bool Left { get; set; }

    /// <summary>The tracker's name, for <see cref="XRController3D.Tracker"/>.</summary>
    public StringName TrackerName => Left ? "/user/arcade/pinch_left" : "/user/arcade/pinch_right";

    /// <summary>Whether the hand pinches now.</summary>
    public bool Pinching => pinch.Pinching;

    /// <summary>The pinch point in world space, or null when the hand is not tracked.</summary>
    public Vector3? PinchPoint { get; private set; }

    /// <summary>Whether the hand is tracked now.</summary>
    public bool Tracked { get; private set; }

    /// <summary>Runs after the hands are read and before XR Tools' pickups look at the controller.</summary>
    public HandGripTracker() => ProcessPriority = -800;

    /// <inheritdoc />
    public override void _EnterTree()
    {
        tracker = new XRControllerTracker
        {
            Name = TrackerName,
            Type = XRServer.TrackerType.Controller,
            Hand = Left ? XRPositionalTracker.TrackerHand.Left : XRPositionalTracker.TrackerHand.Right,
        };
        XRServer.AddTracker(tracker);
    }

    /// <inheritdoc />
    public override void _ExitTree()
    {
        if (tracker != null) XRServer.RemoveTracker(tracker);
        tracker = null;
    }

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        if (tracker == null) return;
        HandFrame? hand = XrHandSource.Shared.Hand(Left ? HandSide.Left : HandSide.Right);
        Tracked = HandFrame.IsTracked(hand);
        if (!Tracked || HandFrame.PinchPoint(hand) is not { } point)
        {
            PinchPoint = null;
            pinch.Update(null);
            tracker.SetInput("grip", 0f);
            tracker.InvalidatePose("default");
            return;
        }
        pinch.Update(hand);
        PinchPoint = point.ToGodot();
        // Tracker poses are in the XR reference space; the hand frame is in world space.
        Transform3D world = XRServer.WorldOrigin * XRServer.GetReferenceFrame();
        Basis basis = hand![HandJoint.Palm] is { } palm ? new Basis(palm.Rotation.ToGodot()) : Basis.Identity;
        tracker.SetPose("default", world.AffineInverse() * new Transform3D(basis, point.ToGodot()), Vector3.Zero, Vector3.Zero,
            XRPose.TrackingConfidenceEnum.High);
        tracker.SetInput("grip", pinch.Pinching ? 1f : 0f);
    }
}
