// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text;
using System.Text.Json;
using DataMesh.Xr.Spec;

namespace DataMesh.Xr.Tests.Conformance;

/// <summary>
/// The <c>ui-parse</c> subject (conformance/README.md, "UI description cases"): parse the input bytes, then compare the
/// result line and the issue lines by value, in order. Messages, lines and columns are not compared.
/// </summary>
internal static class UiParseSubject
{
    public const string Name = "ui-parse";

    /// <summary>The input of a scenario: <c>inputHex</c> bytes, or the file <c>input</c> next to the expected file.</summary>
    public static byte[] Input(string dir, JsonElement scenario)
    {
        if (scenario.TryGetProperty("inputHex", out JsonElement hex)) return Convert.FromHexString(hex.GetString()!);
        return File.ReadAllBytes(Path.Combine(dir, scenario.GetProperty("input").GetString()!));
    }

    /// <summary>The result line and the issue lines for <paramref name="bytes"/>, as the Kotlin runner writes them.</summary>
    public static List<string> Lines(byte[] bytes)
    {
        XrUiParseResult r = XrUiDoc.Parse(bytes);
        var lines = new List<string> { r.Ok ? "{\"ok\":true,\"canonical\":" + r.Doc!.ToJson() + "}" : "{\"ok\":false}" };
        foreach (XrUiIssue i in r.Issues)
        {
            var b = new StringBuilder("{\"severity\":\"").Append(i.Severity == XrUiSeverity.Error ? "error" : "warning")
                .Append("\",\"code\":\"").Append(i.Code).Append("\",\"path\":");
            b.Append(JsonSerializer.Serialize(i.Path)).Append('}');
            lines.Add(b.ToString());
        }
        return lines;
    }

    public static CaseResult Run(string name, string dir, JsonElement scenario, string[] lines)
    {
        if (!scenario.TryGetProperty("recording", out JsonElement rec) || rec.ValueKind != JsonValueKind.Null)
            throw new FormatException($"{name}: a ui-parse case has \"recording\": null");
        List<string> actual = Lines(Input(dir, scenario));
        string[] expected = lines.Skip(1).ToArray();
        var mismatches = new List<string>();
        if (expected.Length != actual.Count) mismatches.Add($"{name}: {expected.Length} expected lines, {actual.Count} actual");
        for (int k = 0; k < Math.Min(expected.Length, actual.Count); k++)
        {
            using JsonDocument e = JsonDocument.Parse(expected[k]);
            using JsonDocument a = JsonDocument.Parse(actual[k]);
            if (!SameValue(e.RootElement, a.RootElement)) mismatches.Add($"{name} line {k + 2}: expected {expected[k]}, actual {actual[k]}");
        }
        for (int k = expected.Length; k < actual.Count; k++) mismatches.Add($"{name}: unexpected {actual[k]}");
        return new CaseResult(name, Name, false, actual.Count, 0, mismatches);
    }

    /// <summary>JSON equality by value: objects ignore key order, numbers compare as doubles.</summary>
    public static bool SameValue(JsonElement a, JsonElement b)
    {
        if (a.ValueKind != b.ValueKind) return false;
        switch (a.ValueKind)
        {
            case JsonValueKind.Object:
                JsonProperty[] pa = a.EnumerateObject().ToArray();
                if (pa.Length != b.EnumerateObject().Count()) return false;
                foreach (JsonProperty p in pa)
                    if (!b.TryGetProperty(p.Name, out JsonElement q) || !SameValue(p.Value, q)) return false;
                return true;
            case JsonValueKind.Array:
                JsonElement[] ea = a.EnumerateArray().ToArray();
                JsonElement[] eb = b.EnumerateArray().ToArray();
                return ea.Length == eb.Length && ea.Zip(eb).All(x => SameValue(x.First, x.Second));
            case JsonValueKind.Number:
                return a.GetDouble().Equals(b.GetDouble());
            case JsonValueKind.String:
                return string.Equals(a.GetString(), b.GetString(), StringComparison.Ordinal);
            default:
                return true;
        }
    }
}
