// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using System.Text.Json;
using DataMesh.Xr.Entity;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using DataMesh.Xr.Solvers;

namespace DataMesh.Xr.Tests.Conformance;

/// <summary>
/// A script subject (conformance/README.md, "Script cases"): the scenario has <c>"recording": null</c> and a
/// <c>script</c> of steps, each with a <c>t</c>; one output line per step. Every output key is discrete, except the
/// subject's <see cref="ContinuousKeys"/>.
/// </summary>
internal abstract class ScriptSubject
{
    /// <summary>The output keys, besides <c>i</c> and <c>t</c>.</summary>
    public abstract string[] Keys { get; }

    /// <summary>The keys of <see cref="Keys"/> that hold continuous values (floats), compared within the tolerance.</summary>
    public virtual string[] ContinuousKeys => Array.Empty<string>();

    /// <summary>Runs one step at <paramref name="timeMs"/> and returns the output keys.</summary>
    public abstract Dictionary<string, object?> Step(JsonElement step, long timeMs);

    /// <summary>
    /// The script subject named <paramref name="name"/>, or null when it is not one this plugin implements;
    /// <paramref name="dir"/> is the expected file's directory, which steps that read inputs resolve against.
    /// </summary>
    public static ScriptSubject? Create(string name, JsonElement scenario, string dir)
    {
        JsonElement config = scenario.TryGetProperty("config", out JsonElement c) ? c : default;
        return name switch
        {
            "input-modality" => new ModalitySubject(config),
            "input-arbiter" => new ArbiterSubject(config),
            "anchor-arrow" => new AnchorArrowSubject(config),
            "beside-anchor" => new BesideAnchorSubject(config),
            ViewTransitionSubject.SubjectName => new ViewTransitionSubject(config, dir),
            _ => null,
        };
    }

    /// <summary>The Kotlin enum names of <see cref="InputModality"/> (<c>HAND_POKE</c>), in both directions.</summary>
    internal static readonly IReadOnlyDictionary<string, InputModality> Modalities = new Dictionary<string, InputModality>
    {
        ["HAND_POKE"] = InputModality.HandPoke, ["HAND_RAYCAST"] = InputModality.HandRaycast, ["GAZE_PINCH"] = InputModality.GazePinch,
        ["CONTROLLER"] = InputModality.Controller, ["MOUSE"] = InputModality.Mouse, ["SURFACE_TOUCH"] = InputModality.SurfaceTouch,
        ["FOCUS"] = InputModality.Focus, ["VOICE"] = InputModality.Voice, ["GAZE_DWELL"] = InputModality.GazeDwell,
    };

    protected static InputModality Modality(JsonElement v) =>
        Modalities.TryGetValue(v.GetString() ?? "", out InputModality m) ? m : throw new FormatException($"unknown modality {v.GetRawText()}");

    protected static string? Name(InputModality? m) => m == null ? null : Modalities.First(p => p.Value == m).Key;
}

internal sealed class ModalitySubject : ScriptSubject
{
    private readonly InputModalityTracker tracker;
    private long now;

    public ModalitySubject(JsonElement config)
    {
        ModalityConfig c = ConfigBinder.Bind<ModalityConfig>(config, "enabled");
        if (config.ValueKind == JsonValueKind.Object && config.TryGetProperty("enabled", out JsonElement e))
            c = c with { Enabled = e.EnumerateArray().Select(Modality).ToHashSet() };
        tracker = new InputModalityTracker(c, () => now);
    }

    public override string[] Keys { get; } = { "active" };

    public override Dictionary<string, object?> Step(JsonElement step, long timeMs)
    {
        now = timeMs;
        if (step.TryGetProperty("report", out JsonElement r)) tracker.Report(Modality(r));
        else if (step.TryGetProperty("override", out JsonElement o)) tracker.Override(o.ValueKind == JsonValueKind.Null ? null : Modality(o));
        else throw new FormatException($"unknown step {step.GetRawText()}");
        return new Dictionary<string, object?> { ["active"] = Name(tracker.Active) };
    }
}

internal sealed class ArbiterSubject : ScriptSubject
{
    private static readonly IReadOnlyDictionary<HandJoint, Geometry.Pose3> NoJoints = new Dictionary<HandJoint, Geometry.Pose3>();
    private readonly InputArbiter arbiter = new();
    private readonly HandsFrame frame = new(new HandFrame(HandSide.Left, true, NoJoints), new HandFrame(HandSide.Right, true, NoJoints));

    public ArbiterSubject(JsonElement config)
    {
        if (config.ValueKind != JsonValueKind.Object) return;
        foreach (JsonProperty p in config.EnumerateObject()) throw new FormatException($"unknown config key \"{p.Name}\" for input-arbiter");
    }

    public override string[] Keys { get; } = { "result", "left", "right" };

    private static HandSide Side(JsonElement o) => o.GetProperty("side").GetString() switch
    {
        "left" => HandSide.Left,
        "right" => HandSide.Right,
        var other => throw new FormatException($"unknown hand \"{other}\""),
    };

    public override Dictionary<string, object?> Step(JsonElement step, long timeMs)
    {
        object? result;
        if (step.TryGetProperty("claim", out JsonElement c))
        {
            bool engaged = c.TryGetProperty("engaged", out JsonElement e) && e.GetBoolean();
            result = arbiter.Claim(Side(c), c.GetProperty("owner").GetString()!, c.GetProperty("priority").GetInt32(),
                (float)c.GetProperty("distanceM").GetDouble(), engaged);
        }
        else if (step.TryGetProperty("release", out JsonElement r))
        {
            arbiter.Release(Side(r), r.GetProperty("owner").GetString()!);
            result = null;
        }
        else if (step.TryGetProperty("frameFor", out JsonElement f))
        {
            HandsFrame seen = arbiter.FrameFor(f.GetString()!, frame);
            var sides = new List<string>();
            if (seen.Left != null) sides.Add("left");
            if (seen.Right != null) sides.Add("right");
            result = sides.ToArray();
        }
        else if (step.TryGetProperty("reset", out JsonElement z) && z.GetBoolean())
        {
            arbiter.Reset();
            result = null;
        }
        else throw new FormatException($"unknown step {step.GetRawText()}");
        return new Dictionary<string, object?>
        {
            ["result"] = result,
            ["left"] = (string?)arbiter.Owner(HandSide.Left),
            ["right"] = (string?)arbiter.Owner(HandSide.Right),
        };
    }
}

/// <summary>
/// <c>anchor-arrow</c>: the edge arrow (<see cref="EntityIndicator"/>) and the highlight decision
/// (<see cref="EntityHighlight"/>) for a scripted head and fix.
/// </summary>
internal sealed class AnchorArrowSubject : ScriptSubject
{
    /// <summary>The eye of the steps' head, metres.</summary>
    internal static readonly Vec3 Eye = new(0f, 1.6f, 0f);

    private static readonly IReadOnlyDictionary<string, HighlightStyle> Styles = new Dictionary<string, HighlightStyle>
    {
        ["OUTLINE"] = HighlightStyle.Outline, ["GLOW"] = HighlightStyle.Glow, ["NONE"] = HighlightStyle.None,
    };

    internal static readonly IReadOnlyDictionary<string, FixConfidence> Confidences = new Dictionary<string, FixConfidence>
    {
        ["LOCKED"] = FixConfidence.Locked, ["APPROXIMATE"] = FixConfidence.Approximate, ["LOST"] = FixConfidence.Lost,
    };

    private readonly EntityIndicator arrow;
    private readonly HighlightStyle style = HighlightStyle.Outline;

    public AnchorArrowSubject(JsonElement config)
    {
        arrow = new EntityIndicator(ConfigBinder.Bind<DirectionalIndicatorConfig>(config, "highlight"));
        if (config.ValueKind == JsonValueKind.Object && config.TryGetProperty("highlight", out JsonElement h))
            style = Styles.TryGetValue(h.GetString() ?? "", out HighlightStyle s) ? s : throw new FormatException($"unknown highlight {h.GetRawText()}");
    }

    public override string[] Keys { get; } = { "arrow", "x", "y", "rotationDeg", "highlight" };

    public override string[] ContinuousKeys { get; } = { "x", "y", "rotationDeg" };

    /// <summary>Kotlin's <c>Quat.axisAngle</c> for a unit axis: sin and cos through double (the core's uses MathF), so the head is the same to the bit.</summary>
    internal static Quat AxisAngle(Vec3 axis, float radians)
    {
        float s = KMath.Sin(radians / 2), c = KMath.Cos(radians / 2);
        return new Quat(axis.X * s, axis.Y * s, axis.Z * s, c);
    }

    public override Dictionary<string, object?> Step(JsonElement step, long timeMs)
    {
        if (!step.TryGetProperty("head", out JsonElement h)) throw new FormatException($"step {step.GetRawText()} has no \"head\"");
        float yaw = KMath.Rad((float)h.GetProperty("yawDeg").GetDouble());
        float pitch = KMath.Rad(h.TryGetProperty("pitchDeg", out JsonElement pe) ? (float)pe.GetDouble() : 0f);
        var head = new Pose3(Eye, AxisAngle(Vec3.Up, yaw) * AxisAngle(Vec3.Right, pitch));
        if (!step.TryGetProperty("fix", out JsonElement f)) throw new FormatException($"step {step.GetRawText()} has no \"fix\"");
        EntityFix? fix = null;
        if (f.ValueKind != JsonValueKind.Null)
        {
            float[] p = f.GetProperty("position").EnumerateArray().Select(v => (float)v.GetDouble()).ToArray();
            string name = f.GetProperty("confidence").GetString() ?? "";
            FixConfidence c = Confidences.TryGetValue(name, out FixConfidence cc) ? cc : throw new FormatException($"unknown confidence \"{name}\"");
            fix = c == FixConfidence.Lost ? EntityFix.Lost(0) : new EntityFix(new Pose3(new Vec3(p[0], p[1], p[2])), null, c, 0);
        }
        IndicatorState state = arrow.Update(head, fix);
        EntityHighlight hl = EntityHighlight.Of(style, fix);
        return new Dictionary<string, object?>
        {
            ["arrow"] = state.OutOfView,
            ["x"] = state.X,
            ["y"] = state.Y,
            ["rotationDeg"] = state.RotationDeg,
            ["highlight"] = !hl.Visible ? "HIDDEN" : hl.Dashed ? "DASHED" : "SOLID",
        };
    }
}

/// <summary>
/// <c>beside-anchor</c>: a card beside the entity with a new <see cref="BesideAnchor"/> for each step (no side memory),
/// as the renderer's slot poses use it. The limits keys set the two angles by <see cref="BesideAnchorConfig.HalfLimitDeg"/>.
/// </summary>
internal sealed class BesideAnchorSubject : ScriptSubject
{
    private static readonly string[] Known =
    {
        "gapDeg", "minDistanceM", "maxDistanceM", "maxYawFromGazeDeg", "preferRight", "defaultExtentM", "maxPitchFromGazeDeg",
        "fovHDeg", "fovVDeg", "viewBudgetHDeg", "viewBudgetVDeg",
    };

    private readonly BesideAnchorConfig config;

    public BesideAnchorSubject(JsonElement c)
    {
        var d = new BesideAnchorConfig();
        if (c.ValueKind == JsonValueKind.Object)
            foreach (JsonProperty p in c.EnumerateObject())
                if (Array.IndexOf(Known, p.Name) < 0) throw new FormatException($"unknown config key \"{p.Name}\" for beside-anchor");
        bool Has(string k, out JsonElement v)
        {
            v = default;
            return c.ValueKind == JsonValueKind.Object && c.TryGetProperty(k, out v) && v.ValueKind != JsonValueKind.Null;
        }
        float F(string k, float def) => Has(k, out JsonElement v) ? (float)v.GetDouble() : def;
        double? D(string k) => Has(k, out JsonElement v) ? v.GetDouble() : null;
        float yaw = D("viewBudgetHDeg") is double bh ? BesideAnchorConfig.HalfLimitDeg(D("fovHDeg"), bh) : F("maxYawFromGazeDeg", d.MaxYawFromGazeDeg);
        float pitch = D("viewBudgetVDeg") is double bv ? BesideAnchorConfig.HalfLimitDeg(D("fovVDeg"), bv) : F("maxPitchFromGazeDeg", d.MaxPitchFromGazeDeg);
        config = new BesideAnchorConfig(F("gapDeg", d.GapDeg), F("minDistanceM", d.MinDistanceM), F("maxDistanceM", d.MaxDistanceM), yaw,
            Has("preferRight", out JsonElement pr) ? pr.GetBoolean() : d.PreferRight, F("defaultExtentM", d.DefaultExtentM), pitch);
    }

    public override string[] Keys { get; } = { "placed", "x", "y", "z", "onRight", "fallbackToRow" };

    public override string[] ContinuousKeys { get; } = { "x", "y", "z" };

    private static float[] Floats(JsonElement v) => v.EnumerateArray().Select(x => (float)x.GetDouble()).ToArray();

    public override Dictionary<string, object?> Step(JsonElement step, long timeMs)
    {
        if (!step.TryGetProperty("head", out JsonElement h)) throw new FormatException($"step {step.GetRawText()} has no \"head\"");
        float yaw = KMath.Rad((float)h.GetProperty("yawDeg").GetDouble());
        float pitch = KMath.Rad(h.TryGetProperty("pitchDeg", out JsonElement pe) ? (float)pe.GetDouble() : 0f);
        var head = new Pose3(AnchorArrowSubject.Eye, AnchorArrowSubject.AxisAngle(Vec3.Up, yaw) * AnchorArrowSubject.AxisAngle(Vec3.Right, pitch));
        if (!step.TryGetProperty("fix", out JsonElement f)) throw new FormatException($"step {step.GetRawText()} has no \"fix\"");
        EntityFix? fix = null;
        if (f.ValueKind != JsonValueKind.Null)
        {
            float[] p = Floats(f.GetProperty("position"));
            float[]? e = f.TryGetProperty("extent", out JsonElement ee) && ee.ValueKind != JsonValueKind.Null ? Floats(ee) : null;
            string name = f.GetProperty("confidence").GetString() ?? "";
            FixConfidence c = AnchorArrowSubject.Confidences.TryGetValue(name, out FixConfidence cc) ? cc : throw new FormatException($"unknown confidence \"{name}\"");
            fix = c == FixConfidence.Lost ? EntityFix.Lost(0) : new EntityFix(new Pose3(new Vec3(p[0], p[1], p[2])), e == null ? null : new Vec3(e[0], e[1], e[2]), c, 0);
        }
        if (!step.TryGetProperty("card", out JsonElement card)) throw new FormatException($"step {step.GetRawText()} has no \"card\"");
        var solver = new BesideAnchor(config);
        Pose3? pose = fix == null ? null : solver.Update(head, fix, (float)card.GetProperty("widthM").GetDouble(), (float)card.GetProperty("heightM").GetDouble());
        Vec3 at = pose?.Position ?? Vec3.Zero;
        return new Dictionary<string, object?>
        {
            ["placed"] = pose != null,
            ["x"] = at.X,
            ["y"] = at.Y,
            ["z"] = at.Z,
            ["onRight"] = pose != null && solver.OnRight,
            ["fallbackToRow"] = pose != null && !solver.Fits,
        };
    }
}
