// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using System.Globalization;
using DataMesh.Xr.Spec;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>How <see cref="XrDeviceProfiles"/> chose a profile.</summary>
public enum XrDeviceMatch
{
    /// <summary><see cref="XrDeviceProfiles.Override"/> was set.</summary>
    Override,

    /// <summary>The device family (and, on Android XR, the model table) named a built-in profile.</summary>
    Family,

    /// <summary>No family matched, but the runtime reported the blend mode or the field of view.</summary>
    Runtime,

    /// <summary>Nothing matched: <see cref="BuiltInDeviceProfiles.GenericOpenXr"/> as it is.</summary>
    Fallback,
}

/// <summary>What <see cref="XrDeviceProfiles.Detect"/> found: the profile, how it was chosen, and the evidence, for a diagnostics readout.</summary>
/// <param name="Profile">The device profile.</param>
/// <param name="MatchedBy">How it was chosen.</param>
/// <param name="Evidence">What detection looked at, in English, in order.</param>
public sealed record XrDetectedDevice(DeviceProfile Profile, XrDeviceMatch MatchedBy, IReadOnlyList<string> Evidence)
{
    /// <summary>For example <c>meta-quest-3 (Family)</c>.</summary>
    public string Summary => $"{Profile.Id} ({MatchedBy})";
}

/// <summary>
/// The device profile of the headset the app runs on, for <see cref="LayoutLimits.Of"/> and the validator. Detection
/// goes: <see cref="Override"/>; the existing <see cref="XrDevice.Family"/> (Meta Quest is
/// <see cref="BuiltInDeviceProfiles.MetaQuest3"/>; Android XR is the model table's profile or
/// <see cref="BuiltInDeviceProfiles.GenericAndroidXr"/>; Pico and anything else
/// <see cref="BuiltInDeviceProfiles.GenericOpenXr"/>); then the OpenXR blend mode (<c>Additive</c> optical see-through,
/// <c>AlphaBlend</c> video passthrough, <c>Opaque</c> VR) and the field of view from
/// <c>XRInterface.GetCameraProjections</c>, both marked <see cref="Source.MeasuredRuntime"/>.
/// </summary>
/// <remarks>
/// Like <see cref="XrDevice"/>, it is read on demand and cached per initialised XR interface. The names each runtime
/// reports, the blend modes and the projection field of view are expected to work and untested on a device: set
/// <see cref="Override"/> when detection is wrong, and log <see cref="Detect"/>'s evidence on your device. Profiles are
/// told apart by <see cref="DeviceProfile.Id"/>; <see cref="XrDeviceFamily"/> gets no new values.
/// </remarks>
public static class XrDeviceProfiles
{
    private static XRInterface? detectedFor;
    private static XrDetectedDevice? detected;

    /// <summary>A fixed profile instead of the detected one, or null to detect.</summary>
    public static DeviceProfile? Override { get; set; }

    /// <summary>The profile in effect: <see cref="Override"/>, else the detected one (cached per XR interface).</summary>
    public static DeviceProfile Current => Override ?? Detected.Profile;

    /// <summary>The detection result for the current XR interface (cached), ignoring <see cref="Override"/>.</summary>
    public static XrDetectedDevice Detected
    {
        get
        {
            XRInterface? xr = XRServer.PrimaryInterface is { } i && i.IsInitialized() ? i : null;
            if (detected == null || xr != detectedFor)
            {
                detected = Detect();
                detectedFor = xr;
            }
            return detected;
        }
    }

    /// <summary>Detects now, without the cache, ignoring <see cref="Override"/>.</summary>
    public static XrDetectedDevice Detect()
    {
        XRInterface? xr = XRServer.PrimaryInterface is { } i && i.IsInitialized() ? i : null;
        (string runtime, string system, string model) = XrDevice.Describe();
        return Resolve(XrDevice.Detect(), runtime, system, model, xr?.EnvironmentBlendMode, xr == null ? null : FieldOfView(xr));
    }

    /// <summary>
    /// The profile for the given signals: the pure part of detection, for tests and tools. <paramref name="override"/>
    /// wins when set. <paramref name="fovDeg"/> is ignored unless both spans are between 1 and 179 degrees.
    /// </summary>
    public static XrDetectedDevice Resolve(XrDeviceFamily family, string runtimeName, string systemName, string modelName,
        XRInterface.EnvironmentBlendModeEnum? blendMode, (double H, double V)? fovDeg, DeviceProfile? @override = null)
    {
        var evidence = new List<string> { $"runtime {Or(runtimeName)}, system {Or(systemName)}, model {Or(modelName)}" };
        if (@override != null)
        {
            evidence.Add("override set: " + @override.Id);
            return new XrDetectedDevice(@override, XrDeviceMatch.Override, evidence.AsReadOnly());
        }
        evidence.Add("family: " + family);
        DeviceProfile? fromFamily = null;
        switch (family)
        {
            case XrDeviceFamily.MetaQuest:
                fromFamily = BuiltInDeviceProfiles.MetaQuest3;
                break;
            case XrDeviceFamily.AndroidXr:
                // The model table matches Android's manufacturer and model; here every name the runtime gives stands in for both.
                string all = $"{runtimeName} {systemName} {modelName}";
                DeviceModelEntry? entry = DeviceModelTable.Match(all, all);
                fromFamily = (entry == null ? null : BuiltInDeviceProfiles.ById(entry.ProfileId)) ?? BuiltInDeviceProfiles.GenericAndroidXr;
                evidence.Add(entry != null ? $"model table: {entry.ProfileId} ({entry.Source}: {entry.Ref})" : "model table: no match");
                break;
        }
        DeviceProfile b = fromFamily ?? BuiltInDeviceProfiles.GenericOpenXr;

        DisplayKind? kind = blendMode switch
        {
            XRInterface.EnvironmentBlendModeEnum.Additive => DisplayKind.OpticalSeeThrough,
            XRInterface.EnvironmentBlendModeEnum.AlphaBlend => DisplayKind.VideoPassthrough,
            XRInterface.EnvironmentBlendModeEnum.Opaque => DisplayKind.OpaqueVr,
            _ => null,
        };
        evidence.Add("blend mode: " + (blendMode?.ToString() ?? "not read"));
        (double H, double V)? fov = fovDeg is { } f && Plausible(f.H) && Plausible(f.V) ? f : null;
        evidence.Add(fovDeg is { } g
            ? $"field of view: {Fmt(g.H)} x {Fmt(g.V)} degrees{(fov == null ? " (ignored: not plausible)" : "")}"
            : "field of view: not read");
        if (kind != null && kind != b.Display.Kind.Value)
            evidence.Add($"the runtime's display ({kind}) differs from {b.Id} ({b.Display.Kind.Value}): using the runtime's");

        DeviceProfile profile = b;
        if (kind != null || fov != null)
        {
            DeviceProfile.Builder builder = b.ToBuilder();
            if (kind != null)
            {
                string reference = "XRInterface.environment_blend_mode = " + blendMode;
                builder.DisplayKind(new Sourced<DisplayKind>(kind.Value, Source.MeasuredRuntime, reference));
                builder.AdditiveBlack(new Sourced<bool>(kind == DisplayKind.OpticalSeeThrough, Source.MeasuredRuntime, reference));
            }
            if (fov != null)
            {
                const string reference = "XRInterface.get_camera_projections";
                builder.FovHDeg(new Sourced<double>(fov.Value.H, Source.MeasuredRuntime, reference));
                builder.FovVDeg(new Sourced<double>(fov.Value.V, Source.MeasuredRuntime, reference));
            }
            profile = builder.Build();
        }
        XrDeviceMatch match = fromFamily != null ? XrDeviceMatch.Family : kind != null || fov != null ? XrDeviceMatch.Runtime : XrDeviceMatch.Fallback;
        return new XrDetectedDevice(profile, match, evidence.AsReadOnly());
    }

    /// <summary>
    /// The field of view of <paramref name="xr"/>'s views for the head camera, degrees: the horizontal and vertical
    /// extent over every view (both eyes), from <c>XRInterface.GetCameraProjections</c>; null when it reports none.
    /// </summary>
    public static (double H, double V)? FieldOfView(XRInterface xr)
    {
        Vector2 size = xr.GetRenderTargetSize();
        double aspect = size.Y > 0 ? size.X / size.Y : 1.0;
        var projections = new List<Projection>();
        foreach (Projection p in xr.GetCameraProjections("head", aspect, 0.05, 100.0)) projections.Add(p);
        return projections.Count == 0 ? null : FieldOfView(projections);
    }

    /// <summary>
    /// The field of view of perspective <paramref name="projections"/>, degrees: the widest left, right, up and down
    /// edges over all of them, added up. A projection that is not a perspective one is skipped; null when none is.
    /// </summary>
    public static (double H, double V)? FieldOfView(IReadOnlyList<Projection> projections)
    {
        double left = 0, right = 0, up = 0, down = 0;
        bool any = false;
        foreach (Projection p in projections)
        {
            // OpenGL style: x_ndc = (m00 x + m20 z) / -z, so the edges sit at tan = (m20 -+ 1) / m00 (and m11, m21 vertically).
            double m00 = p.X.X, m11 = p.Y.Y, m20 = p.Z.X, m21 = p.Z.Y;
            if (!(m00 > 0) || !(m11 > 0) || p.Z.W == 0) continue; // not a perspective projection
            any = true;
            left = Math.Max(left, Math.Atan((1 - m20) / m00));
            right = Math.Max(right, Math.Atan((1 + m20) / m00));
            down = Math.Max(down, Math.Atan((1 - m21) / m11));
            up = Math.Max(up, Math.Atan((1 + m21) / m11));
        }
        if (!any) return null;
        const double deg = 180.0 / Math.PI;
        return ((left + right) * deg, (up + down) * deg);
    }

    private static bool Plausible(double d) => double.IsFinite(d) && d >= 1 && d <= 179;

    private static string Or(string s) => s.Length == 0 ? "?" : s;

    private static string Fmt(double d) => d.ToString("0.0", CultureInfo.InvariantCulture);
}
