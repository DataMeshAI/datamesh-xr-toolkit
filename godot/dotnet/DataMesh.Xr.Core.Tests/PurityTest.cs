// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

using System;
using System.IO;
using System.Linq;
using System.Text.RegularExpressions;
using Xunit;

namespace DataMesh.Xr.Tests;

/// <summary>The core must build and run without Godot: no source under Core/ may refer to it.</summary>
public class PurityTest
{
    [Fact]
    public void CoreSourcesDoNotReferenceGodot()
    {
        string? root = null;
        for (DirectoryInfo? d = new(AppContext.BaseDirectory); d != null && root == null; d = d.Parent)
        {
            string candidate = Path.Combine(d.FullName, "godot", "addons", "datamesh_xr_toolkit", "Core");
            if (Directory.Exists(candidate)) root = candidate;
        }
        Assert.NotNull(root);
        string[] files = Directory.GetFiles(root!, "*.cs", SearchOption.AllDirectories);
        Assert.NotEmpty(files);
        var bad = new Regex(@"\busing\s+(static\s+)?Godot\b|\bGodot\.|global::Godot");
        string[] offenders = files.Where(f => bad.IsMatch(File.ReadAllText(f))).ToArray();
        Assert.True(offenders.Length == 0, "Core sources refer to Godot: " + string.Join(", ", offenders));
    }
}
