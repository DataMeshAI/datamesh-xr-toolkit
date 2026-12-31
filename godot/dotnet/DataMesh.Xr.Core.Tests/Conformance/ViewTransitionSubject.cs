// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text.Json;
using DataMesh.Xr.Input;
using DataMesh.Xr.Interaction;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;

namespace DataMesh.Xr.Tests.Conformance;

/// <summary>
/// The <c>view-transition</c> script subject (conformance/README.md, "View transition cases"): a hand presses on one
/// view, a new view is submitted, the hand lets go, and nothing fires on the new view.
/// </summary>
internal sealed class ViewTransitionSubject : ScriptSubject
{
    public const string SubjectName = "view-transition";

    /// <summary>An engine of one shown view, compared by identity: the same description shown again is another owner.</summary>
    private sealed class Owner
    {
        public Owner(string view) => View = view;

        public string View { get; }
    }

    private readonly string dir;
    private readonly long armDelayMs = 250;
    private readonly InputArbiter arbiter = new();
    private readonly XrUiViewTransition transition;
    private readonly Dictionary<string, XrUiDoc> docs = new(StringComparer.Ordinal);
    private readonly string?[] held = new string?[2];
    private XrUiDoc? pending;
    private Owner? owner;
    private IReadOnlySet<string> nodes = new HashSet<string>();
    private XrUiArmGate gate = new();

    public ViewTransitionSubject(JsonElement config, string dir)
    {
        this.dir = dir;
        long deferMaxMs = 2000, fadeMs = 200;
        double maxJumpDeg = 2.0;
        if (config.ValueKind == JsonValueKind.Object)
        {
            foreach (JsonProperty p in config.EnumerateObject())
            {
                switch (p.Name)
                {
                    case "deferMaxMs": deferMaxMs = p.Value.GetInt64(); break;
                    case "fadeMs": fadeMs = p.Value.GetInt64(); break;
                    case "maxJumpDeg": maxJumpDeg = p.Value.GetDouble(); break;
                    case "armDelayMs": armDelayMs = p.Value.GetInt64(); break;
                    default: throw new FormatException($"unknown config key \"{p.Name}\" for {SubjectName}");
                }
            }
        }
        transition = new XrUiViewTransition(new XrUiViewTransitionConfig(deferMaxMs, fadeMs, maxJumpDeg), arbiter);
    }

    public override string[] Keys { get; } = { "shown", "pending", "forced", "armed", "fired", "left", "right", "retained", "fade" };

    public override string[] ContinuousKeys { get; } = { "fade" };

    private static HandSide Side(JsonElement e) => e.GetString() switch
    {
        "left" => HandSide.Left,
        "right" => HandSide.Right,
        _ => throw new FormatException($"unknown side {e.GetRawText()}"),
    };

    private void Show(XrUiDoc doc)
    {
        owner = new Owner(doc.Id);
        transition.Own(owner);
        nodes = XrUiViewTransition.NodeIds(doc, XrUiSlot.Below);
        gate = new XrUiArmGate();
        // The new view's engines take a hand still held (the transition released the old view's claim).
        foreach (HandSide side in new[] { HandSide.Left, HandSide.Right })
            if (held[(int)side] != null) arbiter.Claim(side, owner, 0, 0f, engaged: true);
    }

    public override Dictionary<string, object?> Step(JsonElement step, long timeMs)
    {
        string? candidate = null;
        if (step.TryGetProperty("submit", out JsonElement submit))
        {
            string input = submit.GetString()!;
            if (!docs.TryGetValue(input, out XrUiDoc? doc))
                docs[input] = doc = XrUiDoc.Parse(File.ReadAllBytes(Path.Combine(dir, input))).OrThrow();
            if (transition.Submit(doc, XrUiSlot.Below)) Show(doc);
            else pending = doc;
        }
        if (step.TryGetProperty("press", out JsonElement press))
        {
            HandSide side = Side(press.GetProperty("side"));
            string node = press.GetProperty("node").GetString()!;
            if (!nodes.Contains(node)) throw new FormatException($"{node} is not in the view shown");
            if (!arbiter.Claim(side, owner!, 0, 0f, engaged: true)) throw new FormatException("the hand is not free");
            held[(int)side] = node;
        }
        if (step.TryGetProperty("release", out JsonElement release))
        {
            HandSide side = Side(release.GetProperty("side"));
            candidate = held[(int)side];
            held[(int)side] = null;
            if (arbiter.Owner(side) is { } o) arbiter.Release(side, o);
        }
        if (transition.Update(timeMs))
        {
            Show(pending!);
            pending = null;
        }
        bool holding = held.Any(h => h != null);
        string? fired = gate.Pass(timeMs, holding, armDelayMs) && candidate != null && nodes.Contains(candidate) ? candidate : null;
        string? OwnerOf(HandSide side) => (arbiter.Owner(side) as Owner)?.View;
        return new()
        {
            ["shown"] = transition.ShownId,
            ["pending"] = transition.PendingId,
            ["forced"] = transition.Forced,
            ["armed"] = gate.Armed,
            ["fired"] = fired,
            ["left"] = OwnerOf(HandSide.Left),
            ["right"] = OwnerOf(HandSide.Right),
            ["retained"] = transition.Retained.OrderBy(s => s, StringComparer.Ordinal).ToArray(),
            ["fade"] = transition.Fade(timeMs),
        };
    }
}
