// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Linq;
using System.Text.Json;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;

namespace DataMesh.Xr.Tests.Conformance;

/// <summary>
/// A script subject (conformance/README.md, "Script cases"): the scenario has <c>"recording": null</c> and a
/// <c>script</c> of steps, each with a <c>t</c>; one output line per step. Every output key is discrete.
/// </summary>
internal abstract class ScriptSubject
{
    /// <summary>The output keys, besides <c>i</c> and <c>t</c>.</summary>
    public abstract string[] Keys { get; }

    /// <summary>Runs one step at <paramref name="timeMs"/> and returns the output keys.</summary>
    public abstract Dictionary<string, object?> Step(JsonElement step, long timeMs);

    /// <summary>The script subject named <paramref name="name"/>, or null when it is not one this plugin implements.</summary>
    public static ScriptSubject? Create(string name, JsonElement scenario)
    {
        JsonElement config = scenario.TryGetProperty("config", out JsonElement c) ? c : default;
        return name switch
        {
            "input-modality" => new ModalitySubject(config),
            "input-arbiter" => new ArbiterSubject(config),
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
