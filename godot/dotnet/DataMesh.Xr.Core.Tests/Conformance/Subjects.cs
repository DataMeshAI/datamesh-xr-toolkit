// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using System.Text.Json;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using DataMesh.Xr.Kit.Game;
using DataMesh.Xr.Recording;
using DataMesh.Xr.Solvers.Manipulation;

namespace DataMesh.Xr.Tests.Conformance;

/// <summary>
/// One conformance subject (see conformance/README.md, "Subjects"): built from the scenario, fed one frame at a time,
/// and producing the keys of an expected line. Discrete values are bool, int?, string or string[]; continuous values
/// are float, float[] (a list or a vector) or null.
/// </summary>
internal abstract class Subject
{
    /// <summary>Keys compared exactly.</summary>
    public abstract string[] DiscreteKeys { get; }

    /// <summary>Keys compared within the tolerance.</summary>
    public abstract string[] ContinuousKeys { get; }

    /// <summary>Feeds one frame (positions in metres, time from the frame) and returns the output keys.</summary>
    public abstract Dictionary<string, object?> Step(HandsFrame frame);

    /// <summary>The subject named <paramref name="name"/>, or null when this plugin does not implement it.</summary>
    public static Subject? Create(string name, JsonElement scenario)
    {
        JsonElement config = scenario.TryGetProperty("config", out JsonElement c) ? c : default;
        JsonElement scene = scenario.TryGetProperty("scene", out JsonElement s) ? s : default;
        HandSide? side = scenario.TryGetProperty("hand", out JsonElement h) && h.ValueKind == JsonValueKind.String
            ? h.GetString() switch
            {
                "left" => HandSide.Left,
                "right" => HandSide.Right,
                var other => throw new FormatException($"unknown hand \"{other}\""),
            }
            : null;
        HandSide Hand() => side ?? throw new FormatException($"subject {name} needs \"hand\"");
        return name switch
        {
            "pinch" => new PinchSubject(config),
            "poke" => new PokeSubject(Hand(), config, scene),
            "pinch-drag-stick" => new StickSubject(Hand(), config, scene),
            "tracking-grace" => new GraceSubject(Hand(), config),
            "hold" => new HoldSubject(Hand(), config),
            "poke-or-pinch" => new PokeOrPinchSubject(Hand(), config, scene),
            "palm-up" => new PalmUpSubject(config),
            "hand-menu" => new HandMenuSubject(config, scene),
            "far-pointer" => new FarPointerSubject(Hand(), config, scene),
            "object-manipulation" => new ManipulationSubject(config, scene),
            "flight-sticks" => new FlightSticksSubject(config, scene),
            _ => null,
        };
    }

    protected static Pose3 ScenePose(JsonElement scene, string key, bool required = true)
    {
        JsonElement v = scene.ValueKind == JsonValueKind.Object && scene.TryGetProperty(key, out JsonElement p) ? p : default;
        Pose3? pose = HandRecordingFormat.ParsePose(v, "scene." + key);
        if (pose == null && required) throw new FormatException($"scene has no \"{key}\"");
        return pose ?? Pose3.Identity;
    }

    protected static PokeButton[] SceneButtons(JsonElement scene)
    {
        if (scene.ValueKind != JsonValueKind.Object || !scene.TryGetProperty("buttons", out JsonElement list))
            throw new FormatException("scene has no \"buttons\"");
        return list.EnumerateArray().Select(b =>
        {
            float[] r = b.GetProperty("rect").EnumerateArray().Select(e => (float)e.GetDouble()).ToArray();
            if (r.Length != 4) throw new FormatException("a button rect needs 4 numbers");
            bool enabled = !b.TryGetProperty("enabled", out JsonElement en) || en.GetBoolean();
            return new PokeButton(new RectM(r[0] / 1000f, r[1] / 1000f, r[2] / 1000f, r[3] / 1000f), enabled);
        }).ToArray();
    }

    protected static void NoConfig(JsonElement config, string subject)
    {
        if (config.ValueKind != JsonValueKind.Object) return;
        foreach (JsonProperty p in config.EnumerateObject()) throw new FormatException($"unknown config key \"{p.Name}\" for {subject}");
    }

    protected static double SceneNumber(JsonElement scene, string key) =>
        scene.ValueKind == JsonValueKind.Object && scene.TryGetProperty(key, out JsonElement v) ? v.GetDouble() : throw new FormatException($"scene has no \"{key}\"");

    protected static string? SideName(HandSide? side) => side switch { HandSide.Left => "left", HandSide.Right => "right", _ => null };

    protected static string[] Phases(IReadOnlyList<PressVisual> visuals) => visuals.Select(v => v.Phase.ToString().ToUpperInvariant()).ToArray();

    protected static float[] V(Vec3 v) => new[] { v.X, v.Y, v.Z };

    protected static void PokeKeys(Dictionary<string, object?> o, IReadOnlyList<PressVisual> visuals, int? clicked)
    {
        o["phase"] = visuals.Select(v => v.Phase.ToString().ToUpperInvariant()).ToArray();
        o["clicked"] = clicked;
        o["proximity"] = visuals.Select(v => v.Proximity).ToArray();
        o["depth"] = visuals.Select(v => v.Depth).ToArray();
    }
}

internal sealed class PinchSubject : Subject
{
    private readonly PinchRecognizer left, right;

    public PinchSubject(JsonElement config)
    {
        PinchConfig pinch = ConfigBinder.Bind<PinchConfig>(config, "adaptive");
        AdaptivePinchRelease? adaptive = config.ValueKind == JsonValueKind.Object && config.TryGetProperty("adaptive", out JsonElement a)
            && a.ValueKind != JsonValueKind.Null ? ConfigBinder.Bind<AdaptivePinchRelease>(a) : null;
        left = new PinchRecognizer(pinch, adaptive);
        right = new PinchRecognizer(pinch, adaptive);
    }

    public override string[] DiscreteKeys => new[] { "left", "right" };
    public override string[] ContinuousKeys => Array.Empty<string>();

    public override Dictionary<string, object?> Step(HandsFrame frame) => new()
    {
        ["left"] = left.Update(frame.Left),
        ["right"] = right.Update(frame.Right),
    };
}

internal sealed class PokeSubject : Subject
{
    private readonly HandSide side;
    private readonly Pose3 panel;
    private readonly PokeButton[] buttons;
    private readonly PokeStateMachine poke;

    public PokeSubject(HandSide side, JsonElement config, JsonElement scene)
    {
        this.side = side;
        panel = ScenePose(scene, "panel");
        buttons = SceneButtons(scene);
        poke = new PokeStateMachine(ConfigBinder.Bind<PokeConfig>(config));
    }

    public override string[] DiscreteKeys => new[] { "phase", "clicked" };
    public override string[] ContinuousKeys => new[] { "proximity", "depth" };

    public override Dictionary<string, object?> Step(HandsFrame frame)
    {
        Vec3? tip = HandFrame.Tip(frame.Hand(side)) is Vec3 t ? panel.InverseTransformPoint(t) : null;
        PokeResult r = poke.Update(tip, buttons, frame.TimeMs);
        var o = new Dictionary<string, object?>();
        PokeKeys(o, r.Visuals, r.Clicked);
        return o;
    }
}

internal sealed class StickSubject : Subject
{
    private readonly HandSide side;
    private readonly Pose3 frame;
    private readonly PinchDragStick stick;

    public StickSubject(HandSide side, JsonElement config, JsonElement scene)
    {
        this.side = side;
        frame = ScenePose(scene, "frame", required: false);
        stick = new PinchDragStick(ConfigBinder.Bind<PinchDragStickConfig>(config, "followHand"))
        {
            // A property of the stick, not of its config.
            FollowHand = config.ValueKind == JsonValueKind.Object && config.TryGetProperty("followHand", out JsonElement follow) && follow.GetBoolean(),
        };
    }

    public override string[] DiscreteKeys => new[] { "active" };
    public override string[] ContinuousKeys => new[] { "anchor", "offset", "axes" };

    public override Dictionary<string, object?> Step(HandsFrame f)
    {
        StickState s = stick.Update(f.Hand(side), f.TimeMs, frame);
        return new()
        {
            ["active"] = s.Active,
            ["anchor"] = s.Anchor is Vec3 a ? V(a) : null,
            ["offset"] = V(s.Offset),
            ["axes"] = V(s.Axes),
        };
    }
}

/// <summary>The game kit's two-hand flight sticks: <see cref="FlightSticks.Mode2Hands"/> with the overrides, on both hands.</summary>
internal sealed class FlightSticksSubject : Subject
{
    private readonly Pose3 leftFrame, rightFrame;
    private readonly FlightSticks sticks;

    public FlightSticksSubject(JsonElement config, JsonElement scene)
    {
        leftFrame = ScenePose(scene, "leftFrame", required: false);
        rightFrame = ScenePose(scene, "rightFrame", required: false);
        sticks = new FlightSticks(ConfigBinder.Bind<FlightSticksConfig>(config));
    }

    public override string[] DiscreteKeys => new[] { "left", "right" };
    public override string[] ContinuousKeys => new[] { "throttle", "yaw", "pitch", "roll" };

    public override Dictionary<string, object?> Step(HandsFrame f)
    {
        FlightAxes a = sticks.Update(f, leftFrame, rightFrame);
        return new()
        {
            ["left"] = a.LeftActive,
            ["right"] = a.RightActive,
            ["throttle"] = a.Throttle,
            ["yaw"] = a.Yaw,
            ["pitch"] = a.Pitch,
            ["roll"] = a.Roll,
        };
    }
}

internal sealed class GraceSubject : Subject
{
    private readonly HandSide side;
    private readonly TrackingGrace grace;

    public GraceSubject(HandSide side, JsonElement config)
    {
        this.side = side;
        long graceMs = 300L;
        if (config.ValueKind == JsonValueKind.Object)
        {
            foreach (JsonProperty p in config.EnumerateObject())
            {
                if (p.Name != "graceMs") throw new FormatException($"unknown config key \"{p.Name}\" for TrackingGrace");
                graceMs = (long)p.Value.GetDouble();
            }
        }
        grace = new TrackingGrace(graceMs);
    }

    public override string[] DiscreteKeys => new[] { "tracked" };
    public override string[] ContinuousKeys => Array.Empty<string>();

    public override Dictionary<string, object?> Step(HandsFrame f) =>
        new() { ["tracked"] = grace.Update(HandFrame.IsTracked(f.Hand(side)), f.TimeMs) };
}

internal sealed class HoldSubject : Subject
{
    private readonly HandSide side;
    private readonly PinchRecognizer pinch;
    private readonly HoldToConfirm hold;

    public HoldSubject(HandSide side, JsonElement config)
    {
        this.side = side;
        hold = new HoldToConfirm(ConfigBinder.Bind<HoldConfig>(config, "pinch"));
        JsonElement p = config.ValueKind == JsonValueKind.Object && config.TryGetProperty("pinch", out JsonElement e) ? e : default;
        pinch = new PinchRecognizer(ConfigBinder.Bind<PinchConfig>(p));
    }

    public override string[] DiscreteKeys => new[] { "pressed", "fired" };
    public override string[] ContinuousKeys => new[] { "progress" };

    public override Dictionary<string, object?> Step(HandsFrame f)
    {
        bool pressed = pinch.Update(f.Hand(side));
        HoldState s = hold.Update(pressed, f.TimeMs);
        return new() { ["pressed"] = pressed, ["fired"] = s.Fired, ["progress"] = s.Progress };
    }
}

internal sealed class PokeOrPinchSubject : Subject
{
    private readonly HandSide side;
    private readonly Pose3 panel;
    private readonly PokeButton[] buttons;
    private readonly PokeOrPinchButtons subject;

    public PokeOrPinchSubject(HandSide side, JsonElement config, JsonElement scene)
    {
        this.side = side;
        panel = ScenePose(scene, "panel");
        buttons = SceneButtons(scene);
        if (config.ValueKind == JsonValueKind.Object)
        {
            foreach (JsonProperty p in config.EnumerateObject())
            {
                if (p.Name != "poke" && p.Name != "nearPinch") throw new FormatException($"unknown config key \"{p.Name}\" for poke-or-pinch");
            }
        }
        JsonElement Sub(string key) => config.ValueKind == JsonValueKind.Object && config.TryGetProperty(key, out JsonElement e) ? e : default;
        subject = new PokeOrPinchButtons(ConfigBinder.Bind<PokeConfig>(Sub("poke")), ConfigBinder.Bind<NearPinchConfig>(Sub("nearPinch")));
    }

    public override string[] DiscreteKeys => new[] { "phase", "clicked", "pressed", "aimed" };
    public override string[] ContinuousKeys => new[] { "proximity", "depth" };

    public override Dictionary<string, object?> Step(HandsFrame f)
    {
        PokeOrPinchResult r = subject.Update(f.Hand(side), panel, buttons, f.TimeMs);
        var o = new Dictionary<string, object?>();
        PokeKeys(o, r.Visuals, r.Clicked);
        o["pressed"] = r.Pressed;
        o["aimed"] = r.Aimed;
        return o;
    }
}

internal sealed class PalmUpSubject : Subject
{
    private readonly PalmUpRecognizer recognizer;

    public PalmUpSubject(JsonElement config) => recognizer = new PalmUpRecognizer(ConfigBinder.Bind<PalmUpConfig>(config));

    public override string[] DiscreteKeys => new[] { "shown", "side" };
    public override string[] ContinuousKeys => Array.Empty<string>();

    public override Dictionary<string, object?> Step(HandsFrame f)
    {
        PalmUpState s = recognizer.Update(f);
        return new() { ["shown"] = s.Shown, ["side"] = SideName(s.Side) };
    }
}

internal sealed class HandMenuSubject : Subject
{
    private readonly HandMenuEngine engine = new();
    private readonly int count;
    private readonly float metresPerDp;

    public HandMenuSubject(JsonElement config, JsonElement scene)
    {
        NoConfig(config, "hand-menu");
        count = (int)SceneNumber(scene, "buttonCount");
        metresPerDp = (float)SceneNumber(scene, "metresPerDp");
    }

    public override string[] DiscreteKeys => new[] { "shown", "side", "clicked", "phase" };
    public override string[] ContinuousKeys => new[] { "position" };

    public override Dictionary<string, object?> Step(HandsFrame f)
    {
        HandMenuEngine.HandMenuState m = engine.Update(f, count, _ => true, metresPerDp);
        return new()
        {
            ["shown"] = m.Shown,
            ["side"] = SideName(m.Side),
            ["clicked"] = m.Clicked,
            ["phase"] = Phases(m.Visuals),
            ["position"] = m.Pose is Pose3 p ? V(p.Position) : null,
        };
    }
}

internal sealed class FarPointerSubject : Subject
{
    private readonly HandSide side;
    private readonly FarTarget[] targets;
    private readonly FarPointer pointer = new();

    public FarPointerSubject(HandSide side, JsonElement config, JsonElement scene)
    {
        NoConfig(config, "far-pointer");
        this.side = side;
        targets = new[] { new FarTarget(ScenePose(scene, "panel"), SceneButtons(scene)) };
        foreach (JsonProperty p in scene.EnumerateObject())
        {
            if (p.Name is not ("panel" or "buttons" or "pressSlopDeg")) throw new FormatException($"unknown scene key \"{p.Name}\"");
        }
        if (scene.TryGetProperty("pressSlopDeg", out JsonElement slop)) pointer.PressSlopDeg = (float)slop.GetDouble();
    }

    public override string[] DiscreteKeys => new[] { "pinching", "clicked", "phase" };
    public override string[] ContinuousKeys => Array.Empty<string>();

    public override Dictionary<string, object?> Step(HandsFrame f)
    {
        FarPointerResult r = pointer.Update(f.Hand(side), f.Head, targets, f.TimeMs);
        return new()
        {
            ["pinching"] = r.Pinching,
            ["clicked"] = r.Clicked is { } c ? new[] { c.Target, c.Button } : null,
            ["phase"] = Phases(r.Targets[0].Visuals),
        };
    }
}

internal sealed class ManipulationSubject : Subject
{
    private readonly ObjectManipulator manipulator;

    public ManipulationSubject(JsonElement config, JsonElement scene)
    {
        if (scene.ValueKind != JsonValueKind.Object) throw new FormatException("object-manipulation needs a scene");
        foreach (JsonProperty p in scene.EnumerateObject())
        {
            if (p.Name is not ("pose" or "halfExtents" or "constraints" or "bounds" or "smoothing" or "rayPaddingDeg" or "farGrabGraceMs" or "farGrabGraceDeg")) throw new FormatException($"unknown scene key \"{p.Name}\"");
        }
        float[] h = scene.GetProperty("halfExtents").EnumerateArray().Select(e => (float)e.GetDouble() / 1000f).ToArray();
        if (h.Length != 3) throw new FormatException("halfExtents needs 3 numbers");
        manipulator = new ObjectManipulator(new ManipulationTransform(ScenePose(scene, "pose"), 1f), new Vec3(h[0], h[1], h[2]),
            ConfigBinder.Bind<ObjectManipulatorConfig>(config));
        if (scene.TryGetProperty("constraints", out JsonElement list))
            manipulator.TransformConstraints = list.EnumerateArray().Select(Constraint).ToArray();
        if (scene.TryGetProperty("bounds", out JsonElement b) && b.GetBoolean()) manipulator.Bounds = new BoundsControl { Visible = true };
        if (scene.TryGetProperty("smoothing", out JsonElement sm) && sm.ValueKind != JsonValueKind.Null)
            manipulator.Smoothing = ConfigBinder.Bind<ManipulationSmoothing>(sm);
        if (scene.TryGetProperty("rayPaddingDeg", out JsonElement pad)) manipulator.RayPaddingDeg = (float)pad.GetDouble();
        if (scene.TryGetProperty("farGrabGraceMs", out JsonElement graceMs)) manipulator.FarGrabGraceMs = (long)graceMs.GetDouble();
        if (scene.TryGetProperty("farGrabGraceDeg", out JsonElement graceDeg)) manipulator.FarGrabGraceDeg = (float)graceDeg.GetDouble();
    }

    /// <summary>A scene constraint: an object with one key, the Kotlin TransformConstraints factory name, and its arguments.</summary>
    private static TransformConstraint Constraint(JsonElement o)
    {
        JsonProperty[] entries = o.EnumerateObject().ToArray();
        if (entries.Length != 1) throw new FormatException("a constraint is an object with one key");
        string name = entries[0].Name;
        JsonElement args = entries[0].Value;
        bool[] Axes()
        {
            JsonElement[] a = args.EnumerateArray().ToArray();
            if (!(a.Length == 3 || (a.Length == 4 && name == "moveAxes"))) throw new FormatException($"{name} takes [x, y, z]");
            return a.Take(3).Select(e => e.GetBoolean()).ToArray();
        }
        bool Flag(string key, bool fallback, params string[] keys)
        {
            if (args.ValueKind != JsonValueKind.Object) return fallback;
            foreach (JsonProperty p in args.EnumerateObject())
                if (Array.IndexOf(keys, p.Name) < 0) throw new FormatException($"unknown key \"{p.Name}\" for {name}");
            return args.TryGetProperty(key, out JsonElement v) ? v.GetBoolean() : fallback;
        }
        void NoArgs()
        {
            if (args.ValueKind == JsonValueKind.Object && args.EnumerateObject().Any()) throw new FormatException($"{name} takes no arguments");
        }
        switch (name)
        {
            case "moveAxes":
            {
                bool[] a = Axes();
                JsonElement[] all = args.EnumerateArray().ToArray();
                ConstraintSpace space = all.Length < 4 ? ConstraintSpace.World : all[3].GetString() switch
                {
                    "world" => ConstraintSpace.World,
                    "local" => ConstraintSpace.Local,
                    var other => throw new FormatException($"unknown moveAxes space \"{other}\""),
                };
                return TransformConstraints.MoveAxes(a[0], a[1], a[2], space);
            }
            case "rotationAxes":
            {
                bool[] a = Axes();
                return TransformConstraints.RotationAxes(a[0], a[1], a[2]);
            }
            case "faceUser":
                return TransformConstraints.FaceUser(Flag("yawOnly", true, "yawOnly", "back"), Flag("back", false, "yawOnly", "back"));
            case "fixedDistance": NoArgs(); return TransformConstraints.FixedDistance();
            case "fixedRotationToUser": NoArgs(); return TransformConstraints.FixedRotationToUser();
            case "fixedRotationToWorld": NoArgs(); return TransformConstraints.FixedRotationToWorld();
            case "onlyIn":
            {
                var phases = new HashSet<ManipulationPhase>(args.GetProperty("phases").EnumerateArray().Select(e => ParsePhase(e.GetString())));
                return TransformConstraints.OnlyIn(phases, Constraint(args.GetProperty("constraint")));
            }
            default: throw new FormatException($"unknown constraint \"{name}\"");
        }
    }

    /// <summary>The Kotlin name of a phase (IDLE, NEAR, FAR, TWO_HANDED, HANDLE).</summary>
    internal static string PhaseName(ManipulationPhase p) => p switch
    {
        ManipulationPhase.Idle => "IDLE",
        ManipulationPhase.Near => "NEAR",
        ManipulationPhase.Far => "FAR",
        ManipulationPhase.TwoHanded => "TWO_HANDED",
        ManipulationPhase.Handle => "HANDLE",
        _ => throw new ArgumentOutOfRangeException(nameof(p)),
    };

    private static ManipulationPhase ParsePhase(string? name) =>
        Enum.GetValues<ManipulationPhase>().FirstOrDefault(p => PhaseName(p) == name, (ManipulationPhase)(-1)) is var p && (int)p >= 0
            ? p : throw new FormatException($"unknown phase \"{name}\"");

    public override string[] DiscreteKeys => new[] { "phase" };
    public override string[] ContinuousKeys => new[] { "position", "rotation", "scale" };

    public override Dictionary<string, object?> Step(HandsFrame f)
    {
        ManipulationState st = manipulator.Update(f);
        Pose3 p = st.Transform.Pose;
        return new()
        {
            ["phase"] = PhaseName(st.Phase),
            ["position"] = V(p.Position),
            ["rotation"] = new[] { p.Rotation.X, p.Rotation.Y, p.Rotation.Z, p.Rotation.W },
            ["scale"] = st.Transform.Scale,
        };
    }
}
