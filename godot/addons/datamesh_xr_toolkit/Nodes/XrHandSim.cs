// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// Simulated hands for the editor, desktop runs and headless tests. It registers two <see cref="XRHandTracker"/>s at
/// <c>/user/hand_tracker/left</c> and <c>/user/hand_tracker/right</c> with <see cref="XRServer.AddTracker"/>, so
/// everything downstream (including your own code) reads them exactly like real OpenXR hands. Drive them from code
/// (<see cref="SetHand"/>, <see cref="SetTracked"/>), from the keyboard, or by replaying a recording. When no head
/// tracker exists it also registers one at <c>head</c> (<see cref="HeadTransform"/>), since the palm-up gesture and
/// the hand ray need a head pose.
/// </summary>
/// <remarks>
/// Keyboard (when <see cref="KeyboardEnabled"/>): <c>Tab</c> switches the hand under control; <c>W</c>/<c>S</c> move it
/// forward/back, <c>A</c>/<c>D</c> left/right, <c>Q</c>/<c>E</c> down/up (hold <c>Shift</c> for fine moves); hold
/// <c>Space</c> to pinch; <c>F</c> toggles pointing (index extended, for poking); <c>T</c> toggles tracking;
/// <c>P</c> toggles palm up. The keyboard is ignored while a text field has the focus.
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

        /// <summary>
        /// Open hand with the palm turned toward the head (the hand-menu gesture), fingers up; the position is the palm
        /// centre. Joints carry real orientations (palm normal toward the eye). A gap given to <see cref="SetHand"/>
        /// brings the thumb tip that close to the index tip.
        /// </summary>
        PalmUp,
    }

    /// <summary>The head tracker's name, as OpenXR registers it.</summary>
    public static readonly StringName HeadName = "head";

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
    private bool controlRight = true, tabDown, fDown, tDown, pDown;
    private XRPositionalTracker? head;
    private Transform3D headTransform = Transform3D.Identity;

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

    /// <summary>
    /// The simulated head pose in tracking space (identity by default: at the origin, looking along -Z). Used only when
    /// the simulator registered the head tracker (no real head was there).
    /// </summary>
    public Transform3D HeadTransform
    {
        get => headTransform;
        set
        {
            headTransform = value;
            WriteHead();
        }
    }

    /// <summary>The simulated tracker for one hand.</summary>
    public XRHandTracker Tracker(bool isLeft) => (isLeft ? left : right).Tracker;

    /// <inheritdoc />
    public override void _EnterTree()
    {
        Active = true;
        foreach (SimHand h in new[] { left, right })
        {
            StringName name = h.Left ? LeftName : RightName;
            // Back in the tree: the tracker made on the last entry was removed on exit, and a new one is made.
            if (h.Own) Release(h.Tracker);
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
        if (XRServer.GetTracker(HeadName) == null)
        {
            head = new XRPositionalTracker { Name = HeadName, Type = XRServer.TrackerType.Camera };
            XRServer.AddTracker(head);
            WriteHead();
        }
        UseClock();
        Write(left);
        Write(right);
    }

    /// <inheritdoc />
    public override void _Notification(int what)
    {
        // Release the wrappers of the trackers this node made while the engine is up (see XrPanel's _Notification).
        if (what != NotificationPredelete) return;
        if (left.Own) Release(left.Tracker);
        if (right.Own) Release(right.Tracker);
    }

    /// <summary>Disposes the C# wrappers of a tracker this node made, and of its pose, once it is out of the server.</summary>
    private static void Release(XRPositionalTracker? tracker)
    {
        if (tracker == null || !GodotObject.IsInstanceValid(tracker)) return;
        tracker.GetPose("default")?.Dispose();
        tracker.Dispose();
    }

    /// <inheritdoc />
    public override void _ExitTree()
    {
        foreach (SimHand h in new[] { left, right })
            if (h.Own && XRServer.GetTracker(h.Tracker.Name) == h.Tracker) XRServer.RemoveTracker(h.Tracker);
        if (head != null && XRServer.GetTracker(HeadName) == head) XRServer.RemoveTracker(head);
        Release(head);
        head = null;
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

    /// <summary>
    /// Poses one hand open or pinching so that its hand ray (<see cref="HandRay"/>: from the index knuckle, away from
    /// the shoulder pivot of <see cref="HeadTransform"/>) passes through <paramref name="point"/> (tracking space), with
    /// the knuckle <paramref name="reachM"/> from the pivot. The knuckle stays put between open and pinch, so aiming
    /// then pinching keeps the ray on the point.
    /// </summary>
    public void AimAt(bool isLeft, Vector3 point, bool pinch, float reachM = 0.3f, HandRayConfig? ray = null)
    {
        float side = isLeft ? -1 : 1;
        // The knuckle relative to the hand's position for open and pinching poses (see Write).
        var knuckleOffset = new Vector3(side * 0.012f, 0.012f, 0.081f);
        Pose3 head = headTransform.ToXr();
        HandSide hand = isLeft ? HandSide.Left : HandSide.Right;
        Vec3 target = point.ToXr();
        Vec3 knuckle = head.TransformPoint(new Vec3(side * 0.15f, -0.25f, -0.35f));
        for (int i = 0; i < 12; i++)
        {
            Vec3 pivot = HandRay.Pivot(knuckle, head, hand, ray);
            Vec3 toPoint = target - pivot;
            float length = toPoint.Length;
            if (length < 1e-4f) break;
            knuckle = pivot + toPoint * (Math.Min(reachM, length * 0.5f) / length);
        }
        SetHand(isLeft, knuckle.ToGodot() - knuckleOffset, pinch ? HandPose.Pinch : HandPose.Open);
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
        if (KeyboardEnabled && Active && !ReplayActive)
        {
            keyboardFrame = Engine.GetProcessFrames();
            Keyboard((float)delta);
        }
        ReplayStep();
    }

    private static ulong keyboardFrame = ulong.MaxValue;

    /// <summary>Whether a simulator read the keyboard in this or the previous process frame (its keys are not focus input).</summary>
    internal static bool DrivesKeyboard => keyboardFrame != ulong.MaxValue && Engine.GetProcessFrames() - keyboardFrame <= 1;

    private void Keyboard(float delta)
    {
        bool Down(Key k) => Godot.Input.IsPhysicalKeyPressed(k);
        bool Edge(Key k, ref bool was) { bool now = Down(k), edge = now && !was; was = now; return edge; }
        // Typing into a text field (for example a voice-command box) must not move the hands.
        if (GetViewport()?.GuiGetFocusOwner() is LineEdit or TextEdit) return;
        if (Edge(Key.Tab, ref tabDown)) controlRight = !controlRight;
        SimHand h = controlRight ? right : left;
        if (Edge(Key.T, ref tDown)) h.Tracked = !h.Tracked;
        bool point = h.Pose == HandPose.Point, palm = h.Pose == HandPose.PalmUp;
        if (Edge(Key.F, ref fDown)) { point = !point; palm = false; }
        if (Edge(Key.P, ref pDown)) { palm = !palm; point = false; }
        var move = new Vector3((Down(Key.D) ? 1 : 0) - (Down(Key.A) ? 1 : 0), (Down(Key.E) ? 1 : 0) - (Down(Key.Q) ? 1 : 0),
            (Down(Key.S) ? 1 : 0) - (Down(Key.W) ? 1 : 0));
        h.Position += move * KeyboardSpeed * (Down(Key.Shift) ? 0.25f : 1) * delta;
        h.Pose = Down(Key.Space) ? HandPose.Pinch : point ? HandPose.Point : palm ? HandPose.PalmUp : HandPose.Open;
        h.GapM = null;
        Write(h);
    }

    /// <summary>Writes a simple 26-joint hand around the hand's key point (palm down, fingers forward along -Z).</summary>
    private void Write(SimHand h)
    {
        if (h.Tracker == null || !h.Own) return;
        if (h.Pose == HandPose.PalmUp)
        {
            WritePalmUp(h);
            return;
        }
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
        // Open and pinching hands keep the palm and the index knuckle still (the pinch only moves the fingertips), as
        // real hands do, so the hand ray (which starts at the knuckle) does not jump when the pinch closes.
        Vector3 palm = h.Pose == HandPose.Point ? indexTip + new Vector3(side * 0.02f, -0.02f, 0.085f) : p + new Vector3(side * 0.02f, 0.01f, 0.085f);
        Vector3 wrist = palm + new Vector3(0, -0.01f, 0.05f);
        var tracker = h.Tracker;
        tracker.HasTrackingData = h.Tracked;
        tracker.HandTrackingSource = h.Tracked ? XRHandTracker.HandTrackingSourceEnum.Unobstructed : XRHandTracker.HandTrackingSourceEnum.NotTracked;
        Joint(tracker, XRHandTracker.HandJoint.Palm, palm, h.Tracked);
        Joint(tracker, XRHandTracker.HandJoint.Wrist, wrist, h.Tracked);
        Chain(tracker, XRHandTracker.HandJoint.ThumbMetacarpal, 4, wrist + new Vector3(-side * 0.02f, 0, -0.02f), thumbTip, h.Tracked);
        if (h.Pose == HandPose.Point)
        {
            Chain(tracker, XRHandTracker.HandJoint.IndexFingerMetacarpal, 5, wrist, indexTip, h.Tracked);
        }
        else
        {
            Vector3 knuckle = wrist.Lerp(palm + new Vector3(-side * 0.02f, 0.02f, -0.085f), 0.4f);
            Joint(tracker, XRHandTracker.HandJoint.IndexFingerMetacarpal, wrist.Lerp(knuckle, 0.5f), h.Tracked);
            Joint(tracker, XRHandTracker.HandJoint.IndexFingerPhalanxProximal, knuckle, h.Tracked);
            Chain(tracker, XRHandTracker.HandJoint.IndexFingerPhalanxIntermediate, 3, knuckle, indexTip, h.Tracked);
        }
        bool curled = h.Pose != HandPose.Open;
        for (int f = 0; f < 3; f++)
        {
            var first = (XRHandTracker.HandJoint)((int)XRHandTracker.HandJoint.MiddleFingerMetacarpal + f * 5);
            Vector3 knuckle = palm + new Vector3(side * 0.02f * (f + 1), 0, -0.04f);
            Vector3 tip = curled ? knuckle + new Vector3(0, -0.03f, 0.02f) : knuckle + new Vector3(0, 0, -0.075f);
            Chain(tracker, first, 5, wrist + new Vector3(side * 0.01f * (f + 1), 0, 0), tip, h.Tracked);
        }
    }

    /// <summary>An open hand whose palm (-Y of every joint) faces the head, fingers up (-Z), around the palm centre.</summary>
    private void WritePalmUp(SimHand h)
    {
        Vector3 palm = h.Position, eye = headTransform.Origin;
        Vector3 toEye = (eye - palm).Normalized();
        if (toEye.IsZeroApprox()) toEye = Vector3.Back;
        Vector3 fingers = (Vector3.Up - toEye * Vector3.Up.Dot(toEye)).Normalized();
        if (fingers.IsZeroApprox()) fingers = Vector3.Forward;
        // Joint axes (OpenXR): +Y out of the back of the hand (away from the eye), +Z from the fingertips to the wrist.
        Vector3 y = -toEye, z = -fingers, x = y.Cross(z);
        var basis = new Basis(x, y, z);
        // The right hand's thumb is on -X of the palm frame, the left hand's on +X.
        Vector3 thumbSide = h.Left ? x : -x;
        var t = h.Tracker;
        t.HasTrackingData = h.Tracked;
        t.HandTrackingSource = h.Tracked ? XRHandTracker.HandTrackingSourceEnum.Unobstructed : XRHandTracker.HandTrackingSourceEnum.NotTracked;
        Vector3 wrist = palm - fingers * 0.05f;
        Joint(t, XRHandTracker.HandJoint.Palm, palm, h.Tracked, basis);
        Joint(t, XRHandTracker.HandJoint.Wrist, wrist, h.Tracked, basis);
        Vector3 indexTip = Vector3.Zero;
        for (int f = 0; f < 4; f++)
        {
            // Index, middle, ring and little fingers, from the thumb side outward.
            var first = (XRHandTracker.HandJoint)((int)XRHandTracker.HandJoint.IndexFingerMetacarpal + f * 5);
            Vector3 across = thumbSide * (0.025f - 0.017f * f);
            Vector3 tip = palm + across + fingers * (0.095f - 0.008f * Math.Abs(f - 1));
            if (f == 0) indexTip = tip;
            Chain(t, first, 5, wrist + across * 0.5f, tip, h.Tracked, basis);
        }
        // A gap, when given, brings the thumb tip that close to the index tip (a palm-up pinch).
        Vector3 thumbTip = h.GapM is float gap ? indexTip + thumbSide * gap : palm + thumbSide * 0.06f + fingers * 0.03f;
        Chain(t, XRHandTracker.HandJoint.ThumbMetacarpal, 4, wrist + thumbSide * 0.02f, thumbTip, h.Tracked, basis);
    }

    private void WriteHead()
    {
        if (head == null) return;
        head.SetPose("default", headTransform, Vector3.Zero, Vector3.Zero, XRPose.TrackingConfidenceEnum.High);
    }

    private static void Chain(XRHandTracker t, XRHandTracker.HandJoint first, int count, Vector3 from, Vector3 to, bool tracked, Basis? basis = null)
    {
        for (int i = 0; i < count; i++) Joint(t, first + i, from.Lerp(to, (i + 1f) / count), tracked, basis);
    }

    private static void Joint(XRHandTracker t, XRHandTracker.HandJoint joint, Vector3 position, bool tracked, Basis? basis = null)
    {
        t.SetHandJointTransform(joint, new Transform3D(basis ?? Basis.Identity, position));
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
