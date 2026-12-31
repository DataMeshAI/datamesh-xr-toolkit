// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Text.Json;
using DataMesh.Xr.Input;
using DataMesh.Xr.Recording;

namespace DataMesh.Xr.Tests.Conformance;

/// <summary>The outcome of replaying one case.</summary>
/// <param name="Case">The expected file's name.</param>
/// <param name="Subject">The subject named by the scenario.</param>
/// <param name="Skipped">True when this plugin does not implement the subject (neither passed nor failed).</param>
/// <param name="Frames">Frames compared.</param>
/// <param name="MaxDeviation">The largest absolute difference of a continuous value.</param>
/// <param name="Mismatches">Every mismatch: case, frame, key, expected and actual.</param>
internal sealed record CaseResult(string Case, string Subject, bool Skipped, int Frames, double MaxDeviation, IReadOnlyList<string> Mismatches)
{
    public bool Passed => !Skipped && Mismatches.Count == 0;

    public string Summary => Skipped
        ? $"{Case}: skipped (subject {Subject} not implemented)"
        : $"{Case}: subject {Subject}, {Frames} frames compared, max continuous deviation {MaxDeviation.ToString("0.######", CultureInfo.InvariantCulture)}, "
          + (Mismatches.Count == 0 ? "passed" : $"{Mismatches.Count} mismatches");
}

/// <summary>Replays conformance cases exactly as conformance/README.md, "How a runner replays a case", describes.</summary>
internal static class ConformanceRunner
{
    public const string Format = "datamesh-xr-conformance";

    /// <summary>The environment variable that points the runner at another fixture directory.</summary>
    public const string DirVariable = "DATAMESH_CONFORMANCE_DIR";

    /// <summary>The fixture directory: <see cref="DirVariable"/>, or the repository's conformance/ found by walking up.</summary>
    public static string? FindDirectory()
    {
        string? fromEnv = Environment.GetEnvironmentVariable(DirVariable);
        if (!string.IsNullOrEmpty(fromEnv)) return fromEnv;
        for (DirectoryInfo? d = new(AppContext.BaseDirectory); d != null; d = d.Parent)
        {
            string candidate = Path.Combine(d.FullName, "conformance");
            if (File.Exists(Path.Combine(candidate, "README.md"))) return candidate;
        }
        return null;
    }

    /// <summary>
    /// The expected files in <paramref name="dir"/>, sorted by name, then those of its ui/ directory (the UI description
    /// cases) as <c>ui/&lt;name&gt;</c>.
    /// </summary>
    public static string[] Cases(string dir)
    {
        static string[] In(string d) => Directory.Exists(d)
            ? Directory.GetFiles(d, "*.expected.jsonl").Select(Path.GetFileName).OfType<string>().OrderBy(n => n, StringComparer.Ordinal).ToArray()
            : Array.Empty<string>();
        return In(dir).Concat(In(Path.Combine(dir, "ui")).Select(n => "ui/" + n)).ToArray();
    }

    /// <summary>Replays the case in <paramref name="expectedPath"/>.</summary>
    public static CaseResult Run(string expectedPath)
    {
        string name = Path.GetFileName(expectedPath);
        string dir = Path.GetDirectoryName(expectedPath)!;
        string[] lines = File.ReadAllLines(expectedPath).Where(l => l.Trim().Length > 0).ToArray();
        if (lines.Length == 0) throw new FormatException($"{name}: empty");

        using JsonDocument scenarioDoc = JsonDocument.Parse(lines[0]);
        JsonElement scenario = scenarioDoc.RootElement;
        if (scenario.GetProperty("format").GetString() != Format) throw new FormatException($"{name}: not a conformance file");
        int version = scenario.GetProperty("version").GetInt32();
        if (version > SpecVersion.Current) throw new FormatException($"{name}: spec version {version} is newer than {SpecVersion.Current}");
        string subjectName = scenario.GetProperty("subject").GetString()!;
        double tolerance = scenario.TryGetProperty("tolerance", out JsonElement tol) ? tol.GetDouble() : 0.001;

        // The subject decides what to read: an unknown one is skipped before any recording or input is opened.
        if (subjectName == UiParseSubject.Name) return UiParseSubject.Run(name, dir, scenario, lines);
        if (subjectName == UiValidateSubject.Name) return UiValidateSubject.Run(name, dir, scenario, lines);
        if (subjectName == UiPlaceSubject.Name) return UiPlaceSubject.Run(name, dir, scenario, lines, tolerance);
        if (subjectName == UiProbeSubject.Name) return UiProbeSubject.Run(name, dir, scenario, lines);
        if (ScriptSubject.Create(subjectName, scenario, dir) is { } script) return RunScript(name, subjectName, scenario, script, lines);
        Subject? subject = Subject.Create(subjectName, scenario);
        if (subject == null) return new CaseResult(name, subjectName, true, 0, 0, Array.Empty<string>());

        HandRecording recording = HandRecording.Parse(File.ReadAllText(Path.Combine(dir, scenario.GetProperty("recording").GetString()!)));
        var mismatches = new List<string>();
        if (lines.Length - 1 != recording.Frames.Count)
            mismatches.Add($"{name}: {lines.Length - 1} expected lines for {recording.Frames.Count} frames");

        var known = new HashSet<string>(subject.DiscreteKeys.Concat(subject.ContinuousKeys));
        double maxDeviation = 0;
        int compared = 0;
        for (int i = 0; i < recording.Frames.Count; i++)
        {
            HandsFrame frame = recording.Frames[i];
            Dictionary<string, object?> actual = subject.Step(frame);
            if (i + 1 >= lines.Length) continue;
            using JsonDocument lineDoc = JsonDocument.Parse(lines[i + 1]);
            JsonElement expected = lineDoc.RootElement;
            compared++;
            void Report(string key, string e, string a) => mismatches.Add($"{name} frame {i} key {key}: expected {e}, actual {a}");

            if (expected.GetProperty("i").GetInt32() != i) Report("i", expected.GetProperty("i").GetRawText(), i.ToString(CultureInfo.InvariantCulture));
            if (expected.GetProperty("t").GetInt64() != frame.TimeMs) Report("t", expected.GetProperty("t").GetRawText(), frame.TimeMs.ToString(CultureInfo.InvariantCulture));
            foreach (JsonProperty p in expected.EnumerateObject())
            {
                if (p.Name is "i" or "t") continue;
                if (!known.Contains(p.Name)) Report(p.Name, p.Value.GetRawText(), "(no such output)");
            }
            foreach (string key in subject.DiscreteKeys)
            {
                string a = JsonSerializer.Serialize(actual[key]);
                if (!expected.TryGetProperty(key, out JsonElement e)) { Report(key, "(missing)", a); continue; }
                string en = JsonSerializer.Serialize(e);
                if (en != a) Report(key, en, a);
            }
            foreach (string key in subject.ContinuousKeys)
            {
                object? a = actual[key];
                string aText = JsonSerializer.Serialize(a);
                if (!expected.TryGetProperty(key, out JsonElement e)) { Report(key, "(missing)", aText); continue; }
                float[]? values = a switch { null => null, float f => new[] { f }, float[] arr => arr, _ => throw new InvalidOperationException(key) };
                bool scalar = a is float;
                if (e.ValueKind == JsonValueKind.Null || values == null)
                {
                    if (e.ValueKind != JsonValueKind.Null || values != null) Report(key, e.GetRawText(), aText);
                    continue;
                }
                double[] ev = scalar && e.ValueKind == JsonValueKind.Number
                    ? new[] { e.GetDouble() }
                    : e.ValueKind == JsonValueKind.Array ? e.EnumerateArray().Select(x => x.GetDouble()).ToArray() : Array.Empty<double>();
                if ((scalar && e.ValueKind != JsonValueKind.Number) || (!scalar && e.ValueKind != JsonValueKind.Array) || ev.Length != values.Length)
                {
                    Report(key, e.GetRawText(), aText);
                    continue;
                }
                bool bad = false;
                for (int k = 0; k < ev.Length; k++)
                {
                    double dev = Math.Abs(ev[k] - values[k]);
                    maxDeviation = Math.Max(maxDeviation, dev);
                    if (!(dev <= tolerance)) bad = true;
                }
                if (bad) Report(key, e.GetRawText(), aText);
            }
        }
        return new CaseResult(name, subjectName, false, compared, maxDeviation, mismatches);
    }

    /// <summary>Replays a script case: one expected line per step; every key discrete except the subject's continuous ones.</summary>
    private static CaseResult RunScript(string name, string subjectName, JsonElement scenario, ScriptSubject subject, string[] lines)
    {
        if (!scenario.TryGetProperty("script", out JsonElement script) || script.ValueKind != JsonValueKind.Array)
            throw new FormatException($"{name}: subject {subjectName} needs a \"script\"");
        JsonElement[] steps = script.EnumerateArray().ToArray();
        var mismatches = new List<string>();
        if (lines.Length - 1 != steps.Length) mismatches.Add($"{name}: {lines.Length - 1} expected lines for {steps.Length} steps");
        var known = new HashSet<string>(subject.Keys);
        var continuous = new HashSet<string>(subject.ContinuousKeys);
        double tolerance = scenario.TryGetProperty("tolerance", out JsonElement tol) ? tol.GetDouble() : 0.001;
        double maxDeviation = 0;
        int compared = 0;
        for (int i = 0; i < steps.Length; i++)
        {
            long t = steps[i].TryGetProperty("t", out JsonElement te) ? te.GetInt64() : throw new FormatException($"{name}: step {i} has no \"t\"");
            Dictionary<string, object?> actual = subject.Step(steps[i], t);
            if (i + 1 >= lines.Length) continue;
            using JsonDocument lineDoc = JsonDocument.Parse(lines[i + 1]);
            JsonElement expected = lineDoc.RootElement;
            compared++;
            void Report(string key, string e, string a) => mismatches.Add($"{name} step {i} key {key}: expected {e}, actual {a}");
            if (expected.GetProperty("i").GetInt32() != i) Report("i", expected.GetProperty("i").GetRawText(), i.ToString(CultureInfo.InvariantCulture));
            if (expected.GetProperty("t").GetInt64() != t) Report("t", expected.GetProperty("t").GetRawText(), t.ToString(CultureInfo.InvariantCulture));
            foreach (JsonProperty p in expected.EnumerateObject())
                if (p.Name is not ("i" or "t") && !known.Contains(p.Name)) Report(p.Name, p.Value.GetRawText(), "(no such output)");
            foreach (string key in subject.Keys)
            {
                string a = JsonSerializer.Serialize(actual[key]);
                if (!expected.TryGetProperty(key, out JsonElement e)) { Report(key, "(missing)", a); continue; }
                if (continuous.Contains(key))
                {
                    if (actual[key] is not float v || e.ValueKind != JsonValueKind.Number) { Report(key, e.GetRawText(), a); continue; }
                    double dev = Math.Abs(e.GetDouble() - v);
                    maxDeviation = Math.Max(maxDeviation, dev);
                    if (!(dev <= tolerance)) Report(key, e.GetRawText(), a);
                    continue;
                }
                string en = JsonSerializer.Serialize(e);
                if (en != a) Report(key, en, a);
            }
        }
        return new CaseResult(name, subjectName, false, compared, maxDeviation, mismatches);
    }
}
