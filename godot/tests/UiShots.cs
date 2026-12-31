// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Threading.Tasks;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using Godot;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// Renders the pump views of conformance/ui with <see cref="XrUiHost"/> on the XREAL Aura's limits, seen from the
/// head, to compare their layout with toolkit-render's <c>PumpShotTest</c>. Needs a renderer (not headless):
/// <c>godot --path godot --resolution 1280x720 res://tests/ui_shots.tscn -- --out=&lt;dir&gt;</c>.
/// </summary>
public partial class UiShots : Node3D
{
    private static readonly string[] Views = { "pump-overview", "pump-details", "pump-sensor", "pump-record", "pump-note" };

    /// <inheritdoc />
    public override async void _Ready()
    {
        string dir = ProjectSettings.GlobalizePath("res://") + "../toolkit-render/build/godot-screenshots";
        foreach (string arg in OS.GetCmdlineUserArgs())
            if (arg.StartsWith("--out=")) dir = arg["--out=".Length..];
        DirAccess.MakeDirRecursiveAbsolute(dir);
        // The Aura's field of view is about 61 x 41 degrees: a camera of that vertical field of view at the eye.
        AddChild(new Camera3D { Fov = 40.7f, Current = true });
        AddChild(new WorldEnvironment { Environment = new Godot.Environment { BackgroundMode = Godot.Environment.BGMode.Color, BackgroundColor = new Color(0.16f, 0.17f, 0.19f) } });
        var sim = new XrHandSim { KeyboardEnabled = false };
        AddChild(sim);
        var actions = new XrActionRegistry();
        foreach (string id in new[] { "view.sensor", "view.details", "view.note", "view.record", "view.overview" })
            actions.Register(new XrAction(id, XrUiConfirm.None, _ => { }));
        actions.Register(new XrAction("record.submit", XrUiConfirm.Hold, "Submit record", _ => { }));
        var data = new MutableXrUiData();
        data.Set("pump-b.temp", new XrUiDatum("86.4", XrUiLevel.Alarm));
        data.Set("pump-b.temp.series", new XrUiDatum("rising"));
        var host = new XrUiHost { Sounds = false, HeadOverride = Transform3D.Identity };
        AddChild(host);
        host.Configure(actions, data, LayoutLimits.Of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).OrThrow(), audit: true);
        // A simulated right hand resting in view, as in the editor.
        sim.SetHand(false, new Vector3(0.22f, -0.28f, -0.45f), XrHandSim.HandPose.Open);
        foreach (string view in Views)
        {
            string json = FileAccess.GetFileAsString(ProjectSettings.GlobalizePath("res://") + "../conformance/ui/" + view + ".json");
            bool shown = await host.Submit(json);
            // After the fade in (each view but the first fades in over the transition's fadeMs).
            for (int i = 0; i < 4 || (host.FadingIn && i < 600); i++) await ToSignal(GetTree(), SceneTree.SignalName.ProcessFrame);
            await ToSignal(RenderingServer.Singleton, RenderingServer.SignalName.FramePostDraw);
            string path = $"{dir}/godot-{view}.png";
            Error e = GetViewport().GetTexture().GetImage().SavePng(path);
            GD.Print($"screenshot {path}: {(shown ? "shown" : "refused")} {e}");
        }
        GetTree().Quit();
    }
}
