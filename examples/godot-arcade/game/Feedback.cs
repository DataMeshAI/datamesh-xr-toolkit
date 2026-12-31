// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using DataMesh.Xr.Nodes;
using Godot;

namespace DataMesh.Xr.Arcade;

/// <summary>
/// Touch feedback: a controller vibrates (<see cref="XRController3D.TriggerHapticPulse"/>); a bare hand cannot, so it
/// hears a synthesised cue (<see cref="XrSynth"/>) at the hand instead.
/// </summary>
public partial class Feedback : Node3D
{
    private readonly Dictionary<XrCue, AudioStreamWav> streams = new();
    private AudioStreamPlayer3D? player;

    /// <summary>Whether bare-hand cues play.</summary>
    public bool Sounds { get; set; } = true;

    /// <summary>Every pulse so far, for tests: the controller's tracker name and whether it vibrated (false: a sound).</summary>
    public List<(string Tracker, bool Haptic)> Log { get; } = new();

    /// <inheritdoc />
    public override void _Ready()
    {
        player = new AudioStreamPlayer3D { Name = "HandCue" };
        AddChild(player);
    }

    /// <summary>
    /// A short pulse for <paramref name="controller"/>: vibration when it is a real controller (<paramref name="isHand"/>
    /// false), otherwise <paramref name="cue"/> played where it is.
    /// </summary>
    public void Pulse(XRController3D controller, bool isHand, XrCue cue, double amplitude = 0.5, double durationS = 0.06)
    {
        Log.Add((controller.Tracker, !isHand));
        if (!isHand)
        {
            controller.TriggerHapticPulse("haptic", 0.0, amplitude, durationS, 0.0);
            return;
        }
        if (!Sounds || player == null) return;
        if (!streams.TryGetValue(cue, out AudioStreamWav? s)) streams[cue] = s = XrSynth.CueStream(cue);
        player.GlobalPosition = controller.GlobalPosition;
        player.Stream = s;
        player.Play();
    }
}
