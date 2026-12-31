// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Threading.Tasks;
using DataMesh.Xr.Nodes;
using Godot;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// The simulator registers real XRHandTrackers and a head tracker, poses them from code (including palm up) and from
/// the keyboard, and removes them.
/// </summary>
public partial class SimTest : XrTest
{
    /// <inheritdoc />
    protected override async Task Run()
    {
        var sim = new XrHandSim();
        AddChild(sim);
        Check("simulator active", sim.Active);
        var right = XRServer.GetTracker(XrHandSim.RightName) as XRHandTracker;
        Check("right tracker registered", right != null && right == sim.Tracker(false));
        Check("left tracker registered", XRServer.GetTracker(XrHandSim.LeftName) is XRHandTracker { Hand: XRPositionalTracker.TrackerHand.Left });

        var at = new Vector3(0.1f, -0.2f, -0.4f);
        sim.SetHand(false, at, XrHandSim.HandPose.Pinch);
        Vector3 thumb = right!.GetHandJointTransform(XRHandTracker.HandJoint.ThumbTip).Origin;
        Vector3 index = right.GetHandJointTransform(XRHandTracker.HandJoint.IndexFingerTip).Origin;
        Check("pinch gap 5 mm", Mathf.IsEqualApprox(thumb.DistanceTo(index), 0.005f), thumb.DistanceTo(index));
        Check("pinch point at the position", ((thumb + index) / 2).IsEqualApprox(at));
        Check("tracked with valid joints", right.HasTrackingData
            && right.GetHandJointFlags(XRHandTracker.HandJoint.Wrist).HasFlag(XRHandTracker.HandJointFlags.PositionTracked));
        sim.SetHand(false, at, XrHandSim.HandPose.Point);
        Check("pointing puts the index tip at the position", right.GetHandJointTransform(XRHandTracker.HandJoint.IndexFingerTip).Origin.IsEqualApprox(at));
        Check("pointing keeps the thumb away", right.GetHandJointTransform(XRHandTracker.HandJoint.ThumbTip).Origin.DistanceTo(at) > 0.05f);
        // Palm up: every joint's -Y (the palm normal) faces the head, the fingers are open.
        Check("head tracker registered", XRServer.GetTracker(XrHandSim.HeadName) is XRPositionalTracker head && head.GetPose("default").HasTrackingData);
        sim.SetHand(true, new Vector3(-0.1f, -0.12f, -0.35f), XrHandSim.HandPose.PalmUp);
        var left = (XRHandTracker)XRServer.GetTracker(XrHandSim.LeftName);
        Transform3D palm = left.GetHandJointTransform(XRHandTracker.HandJoint.Palm);
        Check("palm up faces the eye", (-palm.Basis.Y).Dot((Vector3.Zero - palm.Origin).Normalized()) > 0.99f, palm.Basis.Y);
        Check("palm up has open fingers",
            left.GetHandJointTransform(XRHandTracker.HandJoint.MiddleFingerTip).Origin.DistanceTo(palm.Origin) > 0.07f
            && left.GetHandJointTransform(XRHandTracker.HandJoint.ThumbTip).Origin.DistanceTo(left.GetHandJointTransform(XRHandTracker.HandJoint.IndexFingerTip).Origin) > 0.04f);
        sim.SetTracked(false, false);
        Check("lost hand", !right.HasTrackingData && right.GetHandJointFlags(XRHandTracker.HandJoint.IndexFingerTip) == 0);

        // Keyboard: the right hand is under control; D moves it right, Space pinches.
        sim.SetHand(false, at, XrHandSim.HandPose.Open);
        Use(new InputEventKey { PhysicalKeycode = Key.D, Keycode = Key.D, Pressed = true }, Godot.Input.ParseInputEvent);
        Use(new InputEventKey { PhysicalKeycode = Key.Space, Keycode = Key.Space, Pressed = true }, Godot.Input.ParseInputEvent);
        await Frames(10);
        Use(new InputEventKey { PhysicalKeycode = Key.D, Keycode = Key.D, Pressed = false }, Godot.Input.ParseInputEvent);
        Check("keyboard moves the hand", sim.HandPosition(false).X > at.X + 0.001f, sim.HandPosition(false));
        thumb = right.GetHandJointTransform(XRHandTracker.HandJoint.ThumbTip).Origin;
        index = right.GetHandJointTransform(XRHandTracker.HandJoint.IndexFingerTip).Origin;
        Check("space pinches", thumb.DistanceTo(index) < 0.01f, thumb.DistanceTo(index));
        Use(new InputEventKey { PhysicalKeycode = Key.Space, Keycode = Key.Space, Pressed = false }, Godot.Input.ParseInputEvent);
        await Frames(2);

        RemoveChild(sim);
        sim.QueueFree();
        Check("trackers removed on exit", XRServer.GetTracker(XrHandSim.RightName) == null && XRServer.GetTracker(XrHandSim.HeadName) == null);
    }
}
