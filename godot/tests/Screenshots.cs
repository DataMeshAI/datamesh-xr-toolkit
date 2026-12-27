// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Threading.Tasks;
using DataMesh.Xr.Nodes;
using Godot;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// Renders the documentation screenshots of the demo: the self-playing script on the 16 ms virtual clock, captured at
/// fixed frames, so the shots are the same on every run. Needs a renderer (not headless); see
/// <c>tests/screenshots.sh</c>.
/// </summary>
public partial class Screenshots : Node3D
{
    /// <inheritdoc />
    public override async void _Ready()
    {
        string dir = "../docs/images";
        foreach (string arg in OS.GetCmdlineUserArgs())
            if (arg.StartsWith("--out=")) dir = arg["--out=".Length..];
        var demo = GD.Load<PackedScene>("res://demo/demo.tscn").Instantiate<Demo>();
        AddChild(demo);
        await Frame();
        demo.GetNode<XrHandSim>("Sim").FixedStepMs = 16;
        // The hand menu while the right index finger pokes "Next", then the far ray on "Far B".
        await Shoot(372, $"{dir}/godot-hand-menu.png");
        await Shoot(510, $"{dir}/godot-far-ray.png");
        // The cube scaled by its corner handle while the app bar shows Done.
        await Shoot(840, $"{dir}/godot-manipulation.png");
        GetTree().Quit();
    }

    private int frame;

    private async Task Shoot(int at, string path)
    {
        while (frame < at) await Frame();
        await ToSignal(RenderingServer.Singleton, RenderingServer.SignalName.FramePostDraw);
        Image image = GetViewport().GetTexture().GetImage();
        Error e = image.SavePng(System.IO.Path.IsPathRooted(path) ? path : ProjectSettings.GlobalizePath($"res://{path}"));
        GD.Print($"screenshot {path}: {e}");
    }

    private async Task Frame()
    {
        await ToSignal(GetTree(), SceneTree.SignalName.ProcessFrame);
        frame++;
    }
}
