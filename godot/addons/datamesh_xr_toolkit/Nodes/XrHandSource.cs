// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// Reads the OpenXR hand trackers (<c>/user/hand_tracker/left</c> and <c>/right</c>, real or registered by
/// <see cref="XrHandSim"/>) into the core's <see cref="HandsFrame"/>, in world space (the trackers' space times
/// <see cref="XRServer.WorldOrigin"/> and the reference frame). A joint is present when its position is both valid and
/// tracked. The add-on's nodes read <see cref="Shared"/>, one read per process frame; add this node when your own code
/// wants the frame as a node property.
/// </summary>
[GlobalClass]
public partial class XrHandSource : Node, IHandSource
{
    private static readonly StringName LeftName = "/user/hand_tracker/left", RightName = "/user/hand_tracker/right", HeadName = "head";
    private static HandsFrame shared = HandsFrame.Empty;
    private static ulong sharedFrame = ulong.MaxValue;

    /// <summary>Creates the node; it reads after <see cref="XrHandSim"/> and before the default process priority.</summary>
    public XrHandSource() => ProcessPriority = -900;

    /// <summary>
    /// The millisecond clock stamped on frames: <see cref="Time.GetTicksMsec"/> by default. Tests and replays may set
    /// a virtual clock (see <see cref="XrHandSim.FixedStepMs"/>); the core never reads a wall clock itself.
    /// </summary>
    public static Func<long> Clock { get; set; } = () => (long)Time.GetTicksMsec();

    /// <summary>This process frame's hands, read on first use in the frame.</summary>
    public static HandsFrame Shared
    {
        get
        {
            ulong frame = Engine.GetProcessFrames();
            if (frame != sharedFrame)
            {
                shared = Read(Clock());
                sharedFrame = frame;
            }
            return shared;
        }
    }

    /// <summary>The frame read in this node's last <c>_Process</c>.</summary>
    public HandsFrame Frame { get; private set; } = HandsFrame.Empty;

    /// <inheritdoc />
    public override void _Process(double delta) => Frame = Shared;

    /// <summary>Reads both hands and the head now, stamped <paramref name="timeMs"/>.</summary>
    public static HandsFrame Read(long timeMs)
    {
        Transform3D world = XRServer.WorldOrigin * XRServer.GetReferenceFrame();
        Pose3? head = null;
        if (XRServer.GetTracker(HeadName) is XRPositionalTracker headTracker && headTracker.GetPose("default") is { HasTrackingData: true } pose)
            head = (world * pose.Transform).ToXr();
        return new HandsFrame(ReadHand(HandSide.Left, world), ReadHand(HandSide.Right, world), head, timeMs);
    }

    /// <summary>One hand in world space, or null when no tracker is registered for it.</summary>
    public static HandFrame? ReadHand(HandSide side, Transform3D world)
    {
        if (XRServer.GetTracker(side == HandSide.Left ? LeftName : RightName) is not XRHandTracker t) return null;
        bool tracked = t.HasTrackingData;
        var joints = new Dictionary<HandJoint, Pose3>();
        if (tracked)
        {
            const XRHandTracker.HandJointFlags present = XRHandTracker.HandJointFlags.PositionValid | XRHandTracker.HandJointFlags.PositionTracked;
            // The core's joints follow OpenXR's order, as Godot's do.
            for (int i = 0; i < (int)XRHandTracker.HandJoint.Max; i++)
            {
                var joint = (XRHandTracker.HandJoint)i;
                XRHandTracker.HandJointFlags flags = t.GetHandJointFlags(joint);
                if ((flags & present) != present) continue;
                Transform3D local = t.GetHandJointTransform(joint);
                if ((flags & XRHandTracker.HandJointFlags.OrientationValid) == 0) local.Basis = Basis.Identity;
                joints[(HandJoint)i] = (world * local).ToXr();
            }
        }
        return new HandFrame(side, tracked, joints);
    }
}
