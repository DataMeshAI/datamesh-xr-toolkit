// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using Godot;
using Pose = DataMesh.Xr.Nodes.XrHandSim.HandPose;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// The renderer's view transition and geometry probe in the engine, on the 16 ms virtual clock: a view submitted while
/// a pinch holds a control waits until the pinch lets go (or for <c>deferMaxMs</c>), its cards fade in and take no
/// presses until they have, the same view again from the same head keeps its card in place without a fade, and a view
/// the probe refuses is not shown.
/// </summary>
public partial class UiTransitionTest : XrTest
{
    private XrHandSim sim = null!;

    private static string Fixture(string name) =>
        FileAccess.GetFileAsString(ProjectSettings.GlobalizePath("res://") + "../conformance/ui/" + name + ".json");

    /// <inheritdoc />
    protected override async Task Run()
    {
        sim = new XrHandSim { KeyboardEnabled = false };
        AddChild(sim);
        sim.FixedStepMs = 16;
        var calls = new List<XrActionCall>();
        var actions = new XrActionRegistry();
        foreach (string id in new[] { "view.sensor", "view.details", "view.note", "view.record", "view.overview" })
            actions.Register(new XrAction(id, XrUiConfirm.None, calls.Add));
        actions.Register(new XrAction("record.submit", XrUiConfirm.Hold, "Submit record", calls.Add));
        var data = new MutableXrUiData();
        data.Set("pump-b.temp", new XrUiDatum("86.4", XrUiLevel.Alarm));
        data.Set("pump-b.temp.series", new XrUiDatum("rising"));
        LayoutLimits limits = LayoutLimits.Of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).OrThrow();
        var host = new XrUiHost { Sounds = false, HeadOverride = Transform3D.Identity };
        AddChild(host);
        host.Configure(actions, data, limits, audit: true);
        var hostRejected = new List<XrUiRejection>();
        host.OnRejected += hostRejected.Add;
        var shownSignals = new List<string>();
        host.ViewShown += shownSignals.Add;
        sim.SetHand(true, new Vector3(-0.4f, -0.5f, 0), Pose.Open);
        sim.SetHand(false, new Vector3(0.4f, -0.5f, 0), Pose.Open);

        Check("the record view is shown at once", await host.Submit(Fixture("pump-record")) && host.Doc?.Id == "pump-alarm.record");
        Check("the first view does not fade", !host.FadingIn);
        await Settle(host);

        // A pinch held on Submit while a new view arrives: the view waits for the release.
        XrButton3D submit = host.Buttons.Single(b => b.Node.Label == "Submit").Button;
        Vector3 at = submit.GlobalTransform * new Vector3(0, 0, 0.02f);
        await Hand(at, Pose.Open, 3);
        await Hand(at, Pose.Pinch, 3);
        Check("the pinch holds Submit", submit.RawDown);
        Task<bool> note = host.Submit(Fixture("pump-note"));
        await UntilPending(host, "pump-alarm.note");
        await Hand(at, Pose.Pinch, 20);
        Check("the note view waits while the pinch is held", !note.IsCompleted && host.Doc?.Id == "pump-alarm.record" && host.PendingViewId == "pump-alarm.note",
            $"{note.IsCompleted} {host.Doc?.Id} {host.PendingViewId}");
        calls.Clear();
        shownSignals.Clear();
        await Hand(at, Pose.Open, 2);
        Check("after the release it is shown", note.IsCompleted && note.Result && host.Doc?.Id == "pump-alarm.note" && host.PendingViewId == null);
        Check("ViewShown is emitted at the swap", shownSignals.SequenceEqual(new[] { "pump-alarm.note" }), string.Join(", ", shownSignals));
        Check("the release ran nothing", calls.Count == 0, string.Join(", ", calls));
        Check("the note card is not kept (its size changed): it fades in", host.FadingIn && !host.KeptCards[0]);
        XrPanel back = host.Cards[0].GetNode<XrPanel>("Back");
        float opacity = back.Material.GetShaderParameter("opacity").AsSingle();
        Check("the card starts faded out", opacity < 0.5f, opacity);
        Check("its controls take no presses while it fades", host.Buttons.All(b => b.Button.Locked));
        await Hand(new Vector3(0.4f, -0.5f, 0), Pose.Open, 16);
        Check("the fade ends after fadeMs", !host.FadingIn && back.Material.GetShaderParameter("opacity").AsSingle() == 1f);
        await Settle(host);
        Check("then the controls take presses", host.Buttons.All(b => !b.Button.Locked));

        // The same view again from the same head: its card keeps its place and does not fade.
        Vector3 before = host.Cards[0].GlobalPosition;
        Check("the same view again is shown", await host.Submit(Fixture("pump-note")));
        Check("its card is kept, in place, without a fade", host.KeptCards[0] && !host.FadingIn && host.Cards[0].GlobalPosition.DistanceTo(before) < 1e-5f);
        await Settle(host);

        // Held past deferMaxMs: swapped in anyway; the hand still pinching runs nothing when it lets go.
        host.Transition = new XrUiViewTransition(new XrUiViewTransitionConfig(deferMaxMs: 300));
        host.Clear();
        Check("record again", await host.Submit(Fixture("pump-record")));
        await Settle(host);
        submit = host.Buttons.Single(b => b.Node.Label == "Submit").Button;
        at = submit.GlobalTransform * new Vector3(0, 0, 0.02f);
        await Hand(at, Pose.Open, 3);
        await Hand(at, Pose.Pinch, 3);
        Task<bool> again = host.Submit(Fixture("pump-overview"));
        await UntilPending(host, "pump-alarm.overview");
        await Hand(at, Pose.Pinch, 10);
        Check("it still waits", !again.IsCompleted, hostRejected.LastOrDefault());
        await Hand(at, Pose.Pinch, 15);
        Check("past deferMaxMs it is swapped in anyway", again.IsCompleted && again.Result && host.Transition.Forced && host.Doc?.Id == "pump-alarm.overview");
        calls.Clear();
        await Hand(at, Pose.Pinch, 30);
        await Hand(at, Pose.Open, 3);
        Check("the held pinch runs nothing on the new view", calls.Count == 0, string.Join(", ", calls));
        await Hand(new Vector3(0.4f, -0.5f, 0), Pose.Open, 5);

        // A later view replaces one still waiting: the first submit returns false.
        await Settle(host);
        XrButton3D details = host.Buttons.Single(b => b.Node.Label == "Details").Button;
        at = details.GlobalTransform * new Vector3(0, 0, 0.02f);
        await Hand(at, Pose.Open, 3);
        await Hand(at, Pose.Pinch, 3);
        Check("the pinch holds Details", details.RawDown);
        Task<bool> first = host.Submit(Fixture("pump-details"));
        await UntilPending(host, "pump-alarm.details");
        Check("details waits", !first.IsCompleted && host.PendingViewId == "pump-alarm.details", $"{host.Doc?.Id} {details.RawDown}");
        Task<bool> second = host.Submit(Fixture("pump-sensor"));
        for (int i = 0; i < 30 && host.PendingViewId != "pump-alarm.sensor"; i++) await Frames(1);
        Check("the first waiting view is dropped", first.IsCompleted && !first.Result && host.PendingViewId == "pump-alarm.sensor");
        await Hand(at, Pose.Open, 3);
        await Hand(new Vector3(0.4f, -0.5f, 0), Pose.Open, 3);
        bool[] results = await Task.WhenAll(first, second);
        Check("only the latest waiting view is shown", !results[0] && results[1] && host.Doc?.Id == "pump-alarm.sensor", $"{results[0]} {results[1]} {host.Doc?.Id}");

        // Without a fade (fadeMs 0) a card still keeps its place.
        host.Transition = new XrUiViewTransition(new XrUiViewTransitionConfig(fadeMs: 0));
        host.Clear();
        await host.Submit(Fixture("pump-note"));
        Check("with fadeMs 0 the same card is still kept", await host.Submit(Fixture("pump-note")) && host.KeptCards[0] && !host.FadingIn);

        // XrUiViewTransition.None: at once, without a fade.
        host.Transition = XrUiViewTransition.None;
        host.Clear();
        await host.Submit(Fixture("pump-record"));
        Check("None swaps in without a fade", await host.Submit(Fixture("pump-note")) && !host.FadingIn);

        // The geometry probe: a row the app puts into the keep-out is refused.
        var probed = new XrUiHost { Sounds = false, HeadOverride = Transform3D.Identity };
        AddChild(probed);
        var check = new XrUiPreDisplayCheck(audit: true, probe: new XrUiProbeConfig(BelowTopDeg: 4.0));
        probed.Configure(actions, data, limits, check.Check);
        var rejected = new List<XrUiRejection>();
        probed.OnRejected += rejected.Add;
        Check("a view the probe refuses is not shown", !await probed.Submit(Fixture("pump-overview")) && probed.Doc == null &&
            rejected.Count == 1 && rejected[0].Errors.Any(i => i.Code == "probe.keep-out"), rejected.FirstOrDefault());
        Check("the report has the probe's", check.Last?.Probe is { Ok: false } && check.Last.ProbeNanos > 0);
        // The default check probes too, and passes the pump views on the Aura.
        Check("the default check passes the overview", await host.Submit(Fixture("pump-overview")));
    }

    /// <summary>Waits (bounded) until the check on the thread pool has passed <paramref name="viewId"/> and it waits for the hands.</summary>
    private async Task UntilPending(XrUiHost host, string viewId)
    {
        for (int i = 0; i < 120 && host.PendingViewId != viewId; i++) await Frames(1);
    }

    private async Task Settle(XrUiHost host)
    {
        for (int i = 0; i < 60 && (host.Arming || host.FadingIn); i++) await Frames(1);
    }

    private async Task Hand(Vector3 at, Pose pose, int frames = 1)
    {
        sim.SetHand(false, at, pose);
        await Frames(frames);
    }
}
