// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using DataMesh.Xr.Input;
using DataMesh.Xr.Nodes;
using Godot;
using Pose = DataMesh.Xr.Nodes.XrHandSim.HandPose;

namespace DataMesh.Xr.Demo;

/// <summary>
/// The add-on's demo: a button row (one needs holding), a pinch stick, a message bar, a right-to-left label and a CJK
/// label, driven by simulated hands. It plays itself until a key is pressed, then the keyboard drives the hands (see
/// <see cref="XrHandSim"/>). With OpenXR enabled in the project settings and a headset running, real hands drive it.
/// </summary>
public partial class Demo : Node3D
{
    private readonly List<(bool Left, Vector3 At, Pose Pose, int Ms)> script = new();
    private XrHandSim sim = null!;
    private XrMessageBar bar = null!;
    private XrPinchStick stick = null!;
    private XrLabel readout = null!;
    private int step;
    private long stepStartMs = -1;

    /// <summary>Play the scripted hands until a key is pressed.</summary>
    [Export] public bool AutoPlay { get; set; } = true;

    /// <summary>The demo's buttons, left to right, then the hold button.</summary>
    public List<XrButton3D> Buttons { get; } = new();

    /// <summary>Activations so far, per button text.</summary>
    public Dictionary<string, int> Presses { get; } = new();

    /// <summary>Whether the stick was active at some point.</summary>
    public bool StickUsed { get; private set; }

    /// <inheritdoc />
    public override void _Ready()
    {
        if (XRServer.FindInterface("OpenXR") is { } xr && xr.IsInitialized()) GetViewport().UseXR = true;
        var origin = new XROrigin3D();
        AddChild(origin);
        origin.AddChild(new XRCamera3D { Current = true, Fov = 60 });
        AddChild(new WorldEnvironment { Environment = new Environment { BackgroundMode = Environment.BGMode.Color, BackgroundColor = Colors.Black } });
        // tutorial:g1-hands begin
        sim = new XrHandSim { Name = "Sim" };
        AddChild(sim);
        AddChild(new XrHandSource());
        // tutorial:g1-hands end

        // tutorial:g1-row begin
        var row = new XrButtonGroup { Name = "Buttons", Position = new Vector3(0, -0.12f, -0.45f), RotationDegrees = new Vector3(-20, 0, 0) };
        AddChild(row);
        string[] names = { "Start", "Next", "Language" };
        for (int i = 0; i < names.Length; i++) AddButton(row, names[i], new Vector3((i - 1) * 0.125f, 0, 0), false);
        AddButton(row, "Hold to reset", new Vector3(0, -0.065f, 0), true).Size = new Vector2(0.2f, 0.045f);
        // tutorial:g1-row end

        bar = new XrMessageBar { Position = new Vector3(0, -0.01f, -0.47f) };
        AddChild(bar);
        bar.Post("hint", "Poke or pinch a button. Pinch in the air and drag for the stick.");

        stick = new XrPinchStick { Side = HandSide.Left, RingUpright = true };
        AddChild(stick);
        stick.Started += () => { StickUsed = true; bar.Post("stick", "Stick active: drag, then open your fingers", 1); };
        stick.Ended += () => bar.Remove("stick");
        // A flat stick on the right hand: its dot shows where that hand is; pinches at buttons never start it.
        AddChild(new XrPinchStick { Side = HandSide.Right });
        readout = AddLabel("", new Vector3(-0.2f, 0.06f, -0.5f), 0.012f, "");

        // A right-to-left label and a CJK label ("hello" in Arabic and in Chinese), written as escapes.
        AddLabel("\u0645\u0631\u062D\u0628\u0627", new Vector3(0.12f, 0.1f, -0.5f), 0.02f, "ar");
        AddLabel("\u4F60\u597D", new Vector3(-0.12f, 0.1f, -0.5f), 0.02f, "zh_CN");
        XrText.UseCjkFallback("zh_CN");

        Vector3 Btn(int i) => row.ToGlobal(Buttons[i].Position) + row.GlobalBasis.Z * 0.02f;
        Vector3 rest = new(0.22f, -0.22f, -0.4f), leftRest = new(-0.22f, -0.1f, -0.42f);
        script.AddRange(new[]
        {
            (false, rest, Pose.Open, 640), (false, Btn(0), Pose.Open, 320), (false, Btn(0), Pose.Pinch, 160), (false, Btn(0), Pose.Open, 160),
            (false, rest, Pose.Open, 320), (true, leftRest, Pose.Pinch, 80),
        });
        for (int i = 1; i <= 10; i++) script.Add((true, leftRest + new Vector3(0.006f * i, 0.003f * i, 0), Pose.Pinch, 48));
        script.AddRange(new[]
        {
            (true, leftRest + new Vector3(0.06f, 0.03f, 0), Pose.Pinch, 640), (true, leftRest, Pose.Open, 320),
            (false, Btn(3), Pose.Open, 240), (false, Btn(3), Pose.Pinch, 960), (false, Btn(3), Pose.Open, 160), (false, rest, Pose.Open, 480),
        });
        sim.KeyboardEnabled = !AutoPlay;
    }

    /// <inheritdoc />
    public override void _UnhandledInput(InputEvent e)
    {
        if (!AutoPlay || e is not InputEventKey { Pressed: true }) return;
        AutoPlay = false;
        sim.KeyboardEnabled = true;
        bar.Post("hint", "Keyboard: Tab hand, WASD QE move, Space pinch, F point, T tracking");
    }

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        readout.Content = $"stick {stick.Axes.X:+0.00;-0.00} {stick.Axes.Y:+0.00;-0.00}";
        if (!AutoPlay || script.Count == 0) return;
        // Steps are timed in milliseconds of the hands' clock, so the script plays the same at any frame rate.
        long now = XrHandSource.Shared.TimeMs;
        if (stepStartMs < 0) stepStartMs = now;
        if (now - stepStartMs >= script[step].Ms)
        {
            step = (step + 1) % script.Count;
            stepStartMs = now;
        }
        var (left, at, pose, _) = script[step];
        sim.SetHand(left, at, pose);
    }

    // tutorial:g1-add-button begin
    private XrButton3D AddButton(Node3D parent, string text, Vector3 at, bool hold)
    {
        var b = new XrButton3D { Text = text, Position = at, Hold = hold };
        parent.AddChild(b);
        Buttons.Add(b);
        b.Pressed += () =>
        {
            Presses[text] = Presses.GetValueOrDefault(text) + 1;
            bar.Post("pressed", $"{text} pressed", 0);
        };
        return b;
    }
    // tutorial:g1-add-button end

    private XrLabel AddLabel(string text, Vector3 at, float height, string locale)
    {
        var label = XrLabel.Create(height, Colors.White, 0.2f);
        label.Locale = locale;
        label.Content = text;
        label.Position = at;
        AddChild(label);
        return label;
    }
}
