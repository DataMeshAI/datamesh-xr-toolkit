// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using System.Threading.Tasks;
using DataMesh.Xr.Solvers.Manipulation;
using Godot;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// The demo scene loads and its self-playing hands press a button, use the stick, complete the hold, poke the hand
/// menu, click the far panel with the ray, and a transcript runs a command; then they grab and move the cube, press
/// Adjust, scale it with a corner handle, press Done and pull it with the ray; the second loop repeats the first.
/// </summary>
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
        // The rest of the script: the hand menu, the far ray and a transcript.
        await Frames(180);
        Check("the hand menu was poked", demo.CommandRuns.GetValueOrDefault("next") == 1, string.Join(",", demo.CommandRuns));
        Check("the far button was clicked", demo.Presses.GetValueOrDefault("Far B") == 1 && demo.Presses.GetValueOrDefault("Far A") == 0, string.Join(",", demo.Presses));
        Check("the transcript ran a command", demo.CommandRuns.GetValueOrDefault("back") == 1 && demo.Voice.HeardLabel == "Back", string.Join(",", demo.CommandRuns));
        Check("the voice text box is there", demo.Voice.TextBox != null);
        Check("nothing else ran", demo.Presses.GetValueOrDefault("Next") == 0 && demo.Presses.GetValueOrDefault("Language") == 0
            && demo.CommandRuns.GetValueOrDefault("home") == 0 && demo.CommandRuns.GetValueOrDefault("help") == 0, string.Join(",", demo.Presses));
        Check("nothing grabbed the cube before its turn", demo.Grabs.Count == 0 && demo.Cube.GlobalPosition.IsEqualApprox(Demo.CubeHome), string.Join(",", demo.Grabs));
        // The cube's part of the script.
        int adjusts = 0, dones = 0;
        demo.AppBar.AdjustPressed += () => adjusts++;
        demo.AppBar.DonePressed += () => dones++;
        bool handlesSeen = false;
        float scale = 1, farthestX = Demo.CubeHome.X;
        for (int i = 0; i < 480; i++)
        {
            await Frames(1);
            handlesSeen |= demo.CubeBounds.IsVisibleInTree();
            scale = System.Math.Max(scale, demo.Cube.Scale.X);
            if (demo.Grabs.ContainsKey(ManipulationPhase.Far)) farthestX = System.Math.Max(farthestX, demo.Cube.GlobalPosition.X);
        }
        Check("the cube was grabbed near, by a handle and from afar", demo.Grabs.GetValueOrDefault(ManipulationPhase.Near) == 1
            && demo.Grabs.GetValueOrDefault(ManipulationPhase.Handle) == 1 && demo.Grabs.GetValueOrDefault(ManipulationPhase.Far) == 1, string.Join(",", demo.Grabs));
        Check("Adjust showed the handles and Done hid them", adjusts == 1 && dones == 1 && handlesSeen && !demo.CubeBounds.IsVisibleInTree(), $"{adjusts} {dones} {handlesSeen}");
        Check("the corner drag scaled the cube", scale > 1.3f, scale);
        Check("the far pull moved it", farthestX > Demo.CubeHome.X + 0.03f, farthestX);
        Check("the far panel was not clicked again", demo.Presses.GetValueOrDefault("Far B") == 1 && demo.Presses.GetValueOrDefault("Far A") == 0, string.Join(",", demo.Presses));
        // The second loop plays the same: the cube is back home and in nobody's way.
        await Frames(1100);
        Check("the second loop repeats the first", demo.Presses.GetValueOrDefault("Far B") == 2 && demo.Presses.GetValueOrDefault("Far A") == 0
            && demo.Presses.GetValueOrDefault("Hold to reset") == 2 && demo.CommandRuns.GetValueOrDefault("next") == 2
            && demo.Grabs.GetValueOrDefault(ManipulationPhase.Near) == 2 && demo.Grabs.GetValueOrDefault(ManipulationPhase.Handle) == 2
            && demo.Grabs.GetValueOrDefault(ManipulationPhase.Far) == 2 && demo.Grabs.Count == 3,
            string.Join(",", demo.Presses) + " / " + string.Join(",", demo.Grabs) + " / " + string.Join(",", demo.CommandRuns));
    }
}
