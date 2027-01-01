// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text.Json;
using System.Threading.Tasks;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Recording;
using Godot;
using Pose = DataMesh.Xr.Nodes.XrHandSim.HandPose;

namespace DataMesh.Xr.Demo.Tests;

// tutorial:g2-frame-log begin
/// <summary>Collects the frames the nodes saw, after every node has processed.</summary>
public partial class FrameLog : Node
{
    /// <summary>The frames, one per process frame.</summary>
    public readonly List<HandsFrame> Frames = new();

    /// <summary>Runs after the add-on's nodes.</summary>
    public FrameLog() => ProcessPriority = 100;

    /// <inheritdoc />
    public override void _Process(double delta) => Frames.Add(XrHandSource.Shared);
}
// tutorial:g2-frame-log end

/// <summary>
/// Recording and replay through the simulated trackers: a scripted click is recorded, written as text, read back and
/// replayed (frame by frame and on the clock) with the same result. Conformance cases for the button, stick, hand-menu
/// and far-pointer subjects (clicks; stick activity and axes; menu shown, side and clicks; far pinching and clicks) are
/// replayed through the node path too, when the fixtures exist in <c>conformance/</c>.
/// </summary>
public partial class ReplayTest : XrTest
{
    private XrHandSim sim = null!;

    /// <inheritdoc />
    protected override int MaxFrames => 20000;

    /// <inheritdoc />
    protected override async Task Run()
    {
        // tutorial:g2-sim begin
        sim = new XrHandSim { KeyboardEnabled = false };
        AddChild(sim);
        sim.FixedStepMs = 16;
        var button = new XrButton3D { Text = "Replay", Position = new Vector3(0, 0, -0.4f), Sounds = false };
        AddChild(button);
        var clicks = new List<int>();
        var log = new FrameLog();
        AddChild(log);
        button.Pressed += () => clicks.Add(log.Frames.Count);
        sim.SetHand(true, new Vector3(-0.3f, -0.3f, -0.3f), Pose.Open);
        Vector3 at = button.GlobalPosition + new Vector3(0, 0, 0.02f);
        sim.SetHand(false, at + new Vector3(0.1f, -0.1f, 0.1f), Pose.Open);
        await Frames(3);
        // tutorial:g2-sim end
        // tutorial:g2-record begin
        log.Frames.Clear();
        foreach ((Vector3 p, Pose pose, int n) in new[] { (at + new Vector3(0.1f, -0.1f, 0.1f), Pose.Open, 3), (at, Pose.Open, 3), (at, Pose.Pinch, 5), (at, Pose.Open, 4) })
        {
            sim.SetHand(false, p, pose);
            await Frames(n);
        }
        Check("scripted click", clicks.Count == 1, clicks.Count);
        int clickFrame = clicks.FirstOrDefault();
        var recording = new HandRecording(log.Frames.ToList());
        string text = recording.ToText();
        HandRecording back = HandRecording.Parse(text);
        Check("text round trip keeps every frame", back.Frames.Count == recording.Frames.Count && back.ToText() == text, back.Frames.Count);
        // tutorial:g2-record end

        // tutorial:g2-replay begin
        // Frame by frame: each recorded frame once, with its own time.
        clicks.Clear();
        log.Frames.Clear();
        sim.PlayFrameByFrame(back);
        while (!sim.ReplayFinished) await Frames(1);
        Check("frame-by-frame replay clicks on the same frame", clicks.Count == 1 && clicks[0] == clickFrame, string.Join(",", clicks));
        // tutorial:g2-replay end
        long shift = log.Frames[0].TimeMs - back.Frames[0].TimeMs;
        Check("replayed frames keep the recorded spacing", shift > 0
            && log.Frames.Take(back.Frames.Count).Select(f => f.TimeMs - shift).SequenceEqual(back.Frames.Select(f => f.TimeMs)), shift);
        bool samePositions = true;
        for (int i = 0; i < back.Frames.Count; i++)
        {
            Vec3? want = HandFrame.Tip(back.Frames[i].Right), got = HandFrame.Tip(log.Frames[i].Right);
            samePositions &= want is Vec3 w && got is Vec3 g && w.DistanceTo(g) < 1e-4f;
        }
        Check("replayed joints match the recording", samePositions);

        // Frame by frame after wall-clock frames: times continue forward, the click is the same.
        sim.FixedStepMs = 0;
        sim.SetHand(false, at + new Vector3(0.1f, -0.1f, 0.1f), Pose.Open);
        await Frames(5);
        clicks.Clear();
        log.Frames.Clear();
        sim.PlayFrameByFrame(back);
        while (!sim.ReplayFinished) await Frames(1);
        await Frames(3);
        bool forward = true;
        for (int i = 1; i < log.Frames.Count; i++) forward &= log.Frames[i].TimeMs >= log.Frames[i - 1].TimeMs;
        Check("frame times never go back across clocks", forward);
        Check("replay after wall-clock frames clicks on the same frame", clicks.Count == 1 && clicks[0] == clickFrame, string.Join(",", clicks));
        sim.FixedStepMs = 16;

        // tutorial:g2-kotlin begin
        // A recording made by the Android toolkit, loaded from a file and played on the clock.
        string kotlinFile = Path.GetFullPath(Path.Combine(ProjectSettings.GlobalizePath("res://"), "..", "sample", "src", "main", "assets", "recordings", "hand-menu-poke.jsonl"));
        HandRecording kotlin = XrHandSim.Load(kotlinFile);
        Check("loads an Android toolkit recording", kotlin.Frames.Count > 10 && kotlin.Frames.Any(f => HandFrame.IsTracked(f.Left) || HandFrame.IsTracked(f.Right)), kotlin.Frames.Count);
        log.Frames.Clear();
        sim.Play(kotlin);
        while (!sim.ReplayFinished) await Frames(1);
        HandsFrame last = kotlin.Frames[^1], shown = log.Frames[^1];
        Vec3? wantTip = HandFrame.Tip(last.Right) ?? HandFrame.Tip(last.Left), gotTip = HandFrame.Tip(shown.Right) ?? HandFrame.Tip(shown.Left);
        Check("timed replay ends on the recording's last frame", wantTip is Vec3 wt && gotTip is Vec3 gt && wt.DistanceTo(gt) < 1e-4f, $"{wantTip} vs {gotTip}");
        sim.StopReplay();
        // tutorial:g2-kotlin end

        // On the clock (16 ms steps, same as recorded).
        sim.SetHand(false, at + new Vector3(0.1f, -0.1f, 0.1f), Pose.Open);
        await Frames(5);
        clicks.Clear();
        sim.Play(back);
        while (!sim.ReplayFinished) await Frames(1);
        await Frames(2);
        Check("timed replay clicks once", clicks.Count == 1, clicks.Count);
        sim.StopReplay();
        RemoveChild(button);
        button.QueueFree();

        await Conformance();
    }

    /// <summary>Replays the button and stick conformance cases through the nodes and compares the discrete outputs.</summary>
    private async Task Conformance()
    {
        string dir = Path.GetFullPath(Path.Combine(ProjectSettings.GlobalizePath("res://"), "..", "conformance"));
        string[] cases = Directory.Exists(dir) ? Directory.GetFiles(dir, "*.expected.jsonl").OrderBy(f => f).ToArray() : System.Array.Empty<string>();
        int run = 0;
        foreach (string path in cases)
        {
            string[] lines = File.ReadAllLines(path).Where(l => l.Trim() != "").ToArray();
            using JsonDocument scenario = JsonDocument.Parse(lines[0]);
            JsonElement s = scenario.RootElement;
            string subject = s.GetProperty("subject").GetString()!;
            if (subject is not ("poke-or-pinch" or "pinch-drag-stick" or "hand-menu" or "far-pointer")) continue;
            string name = Path.GetFileName(path);
            JsonElement config = s.TryGetProperty("config", out JsonElement c) ? c : default;
            if (config.ValueKind == JsonValueKind.Object && config.EnumerateObject().Any(p => !StickKeys.Contains(p.Name) || subject != "pinch-drag-stick"))
            {
                GD.Print($"conformance {name}: skipped (its config overrides are checked by the core tests)");
                continue;
            }
            JsonElement scene = s.TryGetProperty("scene", out JsonElement sc) ? sc : default;
            bool oneHand = s.TryGetProperty("hand", out JsonElement handProperty);
            HandSide side = oneHand && handProperty.GetString() == "left" ? HandSide.Left : HandSide.Right;
            HandRecording recording = HandRecording.Parse(File.ReadAllText(Path.Combine(dir, s.GetProperty("recording").GetString()!)));
            // A subject that reads one hand: hide the other so it cannot press anything.
            var frames = recording.Frames.Select(f => !oneHand ? f : side == HandSide.Left ? f with { Right = null } : f with { Left = null }).ToList();
            var expected = lines.Skip(1).Select(l => JsonDocument.Parse(l).RootElement).ToList();
            var outputs = new List<string>();
            var actual = new List<string>();
            var axes = new List<Vector3>();
            float tolerance = s.TryGetProperty("tolerance", out JsonElement tol) ? tol.GetSingle() : 0.001f;
            var log = new FrameLog();
            Node3D root = subject switch
            {
                "poke-or-pinch" => BuildPanel(scene, outputs),
                "hand-menu" => BuildMenu(scene, outputs),
                "far-pointer" => BuildFar(scene, side, outputs),
                _ => BuildStick(scene, config, side, actual, axes),
            };
            AddChild(root);
            AddChild(log);
            await Frames(1);
            log.Frames.Clear();
            outputs.Clear();
            actual.Clear();
            axes.Clear();
            sim.PlayFrameByFrame(new HandRecording(frames));
            while (!sim.ReplayFinished) await Frames(1);
            int mismatches = 0;
            for (int i = 0; i < expected.Count && i < frames.Count; i++)
            {
                string want = subject switch
                {
                    "poke-or-pinch" => Discrete(expected[i], "clicked"),
                    "hand-menu" => $"{Discrete(expected[i], "shown")} {Discrete(expected[i], "side")} {Discrete(expected[i], "clicked")}",
                    "far-pointer" => $"{Discrete(expected[i], "pinching")} {Discrete(expected[i], "clicked").Replace(" ", "")}",
                    _ => Discrete(expected[i], "active"),
                };
                string got = subject == "pinch-drag-stick" ? (actual.Count > i ? actual[i] : "?") : (outputs.Count > i ? outputs[i] : "?");
                if (subject == "pinch-drag-stick" && axes.Count > i)
                {
                    float[] w = expected[i].GetProperty("axes").EnumerateArray().Select(e => e.GetSingle()).ToArray();
                    if (Mathf.Abs(w[0] - axes[i].X) > tolerance || Mathf.Abs(w[1] - axes[i].Y) > tolerance || Mathf.Abs(w[2] - axes[i].Z) > tolerance)
                        got += $" axes {axes[i]} vs [{string.Join(",", w)}]";
                }
                if (want == got) continue;
                if (mismatches++ < 5) GD.PrintErr($"conformance {name} frame {i}: expected {want}, got {got}");
            }
            Check($"conformance {name}", mismatches == 0, $"{mismatches} mismatches");
            RemoveChild(root);
            root.QueueFree();
            RemoveChild(log);
            log.QueueFree();
            run++;
        }
        GD.Print($"conformance through the nodes: {run} case(s) run{(run == 0 ? " (no button, stick, hand-menu or far-pointer fixtures in conformance/)" : "")}");
    }

    private static string Discrete(JsonElement line, string key) =>
        line.TryGetProperty(key, out JsonElement v) ? v.ValueKind switch { JsonValueKind.Null => "null", _ => v.GetRawText() } : "missing";

    private static Transform3D ScenePose(JsonElement pose)
    {
        float[] v = pose.EnumerateArray().Select(e => e.GetSingle()).ToArray();
        return new Transform3D(new Basis(new Quaternion(v[3], v[4], v[5], v[6])), new Vector3(v[0], v[1], v[2]) / 1000f);
    }

    /// <summary>A group at the scene's panel pose with one button per rectangle; records the clicked index per frame.</summary>
    private static Node3D BuildPanel(JsonElement scene, List<string> outputs)
    {
        var group = new XrButtonGroup { Transform = ScenePose(scene.GetProperty("panel")) };
        var recorder = new ClickRecorder(outputs);
        int index = 0;
        foreach (JsonElement b in scene.GetProperty("buttons").EnumerateArray())
        {
            float[] r = b.GetProperty("rect").EnumerateArray().Select(e => e.GetSingle() / 1000f).ToArray();
            var button = new XrButton3D
            {
                Size = new Vector2(r[2] - r[0], r[3] - r[1]), Position = new Vector3((r[0] + r[2]) / 2, (r[1] + r[3]) / 2, 0),
                Enabled = !b.TryGetProperty("enabled", out JsonElement e) || e.GetBoolean(), Sounds = false,
            };
            int i = index++;
            button.Pressed += () => recorder.Clicked = i;
            group.AddChild(button);
        }
        group.AddChild(recorder);
        return group;
    }

    /// <summary>A hand menu with the scene's button count and scale (default profile); records shown, side and clicked per frame.</summary>
    private static Node3D BuildMenu(JsonElement scene, List<string> outputs)
    {
        int count = scene.GetProperty("buttonCount").GetInt32();
        var menu = new XrHandMenu
        {
            Commands = Enumerable.Range(0, count).Select(i => new XrCommand($"{i}", $"{i}")).ToArray(),
            MetresPerDp = scene.GetProperty("metresPerDp").GetSingle(),
            Profile = XrHandMenuProfile.Default,
        };
        var recorder = new ClickRecorder(outputs) { Describe = c => $"{(menu.IsShown ? "true" : "false")} {(menu.Side is HandSide h ? $"\"{h.ToString().ToLowerInvariant()}\"" : "null")} {c}" };
        menu.CommandClicked += id => recorder.Clicked = int.Parse(id);
        var root = new Node3D();
        root.AddChild(menu);
        root.AddChild(recorder);
        return root;
    }

    /// <summary>A group at the scene's panel pose and a far pointer for <paramref name="side"/>; records pinching and clicked per frame.</summary>
    private static Node3D BuildFar(JsonElement scene, HandSide side, List<string> outputs)
    {
        Node3D group = BuildPanel(scene, outputs);
        // The case's press slop: the core's default (0) unless the scene sets one, not the node's 1 degree.
        float slop = scene.ValueKind == JsonValueKind.Object && scene.TryGetProperty("pressSlopDeg", out JsonElement s) ? (float)s.GetDouble() : 0f;
        var pointer = new XrFarPointer { Side = side, ShowRay = false, PressSlopDeg = slop };
        ClickRecorder recorder = group.GetChildren().OfType<ClickRecorder>().First();
        recorder.Describe = c => $"{(pointer.Result?.Pinching == true ? "true" : "false")} {(c == "null" ? "null" : $"[0,{c}]")}";
        var root = new Node3D();
        root.AddChild(group);
        root.AddChild(pointer);
        return root;
    }

    private static readonly string[] StickKeys = { "travelM", "deadZoneM", "crossConeX", "crossConeY", "smoothingHz", "lostGraceMs", "followHand" };

    private static Node3D BuildStick(JsonElement scene, JsonElement config, HandSide side, List<string> actual, List<Vector3> axes)
    {
        var stick = new XrPinchStick { Side = side, FollowCamera = false, ShowVisuals = false };
        if (config.ValueKind == JsonValueKind.Object)
        {
            foreach (JsonProperty p in config.EnumerateObject())
            {
                switch (p.Name)
                {
                    case "travelM": stick.TravelM = p.Value.GetSingle(); break;
                    case "deadZoneM": stick.DeadZoneM = p.Value.GetSingle(); break;
                    case "crossConeX": stick.CrossConeX = p.Value.GetSingle(); break;
                    case "crossConeY": stick.CrossConeY = p.Value.GetSingle(); break;
                    case "smoothingHz": stick.SmoothingHz = p.Value.GetSingle(); break;
                    case "lostGraceMs": stick.LostGraceMs = p.Value.GetInt64(); break;
                    case "followHand": stick.FollowHand = p.Value.GetBoolean(); break;
                }
            }
        }
        if (scene.ValueKind == JsonValueKind.Object && scene.TryGetProperty("frame", out JsonElement frame)) stick.Transform = new Transform3D(ScenePose(frame).Basis, Vector3.Zero);
        var root = new Node3D();
        root.AddChild(stick);
        root.AddChild(new StickRecorder(stick, actual, axes));
        return root;
    }
}

/// <summary>Writes the clicked button index (or null) once per frame, after the buttons.</summary>
public partial class ClickRecorder : Node
{
    private readonly List<string> outputs;

    /// <summary>The button clicked in this frame, set by the buttons' signal.</summary>
    public int? Clicked;

    /// <summary>Formats a frame's output from the clicked index text (default: the index text itself).</summary>
    public System.Func<string, string> Describe = c => c;

    /// <summary>A recorder appending to <paramref name="outputs"/>.</summary>
    public ClickRecorder(List<string> outputs)
    {
        this.outputs = outputs;
        ProcessPriority = 100;
    }

    /// <summary>For the engine.</summary>
    public ClickRecorder() : this(new List<string>()) { }

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        outputs.Add(Describe(Clicked?.ToString() ?? "null"));
        Clicked = null;
    }
}

/// <summary>Writes the stick's active flag and axes once per frame, after the stick.</summary>
public partial class StickRecorder : Node
{
    private readonly XrPinchStick? stick;
    private readonly List<string> actual;
    private readonly List<Vector3> axes;

    /// <summary>A recorder of <paramref name="stick"/> appending to <paramref name="actual"/> and <paramref name="axes"/>.</summary>
    public StickRecorder(XrPinchStick stick, List<string> actual, List<Vector3> axes)
    {
        this.stick = stick;
        this.actual = actual;
        this.axes = axes;
        ProcessPriority = 100;
    }

    /// <summary>For the engine.</summary>
    public StickRecorder() : this(null!, new List<string>(), new List<Vector3>()) { }

    /// <inheritdoc />
    public override void _Process(double delta)
    {
        actual.Add(stick?.Active == true ? "true" : "false");
        axes.Add(stick?.Axes ?? Vector3.Zero);
    }
}
