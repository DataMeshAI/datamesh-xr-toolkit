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
/// <c>tests/screenshots.sh</c>. With <c>--frames=&lt;dir&gt;</c> it writes the frame sequences behind the docs' building-block
/// previews instead (<c>&lt;dir&gt;/&lt;clip&gt;/f0000.png ...</c>, see <c>scripts/record-blocks.sh</c>).
/// </summary>
public partial class Screenshots : Node3D
{
    /// <inheritdoc />
    public override async void _Ready()
    {
        string dir = "../docs/images";
        string? frames = null;
        foreach (string arg in OS.GetCmdlineUserArgs())
        {
            if (arg.StartsWith("--out=")) dir = arg["--out=".Length..];
            if (arg.StartsWith("--frames=")) frames = arg["--frames=".Length..];
        }
        var demo = GD.Load<PackedScene>("res://demo/demo.tscn").Instantiate<Demo>();
        AddChild(demo);
        await Frame();
        demo.GetNode<XrHandSim>("Sim").FixedStepMs = 16;
        if (frames != null)
        {
            // Frame ranges of the 16 ms script (one PNG every `every` frames): buttons and the pinch-drag stick, the
            // hand menu, the far ray, and the cube (grab, handles, far move) as a time lapse.
            await Clip(frames, "godot-stick-buttons", 37, 281, 4);
            await Clip(frames, "godot-hand-menu", 306, 438, 4);
            await Clip(frames, "godot-far-ray", 456, 556, 4);
            await Clip(frames, "godot-manipulation", 616, 1096, 8);
            GetTree().Quit();
            return;
        }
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

    private async Task Clip(string dir, string name, int from, int to, int every)
    {
        string d = System.IO.Path.Combine(dir, name);
        System.IO.Directory.CreateDirectory(d);
        for (int n = 0, at = from; at <= to; at += every, n++)
            await Shoot(at, System.IO.Path.Combine(d, $"f{n:D4}.png"));
    }

    private async Task Frame()
    {
        await ToSignal(GetTree(), SceneTree.SignalName.ProcessFrame);
        frame++;
    }
}
