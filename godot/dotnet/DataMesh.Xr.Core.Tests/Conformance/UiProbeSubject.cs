// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text.Json;
using DataMesh.Xr.Entity;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;

namespace DataMesh.Xr.Tests.Conformance;

/// <summary>
/// The <c>ui-probe</c> subject (conformance/README.md, "UI probe cases"): probe the input's cards as placed from the
/// head pose and compare the summary line and one line per geometry issue, by value.
/// </summary>
internal static class UiProbeSubject
{
    public const string Name = "ui-probe";

    /// <summary>The summary line and the issue lines of a scenario, with the keys the Kotlin writer uses.</summary>
    public static List<string> Lines(string dir, JsonElement s)
    {
        string ruleName = s.GetProperty("rules").GetString()!;
        RuleProfile rules = RuleProfiles.ByName(ruleName) ?? throw new FormatException($"no rule profile {ruleName}");
        LayoutLimits limits = LayoutLimits.Of(rules, UiPlaceSubject.Device(s.GetProperty("device"))).OrThrow();
        XrUiDoc doc = XrUiDoc.Parse(File.ReadAllBytes(Path.Combine(dir, s.GetProperty("input").GetString()!))).OrThrow();
        Dictionary<string, EntityFix> fixes = UiPlaceSubject.Fixes(s.GetProperty("entities"));
        JsonElement top = s.GetProperty("belowTopDeg");
        bool cover = s.TryGetProperty("cover", out JsonElement coverEl) && coverEl.GetBoolean();
        var config = new XrUiProbeConfig(
            Head: UiPlaceSubject.Pose(s.GetProperty("head")),
            BelowTopDeg: top.ValueKind == JsonValueKind.Null ? null : top.GetDouble(),
            EntityPose: a => fixes.TryGetValue(a.EntityId, out EntityFix? f) ? f : null,
            Reference: s.GetProperty("reference").GetString() switch
            {
                "HEADING" => XrUiPlacementReference.Heading,
                "ANCHORED_ENTITY" => XrUiPlacementReference.AnchoredEntity,
                var r => throw new FormatException($"unknown reference {r}"),
            });
        // With "cover", the entities are the scene of the cover check; without it, the case is as before (its note left out).
        if (cover)
        {
            var scene = new XrUiProbeScene(config.Head!.Value, fixes);
            config = config with { Scene = () => scene };
        }
        XrUiProbeReport report = new XrUiProbe(limits, config).Probe(doc, null, UiPlaceSubject.Registry(s));
        IEnumerable<string> notes = cover ? report.Notes : report.Notes.Where(n => n != XrUiProbe.NoScene);
        var lines = new List<string>
        {
            $"{{\"ok\":{(report.Ok ? "true" : "false")},\"issues\":{report.Issues.Count},\"notes\":{JsonSerializer.Serialize(notes.ToList())}}}",
        };
        foreach (XrUiIssue i in report.Issues)
        {
            lines.Add($"{{\"severity\":\"{(i.Severity == XrUiSeverity.Error ? "error" : "warning")}\",\"code\":{JsonSerializer.Serialize(i.Code)}," +
                $"\"path\":{JsonSerializer.Serialize(i.Path)}}}");
        }
        return lines;
    }

    public static CaseResult Run(string name, string dir, JsonElement scenario, string[] lines)
    {
        if (!scenario.TryGetProperty("recording", out JsonElement rec) || rec.ValueKind != JsonValueKind.Null)
            throw new FormatException($"{name}: a ui-probe case has \"recording\": null");
        List<string> actual = Lines(dir, scenario);
        string[] expected = lines.Skip(1).ToArray();
        var mismatches = new List<string>();
        if (expected.Length != actual.Count) mismatches.Add($"{name}: {expected.Length} expected lines, {actual.Count} actual");
        for (int k = 0; k < Math.Min(expected.Length, actual.Count); k++)
        {
            using JsonDocument e = JsonDocument.Parse(expected[k]);
            using JsonDocument a = JsonDocument.Parse(actual[k]);
            double max = 0;
            if (!UiPlaceSubject.Near(e.RootElement, a.RootElement, 0, ref max)) mismatches.Add($"{name} line {k + 2}: expected {expected[k]}, actual {actual[k]}");
        }
        return new CaseResult(name, Name, false, actual.Count, 0, mismatches);
    }
}
