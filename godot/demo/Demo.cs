// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Input;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Solvers.Manipulation;
using Godot;
using Action = System.Action;
using Pose = DataMesh.Xr.Nodes.XrHandSim.HandPose;

namespace DataMesh.Xr.Demo;

/// <summary>
/// The add-on's demo: a button row (one needs holding), a pinch stick, a message bar, a right-to-left label and a CJK
/// label, a palm-up hand menu, a far panel for the far ray, voice commands typed into a text box and a cube to grab,
/// adjust (bounds handles from its app bar) and pull with the ray, driven by simulated hands. It plays itself until a key is pressed, then the keyboard drives the hands (see
/// <see cref="XrHandSim"/>). With OpenXR enabled in the project settings and a headset running, real hands drive it.
/// </summary>
public partial class Demo : Node3D
{
    /// <summary>One scripted step: a hand at a point (read when the step starts and every frame, so it can follow a moving
    /// target), or aimed at it with the far ray; an optional action when the step starts.</summary>
    private sealed record Step(bool Left, System.Func<Vector3> At, Pose Pose, int Ms, bool Aim = false, Action? OnStart = null);

    private readonly List<Step> script = new();
    private XrHandSim sim = null!;
    private XrMessageBar bar = null!;
    private XrPinchStick stick = null!;
    private XrLabel readout = null!;
    private int step, stepStarted = -1;
    private long stepStartMs = -1;

    /// <summary>Play the scripted hands until a key is pressed.</summary>
    [Export] public bool AutoPlay { get; set; } = true;

    /// <summary>The demo's buttons, left to right, then the hold button.</summary>
    public List<XrButton3D> Buttons { get; } = new();

    /// <summary>Activations so far, per button text.</summary>
    public Dictionary<string, int> Presses { get; } = new();

    /// <summary>Whether the stick was active at some point.</summary>
    public bool StickUsed { get; private set; }

    /// <summary>The palm-up hand menu.</summary>
    public XrHandMenu Menu { get; private set; } = null!;

    /// <summary>The voice commands (the text box at the bottom of the window stands in for a recogniser).</summary>
    public XrVoiceCommands Voice { get; private set; } = null!;

    /// <summary>The far ray of the right hand.</summary>
    public XrFarPointer FarPointer { get; private set; } = null!;

    /// <summary>Runs per command id (hand menu and voice).</summary>
    public Dictionary<string, int> CommandRuns { get; } = new();

    /// <summary>The cube to grab, its manipulator, its handles and its app bar.</summary>
    public Node3D Cube { get; private set; } = null!;

    /// <summary>The cube's manipulator.</summary>
    public XrObjectManipulator Manipulator { get; private set; } = null!;

    /// <summary>The cube's bounds handles.</summary>
    public XrBoundsControl CubeBounds { get; private set; } = null!;

    /// <summary>The cube's app bar.</summary>
    public XrAppBar AppBar { get; private set; } = null!;

    /// <summary>Grabs of the cube so far, per phase they started in.</summary>
    public Dictionary<ManipulationPhase, int> Grabs { get; } = new();

    /// <summary>Where the cube starts (and returns to when the script starts over).</summary>
    public static readonly Vector3 CubeHome = new(0.4f, -0.06f, -0.8f);

    private Vector3 corner, outward;

    /// <inheritdoc />
    public override void _Ready()
    {
        if (XRServer.FindInterface("OpenXR") is { } xr && xr.IsInitialized()) GetViewport().UseXR = true;
        var origin = new XROrigin3D();
        AddChild(origin);
        origin.AddChild(new XRCamera3D { Current = true, Fov = 60 });
        // The node keeps the environment: dispose its C# wrapper now, so it is not left to the garbage collector.
        using var environment = new Environment { BackgroundMode = Environment.BGMode.Color, BackgroundColor = Colors.Black };
        AddChild(new WorldEnvironment { Environment = environment });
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

        // tutorial:g3-menu begin
        // The hand menu (left palm up) and voice share one set of commands.
        XrCommand Command(string id, string label) => new(id, label, () =>
        {
            CommandRuns[id] = CommandRuns.GetValueOrDefault(id) + 1;
            bar.Post("pressed", $"{label} ran", 0);
        });
        XrCommand[] commands = { Command("home", "Home"), Command("next", "Next"), Command("back", "Back"), Command("help", "Help") };
        Menu = new XrHandMenu { Name = "HandMenu", Commands = commands };
        AddChild(Menu);
        // tutorial:g3-menu end
        Voice = new XrVoiceCommands { Name = "Voice", Commands = commands, MessageBar = bar, TextInput = true, HeardText = c => $"Heard: {c.Label}" };
        AddChild(Voice);
        if (Voice.TextBox is { } box) box.PlaceholderText = "Type a command and press Enter (home, next, back, help)";

        // A far panel, up and to the right, for the right hand's ray.
        var far = new XrButtonGroup { Name = "FarPanel", Position = new Vector3(0.32f, 0.12f, -1.1f), Bounds = new Rect2(-0.2f, -0.07f, 0.4f, 0.14f) };
        AddChild(far);
        far.LookAt(far.Position * 2, Vector3.Up);
        var farBack = XrPanel.Create(new Vector2(0.4f, 0.14f), 0.015f, XrStyle.Theme.Colors.Panel.ToGodot(), XrStyle.Theme.Colors.Edge.ToGodot());
        farBack.Position = new Vector3(0, 0, -0.003f);
        far.AddChild(farBack);
        foreach (var (text, x) in new[] { ("Far A", -0.09f), ("Far B", 0.09f) })
        {
            XrButton3D b = AddButton(far, text, new Vector3(x, 0, 0), false);
            b.Size = new Vector2(0.16f, 0.08f);
            b.TextHeightM = 0.03f;
        }
        FarPointer = new XrFarPointer { Name = "FarPointer", Side = HandSide.Right };
        AddChild(FarPointer);

        AddCube();

        Vector3 Btn(int i) => row.ToGlobal(Buttons[i].Position) + row.GlobalBasis.Z * 0.02f;
        Vector3 rest = new(0.22f, -0.22f, -0.4f), leftRest = new(-0.22f, -0.1f, -0.42f), palm = new(-0.34f, -0.2f, -0.36f);
        System.Func<Vector3> At(Vector3 v) => () => v;
        // The menu's second button ("Next"), pushed in by `depth` metres (negative: in front of the face).
        System.Func<Vector3> MenuButton(float depth) => () => Menu.ToGlobal(Menu.Buttons[1].Position) - Menu.GlobalBasis.Z * depth;
        System.Func<Vector3> FarButton() => () => far.ToGlobal(Buttons[5].Position);
        script.AddRange(new[]
        {
            new Step(false, At(rest), Pose.Open, 640), new Step(false, At(Btn(0)), Pose.Open, 320), new Step(false, At(Btn(0)), Pose.Pinch, 160),
            new Step(false, At(Btn(0)), Pose.Open, 160), new Step(false, At(rest), Pose.Open, 320), new Step(true, At(leftRest), Pose.Pinch, 80),
        });
        for (int i = 1; i <= 10; i++) script.Add(new Step(true, At(leftRest + new Vector3(0.006f * i, 0.003f * i, 0)), Pose.Pinch, 48));
        script.AddRange(new[]
        {
            new Step(true, At(leftRest + new Vector3(0.06f, 0.03f, 0)), Pose.Pinch, 640), new Step(true, At(leftRest), Pose.Open, 320),
            new Step(false, At(Btn(3)), Pose.Open, 240), new Step(false, At(Btn(3)), Pose.Pinch, 960), new Step(false, At(Btn(3)), Pose.Open, 160),
            new Step(false, At(rest), Pose.Open, 480),
            // Hand menu: raise the left palm, poke "Next" with the right index finger, lower the palm.
            new Step(true, At(palm), Pose.PalmUp, 900), new Step(false, MenuButton(-0.04f), Pose.Point, 320),
            new Step(false, MenuButton(0.012f), Pose.Point, 200), new Step(false, MenuButton(-0.04f), Pose.Point, 200),
            new Step(false, At(rest), Pose.Open, 240), new Step(true, At(leftRest), Pose.Open, 640),
            // Far ray: aim at "Far B", pinch, release.
            new Step(false, FarButton(), Pose.Open, 560, Aim: true), new Step(false, FarButton(), Pose.Pinch, 240, Aim: true),
            new Step(false, FarButton(), Pose.Open, 400, Aim: true),
            // Voice: a transcript as a recogniser (or the text box) would deliver it.
            new Step(false, At(rest), Pose.Open, 1200, OnStart: () => Voice.Submit("go back")),
        });
        AddCubeSteps(rest);
        sim.KeyboardEnabled = !AutoPlay;
    }

    /// <inheritdoc />
    public override void _UnhandledInput(InputEvent e)
    {
        if (!AutoPlay || e is not InputEventKey { Pressed: true }) return;
        AutoPlay = false;
        sim.KeyboardEnabled = true;
        bar.Post("hint", "Keyboard: Tab hand, WASD QE move, Space pinch, F point, P palm up, T tracking");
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
        Step current = script[step];
        if (stepStarted != step)
        {
            stepStarted = step;
            current.OnStart?.Invoke();
        }
        if (current.Aim) sim.AimAt(current.Left, current.At(), current.Pose == Pose.Pinch);
        else sim.SetHand(current.Left, current.At(), current.Pose);
    }

    private void AddCube()
    {
        // A cube to grab (near, two hands or with the ray), with handles shown by its app bar's Adjust.
        Cube = new Node3D { Name = "Cube", Position = CubeHome, RotationDegrees = new Vector3(0, 35, 0) };
        AddChild(Cube);
        // The node keeps the mesh and material: their C# wrappers are disposed at the end of the method.
        using var material = new StandardMaterial3D { AlbedoColor = new Color(0.35f, 0.55f, 0.75f), Roughness = 0.6f };
        using var box = new BoxMesh { Size = new Vector3(0.1f, 0.1f, 0.1f) };
        Cube.AddChild(new MeshInstance3D { Mesh = box, MaterialOverride = material });
        AddChild(new DirectionalLight3D { RotationDegrees = new Vector3(-50, 30, 0) });
        Manipulator = new XrObjectManipulator { Name = "Manipulator", HalfExtents = new Vector3(0.05f, 0.05f, 0.05f) };
        Cube.AddChild(Manipulator);
        CubeBounds = new XrBoundsControl { Name = "Bounds" };
        Manipulator.AddChild(CubeBounds);
        AppBar = new XrAppBar { Name = "AppBar", MetresPerDp = XrHandMenu.CardMetresPerDp, TextHeightM = 0.011f, AdjustText = "Adjust", DoneText = "Done", RemoveText = "Remove" };
        Manipulator.AddChild(AppBar);
        Manipulator.GrabStarted += () =>
        {
            ManipulationPhase phase = Manipulator.State?.Phase ?? ManipulationPhase.Idle;
            Grabs[phase] = Grabs.GetValueOrDefault(phase) + 1;
        };
        AppBar.AdjustPressed += () => bar.Post("pressed", "Drag a corner to scale, an edge to turn", 0);
        AppBar.DonePressed += () => bar.Post("pressed", "Done", 0);
        AppBar.RemovePressed += () => Cube.Visible = false;
    }

    /// <summary>The cube's part of the script: near grab and move, Adjust, drag a corner, Done, far grab and pull.</summary>
    private void AddCubeSteps(Vector3 rest)
    {
        System.Func<Vector3> At(Vector3 v) => () => v;
        System.Func<Vector3> Face() => () => Cube.GlobalPosition + Cube.GlobalBasis.Z * 0.06f;
        System.Func<Vector3> BarButton() => () => AppBar.AdjustButton!.GlobalPosition + AppBar.GlobalBasis.Z * 0.02f;
        void Reset()
        {
            Manipulator.Release();
            Cube.Visible = true;
            Cube.Transform = new Transform3D(Basis.FromEuler(new Vector3(0, Mathf.DegToRad(35), 0)), CubeHome);
            AppBar.Adjusting = false;
        }
        Vector3 grab = Vector3.Zero;
        script.Add(new Step(false, Face(), Pose.Open, 400, OnStart: Reset));
        script.Add(new Step(false, Face(), Pose.Pinch, 160, OnStart: () => grab = Face()()));
        for (int i = 1; i <= 10; i++)
        {
            Vector3 to = new(-0.003f * i, 0.003f * i, 0.004f * i);
            script.Add(new Step(false, () => grab + to, Pose.Pinch, 48));
        }
        script.Add(new Step(false, () => grab + new Vector3(-0.03f, 0.03f, 0.04f), Pose.Open, 320));
        // Adjust on the app bar, then away for longer than a button's aim grace.
        script.AddRange(new[]
        {
            new Step(false, BarButton(), Pose.Open, 320), new Step(false, BarButton(), Pose.Pinch, 160),
            new Step(false, BarButton(), Pose.Open, 160), new Step(false, At(rest), Pose.Open, 320),
        });
        // Drag the top front right corner outward: the cube grows about its centre.
        script.Add(new Step(false, () => corner, Pose.Open, 400, OnStart: () =>
        {
            Vector3 c = Cube.GlobalPosition;
            corner = Cube.ToGlobal(new Vector3(0.05f, 0.05f, 0.05f));
            outward = (corner - c).Normalized();
        }));
        script.Add(new Step(false, () => corner, Pose.Pinch, 160));
        for (int i = 1; i <= 10; i++)
        {
            float k = 0.004f * i;
            script.Add(new Step(false, () => corner + outward * k, Pose.Pinch, 48));
        }
        script.AddRange(new[]
        {
            new Step(false, () => corner + outward * 0.04f, Pose.Pinch, 480), new Step(false, () => corner + outward * 0.04f, Pose.Open, 240),
            new Step(false, At(rest), Pose.Open, 320),
            // Done hides the handles.
            new Step(false, BarButton(), Pose.Open, 320), new Step(false, BarButton(), Pose.Pinch, 160),
            new Step(false, BarButton(), Pose.Open, 160), new Step(false, At(rest), Pose.Open, 320),
        });
        // Far: aim at the cube, pinch, swing the ray to the right, let go.
        Vector3 aim = Vector3.Zero;
        script.Add(new Step(false, () => aim, Pose.Open, 480, Aim: true, OnStart: () => aim = Cube.GlobalPosition + new Vector3(0, 0.03f, 0)));
        script.Add(new Step(false, () => aim, Pose.Pinch, 160, Aim: true));
        for (int i = 1; i <= 10; i++)
        {
            Vector3 to = new(0.01f * i, -0.004f * i, 0);
            script.Add(new Step(false, () => aim + to, Pose.Pinch, 48, Aim: true));
        }
        script.Add(new Step(false, () => aim + new Vector3(0.1f, -0.04f, 0), Pose.Open, 400, Aim: true));
        // Home again, so the next loop's earlier steps see the cube where they first did.
        script.Add(new Step(false, At(rest), Pose.Open, 800, OnStart: Reset));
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
