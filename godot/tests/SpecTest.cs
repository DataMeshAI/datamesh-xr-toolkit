// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.IO;
using System.Linq;
using System.Threading.Tasks;
using DataMesh.Xr.Spec;
using Godot;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// The UI description parser inside the engine's .NET runtime: the pump example's three views parse without issues
/// to the canonical forms of the shared fixtures, and a bad description is refused with its issues.
/// </summary>
public partial class SpecTest : XrTest
{
    /// <inheritdoc />
    protected override Task Run()
    {
        string dir = Path.Combine(ProjectSettings.GlobalizePath("res://"), "..", "conformance", "ui");
        Check("fixtures found", Directory.Exists(dir), dir);
        foreach (string name in new[] { "pump-overview", "pump-sensor", "pump-record" })
        {
            XrUiParseResult r = XrUiDoc.Parse(File.ReadAllBytes(Path.Combine(dir, name + ".json")));
            Check($"{name} parses without issues", r.Ok && r.Issues.Count == 0, r);
            string result = File.ReadLines(Path.Combine(dir, name + ".expected.jsonl")).Skip(1).First();
            Check($"{name} canonical form", r.Doc != null && result == "{\"ok\":true,\"canonical\":" + r.Doc.ToJson() + "}", r.Doc?.ToJson());
        }
        XrUiParseResult bad = XrUiDoc.Parse("{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"x\",\"root\":{\"type\":\"card\",\"children\":[{\"type\":\"card\",\"children\":[{\"type\":\"divider\"}]}]}}");
        Check("a card in a card is refused", !bad.Ok && bad.Errors.Count == 1 && bad.Errors[0].Code == "node.placement", bad);
        Check("with its position", bad.Errors.Count == 1 && bad.Errors[0].Line == 1 && bad.Errors[0].Column == 83, bad);
        return Task.CompletedTask;
    }
}
