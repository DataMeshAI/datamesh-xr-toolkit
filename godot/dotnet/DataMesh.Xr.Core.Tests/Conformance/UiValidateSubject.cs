// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text.Json;
using DataMesh.Xr.Spec;

namespace DataMesh.Xr.Tests.Conformance;

/// <summary>
/// The <c>ui-validate</c> subject (conformance/README.md, "UI validation cases"): build the inline device, intersect
/// the profiles, validate the input's bytes, then compare the result line and the finding lines by value, in order.
/// Messages and the hash are not compared.
/// </summary>
internal static class UiValidateSubject
{
    public const string Name = "ui-validate";

    private static readonly string[] ConfirmJson = { "none", "confirm", "hold" };

    private static readonly Dictionary<string, DisplayKind> Kinds = new()
    {
        ["optical-see-through"] = DisplayKind.OpticalSeeThrough,
        ["video-passthrough"] = DisplayKind.VideoPassthrough,
        ["opaque-vr"] = DisplayKind.OpaqueVr,
    };

    /// <summary>The inline device of a scenario; every value <see cref="Source.Assumed"/>.</summary>
    public static DeviceProfile Device(JsonElement o)
    {
        var b = new DeviceProfile.Builder(o.GetProperty("id").GetString()!);
        Sourced<double> D(JsonElement e) => new(e.GetDouble(), Source.Assumed);
        foreach (JsonProperty p in o.EnumerateObject())
        {
            switch (p.Name)
            {
                case "id": break;
                case "kind": b.DisplayKind(new Sourced<DisplayKind>(Kinds[p.Value.GetString()!], Source.Assumed)); break;
                case "viewBudgetHDeg": b.ViewBudgetHDeg(D(p.Value)); break;
                case "viewBudgetVDeg": b.ViewBudgetVDeg(D(p.Value)); break;
                case "minTargetDeg": b.MinTargetDeg(D(p.Value)); break;
                case "minTargetGapDeg": b.MinTargetGapDeg(D(p.Value)); break;
                case "minTextArcmin": b.MinTextArcmin(D(p.Value)); break;
                case "minStrokeArcmin": b.MinStrokeArcmin(D(p.Value)); break;
                case "nearReachM": b.NearReachM(D(p.Value)); break;
                case "fontScale": b.FontScale(D(p.Value)); break;
                case "fullSpaceScale": b.FullSpaceScale(D(p.Value)); break;
                case "fovHDeg": b.FovHDeg(D(p.Value)); break;
                case "fovVDeg": b.FovVDeg(D(p.Value)); break;
                case "panelDistanceM":
                    double[] r = p.Value.EnumerateArray().Select(x => x.GetDouble()).ToArray();
                    b.PanelDistanceM(new Sourced<DoubleRange>(new DoubleRange(r[0], r[1]), Source.Assumed));
                    break;
                default: throw new FormatException($"unknown device key {p.Name}");
            }
        }
        return b.Build();
    }

    /// <summary>The result line and the finding lines of a scenario, as the Kotlin runner writes them.</summary>
    public static List<string> Lines(string dir, JsonElement s)
    {
        JsonElement rulesEl = s.GetProperty("rules");
        RuleProfile rules = rulesEl.ValueKind == JsonValueKind.String
            ? RuleProfiles.ByName(rulesEl.GetString()!) ?? throw new FormatException($"no rule profile {rulesEl.GetString()}")
            : RuleProfile.FromJson(rulesEl.GetRawText());
        JsonElement dev = s.GetProperty("device");
        DeviceProfile? device = dev.ValueKind == JsonValueKind.Null ? null : Device(dev);
        if (LayoutLimits.Of(rules, device) is not LimitsResult.Ok ok) return new List<string> { "{\"ok\":false,\"incompatible\":true}" };
        var actions = new Dictionary<string, XrUiConfirm>();
        foreach (JsonProperty p in s.GetProperty("actions").EnumerateObject())
            actions[p.Name] = (XrUiConfirm)Array.IndexOf(ConfirmJson, p.Value.GetString());
        var names = new Dictionary<string, string>(StringComparer.Ordinal);
        if (s.TryGetProperty("names", out JsonElement namesEl))
            foreach (JsonProperty p in namesEl.EnumerateObject()) names[p.Name] = p.Value.GetString()!;
        var data = new HashSet<string>(s.GetProperty("data").EnumerateArray().Select(x => x.GetString()!), StringComparer.Ordinal);
        var validator = new XrUiValidator(ok.Limits, actions, names, data.Contains, s.GetProperty("audit").GetBoolean(),
            s.GetProperty("kits").EnumerateArray().Select(x => x.GetString()!).ToArray(), s.GetProperty("lightFills").GetBoolean())
        {
            SceneEntities = s.TryGetProperty("sceneEntities", out JsonElement scene) && scene.GetBoolean(),
        };
        ValidationReport report = validator.Validate(File.ReadAllBytes(Path.Combine(dir, s.GetProperty("input").GetString()!)));
        var lines = new List<string> { report.Ok ? "{\"ok\":true}" : "{\"ok\":false}" };
        foreach (Finding f in report.Findings)
            lines.Add("{\"severity\":\"" + (f.Severity == XrUiSeverity.Error ? "error" : "warning") + "\",\"rule\":\"" + f.Rule + "\",\"path\":" +
                JsonSerializer.Serialize(f.Path) + "}");
        return lines;
    }

    public static CaseResult Run(string name, string dir, JsonElement scenario, string[] lines)
    {
        if (!scenario.TryGetProperty("recording", out JsonElement rec) || rec.ValueKind != JsonValueKind.Null)
            throw new FormatException($"{name}: a ui-validate case has \"recording\": null");
        List<string> actual = Lines(dir, scenario);
        string[] expected = lines.Skip(1).ToArray();
        var mismatches = new List<string>();
        if (expected.Length != actual.Count) mismatches.Add($"{name}: {expected.Length} expected lines, {actual.Count} actual");
        for (int k = 0; k < Math.Min(expected.Length, actual.Count); k++)
        {
            using JsonDocument e = JsonDocument.Parse(expected[k]);
            using JsonDocument a = JsonDocument.Parse(actual[k]);
            if (!UiParseSubject.SameValue(e.RootElement, a.RootElement)) mismatches.Add($"{name} line {k + 2}: expected {expected[k]}, actual {actual[k]}");
        }
        for (int k = expected.Length; k < actual.Count; k++) mismatches.Add($"{name}: unexpected {actual[k]}");
        return new CaseResult(name, Name, false, actual.Count, 0, mismatches);
    }
}
