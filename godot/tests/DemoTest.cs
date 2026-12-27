// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using System.Threading.Tasks;
using Godot;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>The demo scene loads and its self-playing hands press a button, use the stick and complete the hold.</summary>
public partial class DemoTest : XrTest
{
    /// <inheritdoc />
    protected override async Task Run()
    {
        // tutorial:g1-test begin
        var demo = GD.Load<PackedScene>("res://demo/demo.tscn").Instantiate<Demo>();
        AddChild(demo);
        await Frames(1);
        demo.GetNode<DataMesh.Xr.Nodes.XrHandSim>("Sim").FixedStepMs = 16;
        await Frames(420);
        Check("a button was pressed", demo.Presses.GetValueOrDefault("Start") >= 1, string.Join(",", demo.Presses));
        Check("the stick was used", demo.StickUsed);
        Check("the hold completed", demo.Presses.GetValueOrDefault("Hold to reset") >= 1, string.Join(",", demo.Presses));
        // tutorial:g1-test end
    }
}
