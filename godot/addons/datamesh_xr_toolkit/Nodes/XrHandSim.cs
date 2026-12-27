// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// Simulated hands for the editor, desktop runs and headless tests. It registers two <see cref="XRHandTracker"/>s at
/// <c>/user/hand_tracker/left</c> and <c>/user/hand_tracker/right</c> with <see cref="XRServer.AddTracker"/>, so
/// everything downstream (including your own code) reads them exactly like real OpenXR hands. Drive them from code
/// (<see cref="SetHand"/>, <see cref="SetTracked"/>), from the keyboard, or by replaying a recording.
/// </summary>
/// <remarks>
/// Keyboard (when <see cref="KeyboardEnabled"/>): <c>Tab</c> switches the hand under control; <c>W</c>/<c>S</c> move it
/// forward/back, <c>A</c>/<c>D</c> left/right, <c>Q</c>/<c>E</c> down/up (hold <c>Shift</c> for fine moves); hold
/// <c>Space</c> to pinch; <c>F</c> toggles pointing (index extended, for poking); <c>T</c> toggles tracking.
/// Positions are in the XR tracking space (the <c>XROrigin3D</c>'s space), metres.
/// </remarks>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrHandSim : Node
{
    /// <summary>What a simulated hand does.</summary>
    public enum HandPose
    {
        /// <summary>Fingers open: thumb and index tips 6 cm apart, the position is their midpoint.</summary>
        Open,

        /// <summary>Thumb and index pinched (5 mm apart), the position is the pinch point.</summary>
        Pinch,

        /// <summary>Index extended for poking, the position is the index tip; the thumb is tucked well away.</summary>
        Point,
    }

    /// <summary>The tracker names, as OpenXR registers them.</summary>
    public static readonly StringName LeftName = "/user/hand_tracker/left", RightName = "/user/hand_tracker/right";

    private sealed class SimHand
    {
        public XRHandTracker Tracker = null!;
        public bool Own, Tracked = true, Left;
        public Vector3 Position;
        public HandPose Pose = HandPose.Open;
        public float? GapM;
    }

    private readonly SimHand left = new() { Left = true, Position = new Vector3(-0.15f, -0.3f, -0.4f) };
    private readonly SimHand right = new() { Position = new Vector3(0.15f, -0.3f, -0.4f) };
    private bool controlRight = true, tabDown, fDown, tDown;

    /// <summary>Creates the simulator; it updates before the default process priority, so readers see this frame's pose.</summary>
    public XrHandSim() => ProcessPriority = -1000;

    /// <summary>Whether the keyboard moves the hands (see the class remarks).</summary>
    [Export] public bool KeyboardEnabled { get; set; } = true;

    /// <summary>Keyboard move speed, metres per second.</summary>
    [Export] public float KeyboardSpeed { get; set; } = 0.2f;

    /// <summary>
    /// Register the simulated trackers even when trackers of the same name exist (for example real hands while an
    /// OpenXR session runs). Off by default: then the existing trackers are left alone and the simulator idles.
    /// </summary>
    [Export] public bool ReplaceExisting { get; set; }

    /// <summary>Whether the simulator registered its trackers (false when real hands were already there).</summary>
    public bool Active { get; private set; }

    /// <summary>The simulated tracker for one hand.</summary>
    public XRHandTracker Tracker(bool isLeft) => (isLeft ? left : right).Tracker;

    /// <inheritdoc />
    public override void _EnterTree()
    {
        Active = true;
        foreach (SimHand h in new[] { left, right })
        {
            StringName name = h.Left ? LeftName : RightName;
            if (XRServer.GetTracker(name) is XRHandTracker existing && !ReplaceExisting)
            {
                h.Tracker = existing;
                h.Own = false;
                Active = false;
                continue;
            }
            if (XRServer.GetTracker(name) is XRPositionalTracker old) XRServer.RemoveTracker(old);
            h.Tracker = new XRHandTracker
            {
                Name = name,
                Hand = h.Left ? XRPositionalTracker.TrackerHand.Left : XRPositionalTracker.TrackerHand.Right,
                HandTrackingSource = XRHandTracker.HandTrackingSourceEnum.Unobstructed,
            };
            h.Own = true;
            XRServer.AddTracker(h.Tracker);
        }
        if (!Active) GD.Print("XrHandSim: hand trackers already exist, simulation idle");
        UseClock();
        Write(left);
        Write(right);
    }

    /// <inheritdoc />
    public override void _ExitTree()
    {
        foreach (SimHand h in new[] { left, right })
            if (h.Own && XRServer.GetTracker(h.Tracker.Name) == h.Tracker) XRServer.RemoveTracker(h.Tracker);
        Active = false;
        player = null;
        stepping = null;
        if (savedClock != null) XrHandSource.Clock = savedClock;
        savedClock = null;
    }

    /// <summary>
    /// Poses one hand: <paramref name="position"/> in tracking space (see <see cref="HandPose"/> for which point it is),
    /// and optionally the thumb-index gap in metres (overrides the pose's gap; useful for opening a pinch slowly).
    /// Also marks the hand tracked.
    /// </summary>
    public void SetHand(bool isLeft, Vector3 position, HandPose pose, float? gapM = null)
    {
        SimHand h = isLeft ? left : right;
        h.Position = position;
        h.Pose = pose;
        h.GapM = gapM;
        h.Tracked = true;
        Write(h);
    }

    /// <summary>Starts or stops tracking one hand (a lost hand keeps its last pose for when it returns).</summary>
    public void SetTracked(bool isLeft, bool tracked)
    {
        SimHand h = isLeft ? left : right;
        h.Tracked = tracked;
        Write(h);
    }

    /// <summary>The current position of one simulated hand, tracking space.</summary>
    public Vector3 HandPosition(bool isLeft) => (isLeft ? left : right).Position;

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        if (KeyboardEnabled && Active && !ReplayActive) Keyboard((float)delta);
        ReplayStep();
    }

    private void Keyboard(float delta)
    {
        bool Down(Key k) => Godot.Input.IsPhysicalKeyPressed(k);
        bool Edge(Key k, ref bool was) { bool now = Down(k), edge = now && !was; was = now; return edge; }
        if (Edge(Key.Tab, ref tabDown)) controlRight = !controlRight;
        SimHand h = controlRight ? right : left;
        if (Edge(Key.T, ref tDown)) h.Tracked = !h.Tracked;
        bool point = h.Pose == HandPose.Point;
        if (Edge(Key.F, ref fDown)) point = !point;
        var move = new Vector3((Down(Key.D) ? 1 : 0) - (Down(Key.A) ? 1 : 0), (Down(Key.E) ? 1 : 0) - (Down(Key.Q) ? 1 : 0),
            (Down(Key.S) ? 1 : 0) - (Down(Key.W) ? 1 : 0));
        h.Position += move * KeyboardSpeed * (Down(Key.Shift) ? 0.25f : 1) * delta;
        h.Pose = Down(Key.Space) ? HandPose.Pinch : point ? HandPose.Point : HandPose.Open;
        h.GapM = null;
        Write(h);
    }

    /// <summary>Writes a simple 26-joint hand around the hand's key point (palm down, fingers forward along -Z).</summary>
    private void Write(SimHand h)
    {
        if (h.Tracker == null || !h.Own) return;
        float side = h.Left ? -1 : 1;
        Vector3 p = h.Position, thumbTip, indexTip;
        switch (h.Pose)
        {
            case HandPose.Point:
                indexTip = p;
                thumbTip = p + new Vector3(-side * 0.035f, -0.035f, 0.06f);
                if (h.GapM is float pg) thumbTip = indexTip + (thumbTip - indexTip).Normalized() * pg;
                break;
            default:
                float gap = h.GapM ?? (h.Pose == HandPose.Pinch ? 0.005f : 0.06f);
                indexTip = p + new Vector3(0, gap / 2, 0);
                thumbTip = p - new Vector3(0, gap / 2, 0);
                break;
        }
        Vector3 palm = indexTip + new Vector3(side * 0.02f, -0.02f, 0.085f), wrist = palm + new Vector3(0, -0.01f, 0.05f);
        var tracker = h.Tracker;
        tracker.HasTrackingData = h.Tracked;
        tracker.HandTrackingSource = h.Tracked ? XRHandTracker.HandTrackingSourceEnum.Unobstructed : XRHandTracker.HandTrackingSourceEnum.NotTracked;
        Joint(tracker, XRHandTracker.HandJoint.Palm, palm, h.Tracked);
        Joint(tracker, XRHandTracker.HandJoint.Wrist, wrist, h.Tracked);
        Chain(tracker, XRHandTracker.HandJoint.ThumbMetacarpal, 4, wrist + new Vector3(-side * 0.02f, 0, -0.02f), thumbTip, h.Tracked);
        Chain(tracker, XRHandTracker.HandJoint.IndexFingerMetacarpal, 5, wrist, indexTip, h.Tracked);
        bool curled = h.Pose != HandPose.Open;
        for (int f = 0; f < 3; f++)
        {
            var first = (XRHandTracker.HandJoint)((int)XRHandTracker.HandJoint.MiddleFingerMetacarpal + f * 5);
            Vector3 knuckle = palm + new Vector3(side * 0.02f * (f + 1), 0, -0.04f);
            Vector3 tip = curled ? knuckle + new Vector3(0, -0.03f, 0.02f) : knuckle + new Vector3(0, 0, -0.075f);
            Chain(tracker, first, 5, wrist + new Vector3(side * 0.01f * (f + 1), 0, 0), tip, h.Tracked);
        }
    }

    private static void Chain(XRHandTracker t, XRHandTracker.HandJoint first, int count, Vector3 from, Vector3 to, bool tracked)
    {
        for (int i = 0; i < count; i++) Joint(t, first + i, from.Lerp(to, (i + 1f) / count), tracked);
    }

    private static void Joint(XRHandTracker t, XRHandTracker.HandJoint joint, Vector3 position, bool tracked)
    {
        t.SetHandJointTransform(joint, new Transform3D(Basis.Identity, position));
        t.SetHandJointRadius(joint, 0.008f);
        const XRHandTracker.HandJointFlags all = XRHandTracker.HandJointFlags.PositionValid | XRHandTracker.HandJointFlags.PositionTracked
            | XRHandTracker.HandJointFlags.OrientationValid | XRHandTracker.HandJointFlags.OrientationTracked;
        t.SetHandJointFlags(joint, tracked ? all : 0);
    }

    // Replay and the virtual clock: XrHandSim.Replay.cs.
    private partial void ReplayStep();

    /// <summary>Whether a recording is playing (the keyboard is ignored meanwhile).</summary>
    public partial bool ReplayActive { get; }
}
