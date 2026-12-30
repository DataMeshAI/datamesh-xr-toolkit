// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text.Json;
using DataMesh.Xr.Spec;
using DataMesh.Xr.Tests.Conformance;
using Xunit;

namespace DataMesh.Xr.Tests.Spec;

/// <summary>
/// The ui-parse cases in conformance/ui as a whole (each case also runs on its own in <see cref="ConformanceTest"/>):
/// enough of them pass, every input has one, other subjects are skipped, and the canonical forms are the Kotlin
/// parser's to the byte.
/// </summary>
public class UiConformanceTest
{
    internal static string UiDir
    {
        get
        {
            string? dir = ConformanceRunner.FindDirectory();
            Assert.NotNull(dir);
            return Path.Combine(dir!, "ui");
        }
    }

    private static string Subject(string file)
    {
        using JsonDocument d = JsonDocument.Parse(File.ReadLines(file).First(l => l.Trim().Length > 0));
        return d.RootElement.GetProperty("subject").GetString()!;
    }

    private static string[] ParseCases() =>
        Directory.GetFiles(UiDir, "*.expected.jsonl").Where(f => Subject(f) == UiParseSubject.Name).OrderBy(f => f, StringComparer.Ordinal).ToArray();

    [Fact]
    public void AtLeastFortyCasesPass()
    {
        string[] cases = ParseCases();
        CaseResult[] results = cases.Select(ConformanceRunner.Run).ToArray();
        Assert.True(results.Count(r => r.Passed) >= 40, $"{results.Count(r => r.Passed)} ui-parse cases passed");
        Assert.All(results, r => Assert.True(r.Passed, r.Summary + "\n" + string.Join("\n", r.Mismatches)));
    }

    [Fact]
    public void EveryInputHasACase()
    {
        var inputs = Directory.GetFiles(UiDir, "*.json").Select(f => Path.GetFileName(f)[..^".json".Length]).ToHashSet();
        var cases = ParseCases().Select(f => Path.GetFileName(f)[..^".expected.jsonl".Length]).ToHashSet();
        Assert.Empty(inputs.Except(cases));
    }

    [Fact]
    public void TheCasesAreListedForTheRunner()
    {
        string[] listed = ConformanceRunner.Cases(ConformanceRunner.FindDirectory()!);
        foreach (string f in ParseCases()) Assert.Contains("ui/" + Path.GetFileName(f), listed);
    }

    [Fact]
    public void AnUnknownSubjectIsSkippedBeforeItsInputIsRead()
    {
        string dir = Directory.CreateTempSubdirectory("ui-conformance").FullName;
        string file = Path.Combine(dir, "future.industrial.validate.expected.jsonl");
        File.WriteAllText(file,
            "{\"format\":\"datamesh-xr-conformance\",\"version\":1,\"recording\":null,\"subject\":\"ui-validate-next\"," +
            "\"input\":\"missing.json\",\"rules\":\"IndustrialGlasses@1\",\"device\":\"GenericAndroidXr\"}\n{\"ok\":false}\n");
        CaseResult r = ConformanceRunner.Run(file);
        Assert.True(r.Skipped);
        Assert.False(r.Passed);
    }

    [Fact]
    public void AMismatchIsReported()
    {
        string dir = Directory.CreateTempSubdirectory("ui-conformance").FullName;
        File.WriteAllText(Path.Combine(dir, "x.json"), "{}");
        string file = Path.Combine(dir, "x.expected.jsonl");
        File.WriteAllText(file,
            "{\"format\":\"datamesh-xr-conformance\",\"version\":1,\"recording\":null,\"subject\":\"ui-parse\",\"input\":\"x.json\"}\n" +
            "{\"ok\":false}\n{\"severity\":\"error\",\"code\":\"field.missing\",\"path\":\"root\"}\n");
        CaseResult r = ConformanceRunner.Run(file);
        Assert.False(r.Passed);
        Assert.Single(r.Mismatches);
    }

    /// <summary>
    /// The canonical text is the Kotlin parser's byte for byte on these fixtures: key order and escaping are specified
    /// to the byte. (The spec lets the digits of a number that is not whole differ; this port writes them as Java does.)
    /// </summary>
    [Fact]
    public void CanonicalFormsMatchKotlinExactly()
    {
        int compared = 0;
        foreach (string file in ParseCases())
        {
            string[] lines = File.ReadAllLines(file).Where(l => l.Trim().Length > 0).ToArray();
            const string head = "{\"ok\":true,\"canonical\":";
            if (!lines[1].StartsWith(head, StringComparison.Ordinal)) continue;
            using JsonDocument scenario = JsonDocument.Parse(lines[0]);
            byte[] input = UiParseSubject.Input(UiDir, scenario.RootElement);
            Assert.Equal(lines[1][head.Length..^1], XrUiDoc.Parse(input).OrThrow().ToJson());
            compared++;
        }
        Assert.True(compared >= 10, $"{compared} canonical forms");
    }

    /// <summary>The valid cases' canonical form is a fixed point: parsing it gives the same description and the same text.</summary>
    [Fact]
    public void CanonicalFormsAreFixedPoints()
    {
        foreach (string file in Directory.GetFiles(UiDir, "*.json"))
        {
            XrUiDoc? doc = XrUiDoc.Parse(File.ReadAllBytes(file)).Doc;
            if (doc == null) continue;
            XrUiDoc again = XrUiDoc.Parse(doc.ToJson()).OrThrow();
            Assert.Equal(doc, again);
            Assert.Equal(doc.ToJson(), again.ToJson());
        }
    }

    [Theory]
    [InlineData("pump-overview")]
    [InlineData("pump-sensor")]
    [InlineData("pump-record")]
    public void ThePumpViewsParseWithoutIssues(string name)
    {
        XrUiParseResult r = XrUiDoc.Parse(File.ReadAllBytes(Path.Combine(UiDir, name + ".json")));
        Assert.True(r.Ok && r.Issues.Count == 0, r.ToString());
    }

    /// <summary>Every issue code of docs/spec/ui.md is produced by at least one ui-parse case.</summary>
    [Fact]
    public void EveryIssueCodeHasACase()
    {
        var seen = new HashSet<string>();
        foreach (string file in ParseCases())
        {
            foreach (string line in File.ReadAllLines(file).Where(l => l.Trim().Length > 0).Skip(2))
            {
                using JsonDocument d = JsonDocument.Parse(line);
                seen.Add(d.RootElement.GetProperty("code").GetString()!);
            }
        }
        Assert.Equal(XrUiParserTest.Codes.OrderBy(c => c, StringComparer.Ordinal), seen.OrderBy(c => c, StringComparer.Ordinal));
    }
}
