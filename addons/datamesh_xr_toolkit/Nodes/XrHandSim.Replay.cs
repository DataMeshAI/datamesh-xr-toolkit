// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Recording;
using Godot;

namespace DataMesh.Xr.Nodes;

// Replay and the virtual clock.
public partial class XrHandSim
{
    private RecordedHandSource? player;
    private HandRecording? stepping;
    private int stepIndex;
    private long stepOffset;
    private long virtualMs;
    private Func<long>? savedClock;
    private int fixedStepMs;

    /// <summary>
    /// When above 0, a virtual clock replaces the wall clock for <see cref="XrHandSource"/>: it starts at 0 and advances
    /// this many milliseconds every process frame, so tests and replays run the same at any frame rate. 0 (default)
    /// keeps the wall clock.
    /// </summary>
    [Export]
    public int FixedStepMs
    {
        get => fixedStepMs;
        set
        {
            fixedStepMs = value;
            if (IsInsideTree()) UseClock();
        }
    }

    /// <summary>The virtual clock's time, milliseconds (see <see cref="FixedStepMs"/>).</summary>
    public long VirtualMs => virtualMs;

    /// <summary>Whether a recording is playing (the keyboard is ignored meanwhile).</summary>
    public partial bool ReplayActive => player != null || stepping != null;

    /// <summary>Whether the last recording played to its end (never true while looping).</summary>
    public bool ReplayFinished { get; private set; }

    /// <summary>
    /// Plays <paramref name="recording"/> through the simulated trackers on <see cref="XrHandSource.Clock"/>: each frame
    /// shows the last recorded frame at or before the elapsed time (no interpolation). Without
    /// <paramref name="loop"/> the hands hold the last frame at the end.
    /// </summary>
    public void Play(HandRecording recording, bool loop = false, float speed = 1f)
    {
        StopReplay();
        ReplayFinished = false;
        player = new RecordedHandSource(recording, XrHandSource.Clock, loop, speed);
    }

    /// <summary>
    /// Plays <paramref name="recording"/> one recorded frame per process frame and sets the clock from each frame's
    /// recorded time, so every frame is seen exactly once with its recorded spacing: the conformance replay rule,
    /// through the real tracker path. The recorded times are shifted to continue after the last stamped frame
    /// (unchanged when nothing was stamped yet), as frame times never go back. Replaces the clock until the end of the
    /// recording.
    /// </summary>
    public void PlayFrameByFrame(HandRecording recording)
    {
        StopReplay();
        ReplayFinished = false;
        stepping = recording;
        stepIndex = 0;
        IReadOnlyList<HandsFrame> frames = recording.Frames;
        long first = frames.Count > 0 ? frames[0].TimeMs : 0;
        long gap = frames.Count > 1 ? Math.Max(frames[1].TimeMs - first, 1) : 1;
        stepOffset = (XrHandSource.LastTimeMs is long last ? last + gap : 0) - first;
        savedClock ??= XrHandSource.Clock;
        XrHandSource.Clock = () => virtualMs;
    }

    /// <summary>Reads a recording (<c>res://</c>, <c>user://</c> or an absolute path) in the toolkit's JSON Lines format.</summary>
    public static HandRecording Load(string path)
    {
        using FileAccess? file = FileAccess.Open(path, FileAccess.ModeFlags.Read);
        if (file == null) throw new System.IO.FileNotFoundException($"Cannot open {path}: {FileAccess.GetOpenError()}");
        return HandRecording.Parse(file.GetAsText());
    }

    /// <summary>Stops a playback; the hands keep the last frame shown until posed again.</summary>
    public void StopReplay()
    {
        player = null;
        stepping = null;
        UseClock();
    }

    private void UseClock()
    {
        if (fixedStepMs > 0 || stepping != null)
        {
            savedClock ??= XrHandSource.Clock;
            XrHandSource.Clock = () => virtualMs;
        }
        else if (savedClock != null)
        {
            XrHandSource.Clock = savedClock;
            savedClock = null;
        }
    }

    private partial void ReplayStep()
    {
        if (stepping != null)
        {
            if (stepIndex >= stepping.Frames.Count)
            {
                stepping = null;
                ReplayFinished = true;
                UseClock();
                return;
            }
            HandsFrame f = stepping.Frames[stepIndex++];
            virtualMs = f.TimeMs + stepOffset;
            Show(f);
            return;
        }
        if (fixedStepMs > 0) virtualMs += fixedStepMs;
        if (player == null) return;
        Show(player.Tick());
        ReplayFinished = player.Finished;
    }

    /// <summary>Writes a recorded frame (world space) into the trackers (tracking space), with its head pose if it has one.</summary>
    private void Show(HandsFrame f)
    {
        Transform3D toTracking = (XRServer.WorldOrigin * XRServer.GetReferenceFrame()).AffineInverse();
        ShowHand(left, f.Left, toTracking);
        ShowHand(right, f.Right, toTracking);
        if (head != null && f.Head is Pose3 h) HeadTransform = toTracking * h.ToGodot();
    }

    private static void ShowHand(SimHand h, HandFrame? hand, Transform3D toTracking)
    {
        if (h.Tracker == null || !h.Own) return;
        XRHandTracker t = h.Tracker;
        h.Tracked = hand?.Tracked == true;
        t.HasTrackingData = h.Tracked;
        const XRHandTracker.HandJointFlags all = XRHandTracker.HandJointFlags.PositionValid | XRHandTracker.HandJointFlags.PositionTracked
            | XRHandTracker.HandJointFlags.OrientationValid | XRHandTracker.HandJointFlags.OrientationTracked;
        for (int i = 0; i < (int)XRHandTracker.HandJoint.Max; i++)
        {
            var joint = (XRHandTracker.HandJoint)i;
            if (hand != null && hand.Tracked && hand[(HandJoint)i] is Pose3 pose)
            {
                t.SetHandJointTransform(joint, toTracking * pose.ToGodot());
                t.SetHandJointFlags(joint, all);
            }
            else
            {
                t.SetHandJointFlags(joint, 0);
            }
        }
        if (HandFrame.PinchPoint(hand) is Vec3 p) h.Position = toTracking * p.ToGodot();
    }
}
