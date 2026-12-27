// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Threading.Tasks;
using DataMesh.Xr.Nodes;
using Godot;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>The simulator registers real XRHandTrackers, poses them from code and from the keyboard, and removes them.</summary>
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
        sim.SetTracked(false, false);
        Check("lost hand", !right.HasTrackingData && right.GetHandJointFlags(XRHandTracker.HandJoint.IndexFingerTip) == 0);

        // Keyboard: the right hand is under control; D moves it right, Space pinches.
        sim.SetHand(false, at, XrHandSim.HandPose.Open);
        Godot.Input.ParseInputEvent(new InputEventKey { PhysicalKeycode = Key.D, Keycode = Key.D, Pressed = true });
        Godot.Input.ParseInputEvent(new InputEventKey { PhysicalKeycode = Key.Space, Keycode = Key.Space, Pressed = true });
        await Frames(10);
        Godot.Input.ParseInputEvent(new InputEventKey { PhysicalKeycode = Key.D, Keycode = Key.D, Pressed = false });
        Check("keyboard moves the hand", sim.HandPosition(false).X > at.X + 0.001f, sim.HandPosition(false));
        thumb = right.GetHandJointTransform(XRHandTracker.HandJoint.ThumbTip).Origin;
        index = right.GetHandJointTransform(XRHandTracker.HandJoint.IndexFingerTip).Origin;
        Check("space pinches", thumb.DistanceTo(index) < 0.01f, thumb.DistanceTo(index));
        Godot.Input.ParseInputEvent(new InputEventKey { PhysicalKeycode = Key.Space, Keycode = Key.Space, Pressed = false });
        await Frames(2);

        RemoveChild(sim);
        sim.QueueFree();
        Check("trackers removed on exit", XRServer.GetTracker(XrHandSim.RightName) == null);
    }
}
