// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using DataMesh.Xr.Themes;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>
/// The theme the add-on's nodes draw with. Optical see-through headsets blend additively (black is transparent, light
/// is the ink) and get <see cref="XrThemes.Additive"/>; video see-through and opaque headsets get
/// <see cref="XrThemes.Passthrough"/>. The choice follows the primary XR interface's environment blend mode, read
/// every frame, so it settles once the XR session starts. Set <see cref="Override"/> to choose yourself (any preset or
/// your own <see cref="XrTheme"/>).
/// </summary>
public static class XrStyle
{
    private static XrTheme? overrideTheme;

    /// <summary>Raised when <see cref="Override"/> changes.</summary>
    public static event Action? Changed;

    /// <summary>A fixed theme instead of the automatic choice, or null for automatic.</summary>
    public static XrTheme? Override
    {
        get => overrideTheme;
        set { overrideTheme = value; Changed?.Invoke(); }
    }

    /// <summary>
    /// The blend mode of the primary XR interface, or null when there is none or it is not initialised (desktop, editor,
    /// headless).
    /// </summary>
    public static XRInterface.EnvironmentBlendModeEnum? CurrentBlendMode =>
        XRServer.PrimaryInterface is { } xr && xr.IsInitialized() ? xr.EnvironmentBlendMode : null;

    /// <summary>The theme in effect: <see cref="Override"/>, else the preset for <see cref="CurrentBlendMode"/>.</summary>
    public static XrTheme Theme => overrideTheme ?? ForBlendMode(CurrentBlendMode);

    /// <summary>
    /// The preset for a Godot blend mode (<see cref="XrThemes.ForBlendMode"/>): <c>Additive</c> -> Additive;
    /// <c>AlphaBlend</c> and <c>Opaque</c> -> Passthrough; no XR (null) -> Additive, the toolkit's default.
    /// </summary>
    public static XrTheme ForBlendMode(XRInterface.EnvironmentBlendModeEnum? mode) => mode switch
    {
        null => XrThemes.Additive,
        XRInterface.EnvironmentBlendModeEnum.Additive => XrThemes.ForBlendMode(XrBlendMode.Additive),
        XRInterface.EnvironmentBlendModeEnum.AlphaBlend => XrThemes.ForBlendMode(XrBlendMode.AlphaBlend),
        _ => XrThemes.ForBlendMode(XrBlendMode.Opaque),
    };
}
