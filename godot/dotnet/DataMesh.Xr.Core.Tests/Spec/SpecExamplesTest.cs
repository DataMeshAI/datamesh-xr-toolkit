// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System.IO;
using System.Linq;
using System.Text.RegularExpressions;
using DataMesh.Xr.Spec;
using Xunit;

namespace DataMesh.Xr.Tests.Spec;

/// <summary>
/// The examples in docs/spec/ui.md parse, and its example issues (written by the Kotlin parser) are what this parser
/// writes too: messages, lines and columns included.
/// </summary>
public class SpecExamplesTest
{
    private static readonly string Root = Path.GetDirectoryName(Path.GetDirectoryName(UiConformanceTest.UiDir))!;
    private static readonly string Spec = File.ReadAllText(Path.Combine(Root, "docs", "spec", "ui.md")).Replace("\r\n", "\n");

    private static string[] Blocks(string language) =>
        Regex.Matches(Spec, "```" + language + "\\n(.*?)\\n```", RegexOptions.Singleline).Select(m => m.Groups[1].Value).ToArray();

    [Fact]
    public void EveryJsonExampleParses()
    {
        string[] docs = Blocks("json").Where(b => b.Contains("\"datamesh-xr-ui/1.0\"")).ToArray();
        Assert.True(docs.Length >= 3);
        foreach (string d in docs)
        {
            XrUiParseResult r = XrUiDoc.Parse(d);
            Assert.True(r.Ok && r.Issues.Count == 0, r + "\n" + d);
        }
    }

    [Fact]
    public void ThePumpExamplesAreTheFixtures()
    {
        XrUiDoc[] docs = Blocks("json").Where(b => b.Contains("\"datamesh-xr-ui/1.0\"")).Select(b => XrUiDoc.Parse(b).OrThrow()).ToArray();
        foreach (string name in new[] { "pump-overview", "pump-sensor", "pump-record", "pump-details", "pump-note" })
            Assert.Contains(XrUiDoc.Parse(File.ReadAllBytes(Path.Combine(UiConformanceTest.UiDir, name + ".json"))).OrThrow(), docs);
    }

    [Fact]
    public void TheExampleIssuesAreReal()
    {
        string[] shown = Blocks("text").First(b => b.StartsWith("error ")).Split('\n');
        string[] actual = XrUiDoc.Parse(File.ReadAllBytes(Path.Combine(UiConformanceTest.UiDir, "node-placement.json"))).Issues.Select(i => i.ToString()).ToArray();
        Assert.Equal(shown, actual);
    }

    [Fact]
    public void TheIconListIsTheSpecs()
    {
        foreach (string name in XrUiIcons.Names) Assert.Contains("`" + name + "`", Spec);
    }

    [Fact]
    public void EveryIssueCodeIsDocumented()
    {
        foreach (string code in XrUiParserTest.Codes) Assert.Contains("| `" + code + "` |", Spec);
    }
}
