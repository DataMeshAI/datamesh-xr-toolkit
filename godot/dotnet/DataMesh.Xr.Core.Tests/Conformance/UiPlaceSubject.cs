// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Text.Json;
using DataMesh.Xr.Entity;
using DataMesh.Xr.Geometry;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;

namespace DataMesh.Xr.Tests.Conformance;

/// <summary>
/// The <c>ui-place</c> subject (conformance/README.md, "UI placement cases"): place the input's cards from the head
/// pose with the entities' fixes, then compare the summary line and one line per card. Numbers compare within the
/// scenario's tolerance, everything else by value.
/// </summary>
internal static class UiPlaceSubject
{
    public const string Name = "ui-place";

    private static readonly Dictionary<string, FixConfidence> Confidences = new()
    {
        ["LOCKED"] = FixConfidence.Locked,
        ["APPROXIMATE"] = FixConfidence.Approximate,
        ["LOST"] = FixConfidence.Lost,
    };

    /// <summary>A pose of seven numbers: the position in millimetres, then the rotation quaternion.</summary>
    internal static Pose3 Pose(JsonElement e)
    {
        float[] v = e.EnumerateArray().Select(x => (float)x.GetDouble()).ToArray();
        return new Pose3(new Vec3(v[0] / 1000f, v[1] / 1000f, v[2] / 1000f), new Quat(v[3], v[4], v[5], v[6]));
    }

    private static XrUiPlacementConfig Config(JsonElement o)
    {
        XrUiPlacementConfig c = XrUiPlacementConfig.Default;
        foreach (JsonProperty p in o.EnumerateObject())
        {
            c = p.Name switch
            {
                "distanceM" => c with { DistanceM = (float)p.Value.GetDouble() },
                "worldDistanceM" => c with { WorldDistanceM = (float)p.Value.GetDouble() },
                "withinReach" => c with { WithinReach = p.Value.GetBoolean() },
                "anchorGapDeg" => c with { AnchorGapDeg = (float)p.Value.GetDouble() },
                "rowTopDeg" => c with { RowTopDeg = p.Value.GetDouble() },
                "reference" => c with { Reference = p.Value.GetString() == "HEADING" ? XrUiPlacementReference.Heading : XrUiPlacementReference.AnchoredEntity },
                _ => throw new FormatException($"unknown config key {p.Name}"),
            };
        }
        return c;
    }

    internal static DeviceProfile? Device(JsonElement d) => d.ValueKind switch
    {
        JsonValueKind.Null => null,
        JsonValueKind.String => BuiltInDeviceProfiles.ById(d.GetString()!) ?? throw new FormatException($"no device {d.GetString()}"),
        _ => UiValidateSubject.Device(d),
    };

    private static string Num(double d) => double.IsNaN(d) ? "null" : d.ToString("R", CultureInfo.InvariantCulture);

    private static string Q(string s) => JsonSerializer.Serialize(s);

    private static string Reference(XrUiPlacementReference r) => r == XrUiPlacementReference.Heading ? "HEADING" : "ANCHORED_ENTITY";

    /// <summary>The entities' fixes of a scenario, by entity ID.</summary>
    internal static Dictionary<string, EntityFix> Fixes(JsonElement entities)
    {
        var fixes = new Dictionary<string, EntityFix>(StringComparer.Ordinal);
        foreach (JsonProperty e in entities.EnumerateObject())
        {
            JsonElement pose = e.Value.GetProperty("pose"), extent = e.Value.GetProperty("extentM");
            Vec3? ext = extent.ValueKind == JsonValueKind.Null ? null
                : extent.EnumerateArray().Select(x => (float)x.GetDouble()).ToArray() is { } a ? new Vec3(a[0], a[1], a[2]) : null;
            fixes[e.Name] = new EntityFix(pose.ValueKind == JsonValueKind.Null ? null : Pose(pose), ext,
                Confidences[e.Value.GetProperty("confidence").GetString()!], 0L);
        }
        return fixes;
    }

    /// <summary>The summary line and the card lines of a scenario, with the keys the Kotlin writer uses.</summary>
    public static List<string> Lines(string dir, JsonElement s)
    {
        string ruleName = s.GetProperty("rules").GetString()!;
        RuleProfile rules = RuleProfiles.ByName(ruleName) ?? throw new FormatException($"no rule profile {ruleName}");
        LayoutLimits limits = LayoutLimits.Of(rules, Device(s.GetProperty("device"))).OrThrow();
        XrUiDoc doc = XrUiDoc.Parse(File.ReadAllBytes(Path.Combine(dir, s.GetProperty("input").GetString()!))).OrThrow();
        Dictionary<string, EntityFix> fixes = Fixes(s.GetProperty("entities"));
        XrActionRegistry registry = Registry(s);
        XrUiPlacement p = XrUiPlacement.Place(doc, limits, Pose(s.GetProperty("head")),
            a => fixes.TryGetValue(a.EntityId, out EntityFix? f) ? f : null, Config(s.GetProperty("config")), null, registry);
        string B(bool b) => b ? "true" : "false";
        var lines = new List<string>
        {
            $"{{\"reference\":{Q(Reference(p.Reference))},\"spanHDeg\":{Num(p.SpanHDeg)},\"spanVDeg\":{Num(p.SpanVDeg)},\"inBudget\":{B(p.InBudget)}," +
            $"\"clearOfKeepOut\":{B(p.ClearOfKeepOut)},\"cards\":{p.Cards.Count},\"notes\":{p.Notes.Count}}}",
        };
        foreach (XrUiCardPose c in p.Cards)
        {
            string position = c.Pose is Pose3 pp ? $"[{Num(pp.Position.X)},{Num(pp.Position.Y)},{Num(pp.Position.Z)}]" : "null";
            string rotation = c.Pose is Pose3 pr ? $"[{Num(pr.Rotation.X)},{Num(pr.Rotation.Y)},{Num(pr.Rotation.Z)},{Num(pr.Rotation.W)}]" : "null";
            lines.Add($"{{\"i\":{c.Index},\"slot\":{Q(c.Slot.ToJson())},\"anchor\":{(c.AnchorId == null ? "null" : Q(c.AnchorId))}," +
                $"\"widthDp\":{Num(c.SizeDp.Width)},\"heightDp\":{Num(c.SizeDp.Height)},\"placed\":{B(c.Pose != null)}," +
                $"\"position\":{position},\"rotation\":{rotation},\"distanceM\":{Num(c.DistanceM)},\"metresPerDp\":{Num(c.MetresPerDp)}," +
                $"\"widthM\":{Num(c.WidthM)},\"heightM\":{Num(c.HeightM)},\"leftDeg\":{Num(c.LeftDeg)},\"rightDeg\":{Num(c.RightDeg)}," +
                $"\"topDeg\":{Num(c.TopDeg)},\"bottomDeg\":{Num(c.BottomDeg)},\"nearestToCentreDeg\":{Num(c.NearestToCentreDeg)}," +
                $"\"clearOfKeepOut\":{B(c.ClearOfKeepOut)},\"inRowInstead\":{B(c.InRowInstead)}}}");
        }
        return lines;
    }

    /// <summary>The registered actions and their names of a scenario, as in ui-validate (absent: none).</summary>
    internal static XrActionRegistry Registry(JsonElement s)
    {
        var registry = new XrActionRegistry();
        var names = new Dictionary<string, string>(StringComparer.Ordinal);
        if (s.TryGetProperty("names", out JsonElement namesEl))
            foreach (JsonProperty n in namesEl.EnumerateObject()) names[n.Name] = n.Value.GetString()!;
        if (s.TryGetProperty("actions", out JsonElement actionsEl))
            foreach (JsonProperty a in actionsEl.EnumerateObject())
            {
                var level = (XrUiConfirm)Array.IndexOf(new[] { "none", "confirm", "hold" }, a.Value.GetString());
                registry.Register(names.TryGetValue(a.Name, out string? name) ? new XrAction(a.Name, level, name, _ => { }) : new XrAction(a.Name, level, _ => { }));
            }
        return registry;
    }

    /// <summary>JSON equality with numbers within <paramref name="tolerance"/>; the largest difference goes to <paramref name="max"/>.</summary>
    internal static bool Near(JsonElement a, JsonElement b, double tolerance, ref double max)
    {
        if (a.ValueKind != b.ValueKind) return false;
        switch (a.ValueKind)
        {
            case JsonValueKind.Object:
                JsonProperty[] pa = a.EnumerateObject().ToArray();
                if (pa.Length != b.EnumerateObject().Count()) return false;
                foreach (JsonProperty p in pa)
                    if (!b.TryGetProperty(p.Name, out JsonElement q) || !Near(p.Value, q, tolerance, ref max)) return false;
                return true;
            case JsonValueKind.Array:
                JsonElement[] ea = a.EnumerateArray().ToArray(), eb = b.EnumerateArray().ToArray();
                if (ea.Length != eb.Length) return false;
                for (int k = 0; k < ea.Length; k++)
                    if (!Near(ea[k], eb[k], tolerance, ref max)) return false;
                return true;
            case JsonValueKind.Number:
                double d = Math.Abs(a.GetDouble() - b.GetDouble());
                max = Math.Max(max, d);
                return d <= tolerance;
            default:
                return UiParseSubject.SameValue(a, b);
        }
    }

    public static CaseResult Run(string name, string dir, JsonElement scenario, string[] lines, double tolerance)
    {
        if (!scenario.TryGetProperty("recording", out JsonElement rec) || rec.ValueKind != JsonValueKind.Null)
            throw new FormatException($"{name}: a ui-place case has \"recording\": null");
        List<string> actual = Lines(dir, scenario);
        string[] expected = lines.Skip(1).ToArray();
        var mismatches = new List<string>();
        double max = 0;
        if (expected.Length != actual.Count) mismatches.Add($"{name}: {expected.Length} expected lines, {actual.Count} actual");
        for (int k = 0; k < Math.Min(expected.Length, actual.Count); k++)
        {
            using JsonDocument e = JsonDocument.Parse(expected[k]);
            using JsonDocument a = JsonDocument.Parse(actual[k]);
            if (!Near(e.RootElement, a.RootElement, tolerance, ref max)) mismatches.Add($"{name} line {k + 2}: expected {expected[k]}, actual {actual[k]}");
        }
        return new CaseResult(name, Name, false, actual.Count, max, mismatches);
    }
}
