// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Threading.Tasks;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Themes;
using Godot;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>The theme follows the environment blend mode, an override wins, and nodes draw with it.</summary>
public partial class ThemeTest : XrTest
{
    /// <inheritdoc />
    protected override async Task Run()
    {
        Check("additive display -> Additive", XrStyle.ForBlendMode(XRInterface.EnvironmentBlendModeEnum.Additive) == XrThemes.Additive);
        Check("video see-through -> Passthrough", XrStyle.ForBlendMode(XRInterface.EnvironmentBlendModeEnum.AlphaBlend) == XrThemes.Passthrough);
        Check("opaque -> Passthrough", XrStyle.ForBlendMode(XRInterface.EnvironmentBlendModeEnum.Opaque) == XrThemes.Passthrough);
        Check("no XR -> Additive", XrStyle.ForBlendMode(null) == XrThemes.Additive);
        Check("headless has no blend mode", XrStyle.CurrentBlendMode == null);
        Check("automatic choice headless", XrStyle.Theme == XrThemes.Additive);
        int changed = 0;
        XrStyle.Changed += () => changed++;
        XrStyle.Override = XrThemes.Passthrough;
        Check("override wins", XrStyle.Theme == XrThemes.Passthrough && changed == 1);

        // A button paints with the theme in effect.
        var button = new XrButton3D { Text = "Theme" };
        AddChild(button);
        await Frames(2);
        Check("button fill from the override", button.Face.Fill == XrThemes.Passthrough.Colors.Panel.ToGodot(), button.Face.Fill);
        XrStyle.Override = null;
        await Frames(2);
        Check("back to automatic", XrStyle.Theme == XrThemes.Additive && changed == 2);
        Check("button follows", button.Face.Fill == XrThemes.Additive.Colors.Panel.ToGodot(), button.Face.Fill);
    }
}
