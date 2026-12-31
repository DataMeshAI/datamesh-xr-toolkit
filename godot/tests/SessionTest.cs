// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Linq;
using System.Threading.Tasks;
using DataMesh.Xr.Nodes;
using Godot;
using Mode = Godot.XRInterface.EnvironmentBlendModeEnum;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>XrSession: no XR without a runtime, the blend-mode order, and pause and resume raised once per change.</summary>
public partial class SessionTest : XrTest
{
    /// <inheritdoc />
    protected override async Task Run()
    {
        XrSession.Reset();
        bool transparent = GetViewport().TransparentBg;
        Check("headless: no XR", !XrSession.Start(GetViewport()) && !XrSession.InXr && XrSession.BlendMode == null && !XrSession.Passthrough);
        Check("the viewport is left alone", !GetViewport().UseXR && GetViewport().TransparentBg == transparent);
        Check("hand tracking is permitted off Android", XrSession.HandTrackingPermitted);

        Check("video passthrough first", XrSession.PickBlendMode(new[] { Mode.Opaque, Mode.Additive, Mode.AlphaBlend }, true) == Mode.AlphaBlend);
        Check("then additive (optical see-through)", XrSession.PickBlendMode(new[] { Mode.Opaque, Mode.Additive }, true) == Mode.Additive);
        Check("opaque when neither", XrSession.PickBlendMode(new[] { Mode.Opaque }, true) == Mode.Opaque);
        Check("opaque when passthrough is not wanted", XrSession.PickBlendMode(new[] { Mode.AlphaBlend, Mode.Additive }, false) == Mode.Opaque);
        Check("opaque for an empty list", XrSession.PickBlendMode(System.Array.Empty<Mode>(), true) == Mode.Opaque);

        // The viewport's part, as Start does it once an interface is up (a fake runtime: headless has none).
        var view = new SubViewport { Size = new Vector2I(64, 64) };
        AddChild(view);
        Mode set = Mode.Opaque;
        XrSession.Configure(view, XrSession.ToModes(new Godot.Collections.Array { (int)Mode.Opaque, (int)Mode.Additive }), new XrSessionOptions(),
            m => set = m);
        Check("glasses: additive, XR on, transparent", set == Mode.Additive && XrSession.BlendMode == Mode.Additive && XrSession.Passthrough
            && XrSession.InXr && view.UseXR && view.TransparentBg);
        XrSession.Configure(view, new[] { Mode.Opaque, Mode.AlphaBlend }, new XrSessionOptions(PreferPassthrough: false), m => set = m);
        Check("immersive: opaque, not transparent", set == Mode.Opaque && !XrSession.Passthrough && !view.TransparentBg);
        XrSession.Configure(view, new[] { Mode.Opaque, Mode.AlphaBlend }, new XrSessionOptions(), m => Mode.Opaque);
        Check("a runtime that keeps opaque: what it reports is used", XrSession.BlendMode == Mode.Opaque && !view.TransparentBg);
        Check("the reported modes become enum values", XrSession.ToModes(new Godot.Collections.Array { 0, 1, 2 })
            .SequenceEqual(new[] { Mode.Opaque, Mode.Additive, Mode.AlphaBlend }));
        view.UseXR = false;
        view.QueueFree();

        await Frames(1);
        Node? watcher = XrSession.WatcherNode;
        Check("a watcher node is added for the app's notifications", watcher != null && watcher.IsInsideTree() && watcher.ProcessMode == ProcessModeEnum.Always);
        XrSession.Start(GetViewport());
        await Frames(1);
        Check("a second start adds no second watcher", XrSession.WatcherNode == watcher && GetViewport().GetChildren().Count(n => n is XrSessionWatcher) == 1);

        int paused = 0, resumed = 0;
        XrSession.Paused += () => paused++;
        XrSession.Resumed += () => resumed++;
        // The system UI over the app, then the app in the background, as both arrive on a headset.
        XrSession.OnSessionVisible();
        watcher!.Notification((int)NotificationApplicationPaused);
        Check("paused once for two sources", paused == 1 && resumed == 0 && XrSession.IsPaused, (paused, resumed));
        watcher.Notification((int)NotificationApplicationResumed);
        Check("back in the foreground but not focused: still paused", resumed == 0 && XrSession.IsPaused);
        XrSession.OnSessionFocussed();
        Check("resumed once with focus", paused == 1 && resumed == 1 && !XrSession.IsPaused, (paused, resumed));
        XrSession.OnSessionFocussed();
        Check("focus again raises nothing", resumed == 1);
        watcher.Notification((int)NotificationApplicationPaused);
        watcher.Notification((int)NotificationApplicationResumed);
        Check("the background alone pauses and resumes", paused == 2 && resumed == 2, (paused, resumed));
        XrSession.Reset();
        await Frames(2);
    }
}
