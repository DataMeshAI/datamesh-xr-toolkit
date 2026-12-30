// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using DataMesh.Xr.Input;
using DataMesh.Xr.Spec;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>The headset families the add-on gives starting-point profiles for.</summary>
public enum XrDeviceFamily
{
    /// <summary>Not recognised, or no XR session (editor, desktop, headless): the shared defaults apply.</summary>
    Unknown,

    /// <summary>Android XR headsets and glasses.</summary>
    AndroidXr,

    /// <summary>Meta Quest headsets.</summary>
    MetaQuest,

    /// <summary>Pico headsets.</summary>
    Pico,
}

/// <summary>
/// Which headset family the app runs on, read from the primary XR interface's system info (the OpenXR runtime and
/// system names) and the device model. Like <see cref="XrStyle"/>, it is read on demand, so it settles once the XR
/// session starts. The names each runtime reports have not been checked on every device yet: set
/// <see cref="Override"/> when the detection is wrong, and check <see cref="Describe"/> on your device.
/// </summary>
public static class XrDevice
{
    private static XRInterface? detectedFor;
    private static XrDeviceFamily detected;

    /// <summary>A fixed family instead of the detected one, or null to detect.</summary>
    public static XrDeviceFamily? Override { get; set; }

    /// <summary>
    /// The family in effect: <see cref="Override"/>, else the detected one. Detection runs once per initialised XR
    /// interface and is cached, so reading this every frame is cheap.
    /// </summary>
    public static XrDeviceFamily Family
    {
        get
        {
            if (Override is XrDeviceFamily o) return o;
            XRInterface? xr = XRServer.PrimaryInterface is { } i && i.IsInitialized() ? i : null;
            if (xr == null) return XrDeviceFamily.Unknown;
            if (xr != detectedFor)
            {
                detected = Detect();
                detectedFor = xr;
            }
            return detected;
        }
    }

    /// <summary>
    /// The names detection looks at, for logging on a device: the runtime name, the system name and the model, or
    /// empty strings when there is no initialised XR interface.
    /// </summary>
    public static (string Runtime, string System, string Model) Describe()
    {
        if (XRServer.PrimaryInterface is not { } xr || !xr.IsInitialized()) return ("", "", "");
        Godot.Collections.Dictionary info = xr.GetSystemInfo();
        string Get(string key) => info.TryGetValue(key, out Variant v) ? v.AsString() : "";
        return (Get("XRRuntimeName"), Get("OpenXRSystemName"), OS.GetModelName());
    }

    /// <summary>
    /// Detects the family now, without the cache (ignoring <see cref="Override"/>); <see cref="XrDeviceFamily.Unknown"/>
    /// without an initialised XR interface.
    /// </summary>
    public static XrDeviceFamily Detect()
    {
        if (XRServer.PrimaryInterface is not { } xr || !xr.IsInitialized()) return XrDeviceFamily.Unknown;
        var (runtime, system, model) = Describe();
        return FamilyFor(runtime, system, model);
    }

    /// <summary>
    /// The family for the given names (case does not matter): Meta's runtime (<c>Oculus</c>, <c>Meta</c>) or a
    /// <c>Quest</c> model is <see cref="XrDeviceFamily.MetaQuest"/>; <c>Pico</c> is <see cref="XrDeviceFamily.Pico"/>;
    /// a runtime or system named <c>Android XR</c> is <see cref="XrDeviceFamily.AndroidXr"/>; anything else is
    /// <see cref="XrDeviceFamily.Unknown"/>.
    /// </summary>
    public static XrDeviceFamily FamilyFor(string? runtimeName, string? systemName = null, string? modelName = null)
    {
        string all = $"{runtimeName} {systemName} {modelName}".ToLowerInvariant();
        bool Has(string s) => all.Contains(s, StringComparison.Ordinal);
        if (Has("oculus") || Has("meta") || Has("quest")) return XrDeviceFamily.MetaQuest;
        if (Has("pico")) return XrDeviceFamily.Pico;
        if (Has("android xr") || Has("androidxr") || Has("android_xr")) return XrDeviceFamily.AndroidXr;
        return XrDeviceFamily.Unknown;
    }

    /// <summary>
    /// Whether a gamepad with this name (<c>Input.GetJoyName</c>) is a headset registering itself as a gamepad rather
    /// than a real controller: XREAL devices do (case does not matter). <see cref="XrInputModality"/> ignores such
    /// devices; skip them too when you decide whether a controller is connected.
    /// </summary>
    public static bool IsHeadsetGamepad(string? joypadName) =>
        joypadName != null && BuiltInDeviceProfiles.XrealAura.Input.HeadsetRegistersAsGamepad?.Value == true &&
        joypadName.Contains("xreal", StringComparison.OrdinalIgnoreCase);
}

/// <summary>
/// System-gesture mitigations for <see cref="XrHandMenu"/>. All three headset families have a system gesture that
/// starts like the hand menu's (an open palm toward the eye, then a pinch opens the system UI), so the profiles for
/// them raise the menu on one hand only, hide it while its hand pinches and wait longer before showing it. These are
/// starting points: tune them on each device you ship on.
/// </summary>
/// <param name="OnlySide">The one hand that raises the menu, or null for both.</param>
/// <param name="PinchSuppressM">
/// A palm whose thumb and index tips are closer than this (metres) does not raise the menu, and a shown menu hides when
/// its hand pinches; 0 turns it off.
/// </param>
/// <param name="DwellMs">How long the palm must stay up before the menu shows, milliseconds.</param>
public sealed record XrHandMenuProfile(HandSide? OnlySide, float PinchSuppressM, long DwellMs)
{
    /// <summary>The shared defaults (as the Kotlin toolkit): both hands, no pinch suppression, 300 ms.</summary>
    public static readonly XrHandMenuProfile Default = new(null, 0f, 300);

    /// <summary>
    /// Headsets with a palm-and-pinch system gesture: the left hand only (the right hand is left to the system), 35 mm
    /// pinch suppression (the pinch release distance) and a 500 ms dwell.
    /// </summary>
    public static readonly XrHandMenuProfile SystemGesture = new(HandSide.Left, 0.035f, 500);

    /// <summary>
    /// The starting point for <paramref name="family"/>: <see cref="SystemGesture"/> for Android XR, Meta Quest and
    /// Pico, <see cref="Default"/> otherwise (editor, desktop, tests).
    /// </summary>
    public static XrHandMenuProfile For(XrDeviceFamily family) => family switch
    {
        XrDeviceFamily.AndroidXr => For(BuiltInDeviceProfiles.GenericAndroidXr),
        XrDeviceFamily.MetaQuest => For(BuiltInDeviceProfiles.MetaQuest3),
        // No Pico profile yet (it maps to GenericOpenXr, which states no gestures); Pico has a similar system gesture.
        XrDeviceFamily.Pico => SystemGesture,
        _ => Default,
    };

    /// <summary>
    /// The starting point for a device <paramref name="profile"/>: <see cref="SystemGesture"/> when it lists a system
    /// gesture (<see cref="InputSpec.SystemGestures"/>), <see cref="Default"/> otherwise.
    /// </summary>
    public static XrHandMenuProfile For(DeviceProfile profile) =>
        profile.Input.SystemGestures is { Value.Count: > 0 } ? SystemGesture : Default;
}
