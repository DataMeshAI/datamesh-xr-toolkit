// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using Godot;

namespace DataMesh.Xr.Nodes;

/// <summary>Options for <see cref="XrSession.Start"/>.</summary>
/// <param name="PreferPassthrough">
/// Show the room: pick the <c>AlphaBlend</c> blend mode (video passthrough), else <c>Additive</c> (optical see-through
/// glasses), with a transparent background. False: the opaque mode, for an immersive app.
/// </param>
/// <param name="RenderScale">
/// The OpenXR render target size multiplier to set, or null to leave the runtime's. A value to choose per device; the
/// toolkit sets no default.
/// </param>
/// <param name="RequestHandTracking">On Android, ask for the hand-tracking permission (<see cref="XrSession.HandTrackingPermission"/>) if it is not granted yet.</param>
public sealed record XrSessionOptions(bool PreferPassthrough = true, double? RenderScale = null, bool RequestHandTracking = true);

/// <summary>
/// The XR session set-up every app repeats: enter XR when an OpenXR runtime is running, pick the blend mode (with
/// passthrough <c>AlphaBlend</c>, then <c>Additive</c>, with a transparent background), ask for the hand-tracking
/// permission on Android, and tell the app when to pause: <see cref="Paused"/> when the session loses focus (the system
/// shows its own UI over the app: OpenXR <c>session_visible</c>), stops, or the app goes to the background;
/// <see cref="Resumed"/> once the session has focus again and the app is in the foreground. Each is raised once per
/// change, however many of the sources report it.
/// </summary>
/// <remarks>
/// Without an OpenXR runtime (the editor, a desktop, headless tests) <see cref="Start"/> returns false and changes
/// nothing in the viewport; the app's background pause and resume are still reported. Expected to work on devices, not
/// yet tested on one. The permission prompt can only be seen on a device.
/// </remarks>
public static class XrSession
{
    /// <summary>The Android permission for hand tracking that Android XR asks for at run time.</summary>
    public const string HandTrackingPermission = "android.permission.HAND_TRACKING";

    private static readonly XRInterface.EnvironmentBlendModeEnum[] PassthroughOrder =
        { XRInterface.EnvironmentBlendModeEnum.AlphaBlend, XRInterface.EnvironmentBlendModeEnum.Additive };

    private static bool unfocused, background;
    private static OpenXRInterface? connected;
    private static XrSessionWatcher? watcher;

    /// <summary>Raised when the app should pause (once per change).</summary>
    public static event Action? Paused;

    /// <summary>Raised when the app may carry on after <see cref="Paused"/> (once per change).</summary>
    public static event Action? Resumed;

    /// <summary>Whether the app should be paused now.</summary>
    public static bool IsPaused => unfocused || background;

    /// <summary>Whether the latest <see cref="Start"/> entered XR.</summary>
    public static bool InXr { get; private set; }

    /// <summary>The blend mode the latest <see cref="Start"/> set, or null when it did not enter XR.</summary>
    public static XRInterface.EnvironmentBlendModeEnum? BlendMode { get; private set; }

    /// <summary>Whether the room shows through: in XR with the <c>AlphaBlend</c> or <c>Additive</c> blend mode.</summary>
    public static bool Passthrough => BlendMode is XRInterface.EnvironmentBlendModeEnum.AlphaBlend or XRInterface.EnvironmentBlendModeEnum.Additive;

    /// <summary>Whether hand tracking is permitted: always off Android; on Android, whether <see cref="HandTrackingPermission"/> is granted.</summary>
    public static bool HandTrackingPermitted =>
        !OS.HasFeature("android") || Array.IndexOf(OS.GetGrantedPermissions(), HandTrackingPermission) >= 0;

    /// <summary>
    /// Sets up the session for <paramref name="view"/> (usually <c>GetViewport()</c>) and returns whether it entered
    /// XR. Call it once at start-up, from the scene's <c>_Ready</c>. Pause and resume are reported from then on.
    /// </summary>
    public static bool Start(Viewport view, XrSessionOptions? options = null)
    {
        XrSessionOptions o = options ?? new XrSessionOptions();
        Watch(view);
        XRInterface? xr = XRServer.FindInterface("OpenXR");
        InXr = false;
        BlendMode = null;
        if (xr == null || !xr.IsInitialized()) return false;
        if (o.RequestHandTracking && !HandTrackingPermitted) OS.RequestPermission(HandTrackingPermission);
        if (xr is OpenXRInterface openxr)
        {
            if (o.RenderScale is double scale) openxr.RenderTargetSizeMultiplier = scale;
            if (connected != openxr)
            {
                openxr.SessionVisible += OnSessionVisible;
                openxr.SessionFocussed += OnSessionFocussed;
                openxr.SessionStopping += OnSessionVisible;
                connected = openxr;
            }
        }
        List<XRInterface.EnvironmentBlendModeEnum> supported = ToModes(xr.GetSupportedEnvironmentBlendModes());
        Configure(view, supported, o, mode =>
        {
            if (supported.Contains(mode)) xr.EnvironmentBlendMode = mode;
            return xr.EnvironmentBlendMode;
        });
        return true;
    }

    /// <summary>
    /// The viewport's part of <see cref="Start"/>, once an initialised interface supports <paramref name="supported"/>:
    /// XR on, the blend mode picked and handed to <paramref name="setMode"/> (which returns the mode in effect after it),
    /// and the background transparent when the room shows through.
    /// </summary>
    internal static void Configure(Viewport view, IReadOnlyCollection<XRInterface.EnvironmentBlendModeEnum> supported, XrSessionOptions o,
        Func<XRInterface.EnvironmentBlendModeEnum, XRInterface.EnvironmentBlendModeEnum> setMode)
    {
        view.UseXR = true;
        BlendMode = setMode(PickBlendMode(supported, o.PreferPassthrough));
        view.TransparentBg = Passthrough;
        InXr = true;
    }

    /// <summary>The blend modes an interface reports (<see cref="XRInterface.GetSupportedEnvironmentBlendModes"/>) as enum values.</summary>
    internal static List<XRInterface.EnvironmentBlendModeEnum> ToModes(Godot.Collections.Array modes)
    {
        var list = new List<XRInterface.EnvironmentBlendModeEnum>(modes.Count);
        foreach (Variant m in modes) list.Add((XRInterface.EnvironmentBlendModeEnum)m.AsInt32());
        return list;
    }

    /// <summary>
    /// The blend mode to use among <paramref name="supported"/>: with <paramref name="preferPassthrough"/>,
    /// <c>AlphaBlend</c>, else <c>Additive</c>; otherwise, or when neither is supported, <c>Opaque</c>.
    /// </summary>
    public static XRInterface.EnvironmentBlendModeEnum PickBlendMode(IReadOnlyCollection<XRInterface.EnvironmentBlendModeEnum> supported, bool preferPassthrough)
    {
        if (preferPassthrough)
        {
            foreach (var m in PassthroughOrder)
            {
                foreach (var s in supported)
                    if (s == m) return m;
            }
        }
        return XRInterface.EnvironmentBlendModeEnum.Opaque;
    }

    private static void Watch(Viewport view)
    {
        if (watcher != null && GodotObject.IsInstanceValid(watcher)) return;
        watcher = new XrSessionWatcher { Name = "XrSessionWatcher", ProcessMode = Node.ProcessModeEnum.Always };
        // Deferred: Start is called from _Ready, while the parent may still be setting up its children.
        view.CallDeferred(Node.MethodName.AddChild, watcher);
    }

    /// <summary>The OpenXR session became visible without focus, or is stopping.</summary>
    internal static void OnSessionVisible() => Set(true, background);

    /// <summary>The OpenXR session has focus.</summary>
    internal static void OnSessionFocussed() => Set(false, background);

    /// <summary>The app went to the background (true) or came back (false).</summary>
    internal static void OnBackground(bool inBackground) => Set(unfocused, inBackground);

    /// <summary>The node <see cref="Start"/> added, or null (for tests).</summary>
    internal static Node? WatcherNode => watcher;

    /// <summary>Forgets the state and the handlers (for tests).</summary>
    internal static void Reset()
    {
        unfocused = background = false;
        Paused = null;
        Resumed = null;
        InXr = false;
        BlendMode = null;
        if (watcher != null && GodotObject.IsInstanceValid(watcher)) watcher.QueueFree();
        watcher = null;
    }

    private static void Set(bool nowUnfocused, bool nowBackground)
    {
        bool was = IsPaused;
        unfocused = nowUnfocused;
        background = nowBackground;
        if (IsPaused == was) return;
        if (IsPaused) Paused?.Invoke();
        else Resumed?.Invoke();
    }
}
