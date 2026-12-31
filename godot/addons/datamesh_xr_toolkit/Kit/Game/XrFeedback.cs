// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using DataMesh.Xr.Nodes;
using Godot;

namespace DataMesh.Xr.Kit.Game;

/// <summary>What an <see cref="XrFeedbackTarget"/> is.</summary>
public enum XrFeedbackKind
{
    /// <summary>An XR controller: it vibrates (<see cref="XRController3D.TriggerHapticPulse"/>).</summary>
    Controller,

    /// <summary>An ordinary gamepad: it vibrates (<see cref="Godot.Input.StartJoyVibration"/>), unless it is a headset registered as a gamepad.</summary>
    Gamepad,

    /// <summary>A bare hand: it cannot vibrate, so it hears the cue where it is.</summary>
    Hand,
}

/// <summary>Where <see cref="XrFeedback.Pulse"/> goes. Make one with <see cref="Controller"/>, <see cref="Gamepad"/> or <see cref="Hand"/>.</summary>
/// <param name="Kind">What it is.</param>
/// <param name="Node">The controller node (<see cref="XrFeedbackKind.Controller"/>), else null.</param>
/// <param name="Device">The gamepad's device index (<see cref="XrFeedbackKind.Gamepad"/>), else -1.</param>
/// <param name="Position">Where a hand's cue plays, global (<see cref="XrFeedbackKind.Hand"/>).</param>
public readonly record struct XrFeedbackTarget(XrFeedbackKind Kind, XRController3D? Node, int Device, Vector3 Position)
{
    /// <summary>An XR controller.</summary>
    public static XrFeedbackTarget Controller(XRController3D controller) => new(XrFeedbackKind.Controller, controller, -1, controller.GlobalPosition);

    /// <summary>An ordinary gamepad, by its device index (see <see cref="XrFeedback.FirstGamepad"/>).</summary>
    public static XrFeedbackTarget Gamepad(int device) => new(XrFeedbackKind.Gamepad, null, device, Vector3.Zero);

    /// <summary>A bare hand at <paramref name="position"/> (global), for example its pinch point.</summary>
    public static XrFeedbackTarget Hand(Vector3 position) => new(XrFeedbackKind.Hand, null, -1, position);
}

/// <summary>
/// Touch feedback for games: an XR controller and an ordinary gamepad vibrate, and a bare hand, which cannot, hears a
/// short cue where it is instead (a synthesised sound: <see cref="XrSynth"/> or <see cref="XrGameCues"/>). A headset
/// that registers itself as a gamepad (<see cref="XrDevice.IsHeadsetGamepad"/>) does not vibrate; it gets the cue,
/// not placed in space. Expected to work on devices, not yet tested on one; whether a gamepad paired with a headset
/// vibrates depends on the headset and is not checked yet.
/// </summary>
[GlobalClass]
[Icon("res://addons/datamesh_xr_toolkit/icon.svg")]
public partial class XrFeedback : Node3D
{
    // Seams for tests: headless runs have no gamepads.
    internal static Func<IReadOnlyList<int>> ConnectedJoypads = () =>
    {
        Godot.Collections.Array<int> pads = Godot.Input.GetConnectedJoypads();
        return new List<int>(pads);
    };
    internal static Func<int, string> JoyName = Godot.Input.GetJoyName;
    internal static Action<int, float, float, float> Vibrate = Godot.Input.StartJoyVibration;

    private AudioStreamPlayer3D? atHand;
    private AudioStreamPlayer? plain;

    /// <summary>Whether cues play (vibration is not affected).</summary>
    [Export] public bool Sounds { get; set; } = true;

    /// <summary>Cue volume, 0..1.</summary>
    [Export(PropertyHint.Range, "0,1")] public float Volume { get; set; } = 0.6f;

    /// <summary>Raised for every pulse: its target and whether it vibrated (false: a cue, or nothing with <see cref="Sounds"/> off).</summary>
    public event Action<XrFeedbackTarget, bool>? Pulsed;

    /// <inheritdoc />
    public override void _Ready()
    {
        atHand = new AudioStreamPlayer3D { Name = "HandCue" };
        plain = new AudioStreamPlayer { Name = "Cue" };
        AddChild(atHand);
        AddChild(plain);
    }

    /// <summary>
    /// A short pulse for <paramref name="target"/>: a vibration of <paramref name="amplitude"/> (0..1) for
    /// <paramref name="durationS"/> seconds where it can vibrate, otherwise <paramref name="cue"/> (none when null).
    /// </summary>
    public void Pulse(XrFeedbackTarget target, AudioStreamWav? cue, double amplitude = 0.5, double durationS = 0.06)
    {
        bool haptic = false;
        switch (target.Kind)
        {
            case XrFeedbackKind.Controller when target.Node != null:
                target.Node.TriggerHapticPulse("haptic", 0.0, amplitude, durationS, 0.0);
                haptic = true;
                break;
            case XrFeedbackKind.Gamepad when target.Device >= 0 && !XrDevice.IsHeadsetGamepad(JoyName(target.Device)):
                float a = (float)Math.Clamp(amplitude, 0, 1);
                Vibrate(target.Device, a, a, (float)durationS);
                haptic = true;
                break;
            case XrFeedbackKind.Hand:
                Play(atHand, cue, target.Position);
                break;
            default:
                Play(plain, cue, null);
                break;
        }
        Pulsed?.Invoke(target, haptic);
    }

    /// <summary>The first connected gamepad that is not a headset registered as one, or -1.</summary>
    public static int FirstGamepad()
    {
        foreach (int device in ConnectedJoypads())
            if (!XrDevice.IsHeadsetGamepad(JoyName(device))) return device;
        return -1;
    }

    private void Play(Node? player, AudioStreamWav? cue, Vector3? at)
    {
        if (!Sounds || cue == null || player == null) return;
        float db = Mathf.LinearToDb(Mathf.Clamp(Volume, 0.0001f, 1));
        if (player is AudioStreamPlayer3D p3)
        {
            if (at is Vector3 v) p3.GlobalPosition = v;
            p3.Stream = cue;
            p3.VolumeDb = db;
            p3.Play();
        }
        else if (player is AudioStreamPlayer p)
        {
            p.Stream = cue;
            p.VolumeDb = db;
            p.Play();
        }
    }
}
