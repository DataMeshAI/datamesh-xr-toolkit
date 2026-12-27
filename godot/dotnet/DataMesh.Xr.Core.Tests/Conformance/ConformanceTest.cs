// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System.Collections.Generic;
using System.IO;
using Xunit;
using Xunit.Abstractions;

namespace DataMesh.Xr.Tests.Conformance;

/// <summary>
/// Replays every case in the repository's conformance/ directory (the same files the Kotlin suite checks). Set
/// DATAMESH_CONFORMANCE_DIR to replay another directory. A case whose subject the plugin does not implement is
/// reported as skipped.
/// </summary>
public class ConformanceTest
{
    private const string NoCases = "(no cases)";
    private readonly ITestOutputHelper output;

    public ConformanceTest(ITestOutputHelper output) => this.output = output;

    public static IEnumerable<object[]> Cases()
    {
        string? dir = ConformanceRunner.FindDirectory();
        string[] cases = dir == null ? System.Array.Empty<string>() : ConformanceRunner.Cases(dir);
        if (cases.Length == 0) yield return new object[] { NoCases };
        foreach (string c in cases) yield return new object[] { c };
    }

    [SkippableTheory]
    [MemberData(nameof(Cases))]
    public void Case(string name)
    {
        string? dir = ConformanceRunner.FindDirectory();
        Skip.If(dir == null, "conformance directory not found");
        Skip.If(name == NoCases, $"no *.expected.jsonl in {dir}");
        CaseResult result = ConformanceRunner.Run(Path.Combine(dir!, name));
        output.WriteLine(result.Summary);
        foreach (string m in result.Mismatches) output.WriteLine(m);
        Skip.If(result.Skipped, result.Summary);
        Assert.True(result.Passed, result.Summary + "\n" + string.Join("\n", result.Mismatches));
    }

    [Fact]
    public void RepositoryHasConformanceDirectory() => Assert.NotNull(ConformanceRunner.FindDirectory());
}
