// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable

using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using DataMesh.Xr.Tests.Spec;
using Xunit;

namespace DataMesh.Xr.Tests.Render;

/// <summary>
/// The renderer's logic without the engine, as Kotlin's XrUiHostTest and XrUiConfirmStepsTest check it: the checks
/// and refusals, actions by registered ID only, confirmations never from one step, switches, commands, voice
/// confirmation, data and placeholders, and the card layout against the layout estimate.
/// </summary>
public class XrUiHostStateTest
{
    private static string Json(string name) => File.ReadAllText(Path.Combine(UiConformanceTest.UiDir, name + ".json"));

    private static readonly string[] PumpViews = { "pump-overview", "pump-details", "pump-sensor", "pump-record", "pump-note" };

    private sealed class Pump
    {
        public readonly List<XrActionCall> Calls = new();
        public readonly MutableXrUiData Data = new();
        public readonly XrActionRegistry Actions = new();
        public long Now;

        public Pump()
        {
            foreach (string id in new[] { "view.sensor", "view.details", "view.note", "view.record", "view.overview" })
                Actions.Register(new XrAction(id, XrUiConfirm.None, Calls.Add));
            Actions.Register(new XrAction("record.submit", XrUiConfirm.Hold, "Submit record", Calls.Add));
            Data.Set("pump-b.temp", new XrUiDatum("86.4", XrUiLevel.Alarm));
            Data.Set("pump-b.temp.series", new XrUiDatum("rising"));
        }

        public XrUiHostState Host(LayoutLimits? limits = null, XrUiCheck? check = null) =>
            new(Actions, Data, limits, check, clockMs: () => Now);
    }

    private static LayoutLimits Aura => LayoutLimits.Of(RuleProfiles.IndustrialGlasses, BuiltInDeviceProfiles.XrealAura).OrThrow();

    private static XrUiView Shown(XrUiHostState host, string json)
    {
        object r = host.Prepare(json);
        XrUiView v = Assert.IsType<XrUiView>(r);
        host.Show(v);
        return v;
    }

    private static IEnumerable<XrUiNode> All(XrUiView v)
    {
        IEnumerable<XrUiNode> Walk(XrUiNode n) => new[] { n }.Concat((n is XrUiKitNode k && k.Fallback != null ? new[] { k.Fallback } : n.Children).SelectMany(Walk));
        return v.Cards.SelectMany(c => c.Children).SelectMany(Walk);
    }

    private static XrUiButton Button(XrUiView v, string label) => All(v).OfType<XrUiButton>().Single(b => b.Label == label);

    [Fact]
    public void ThePreDisplayCheckReadsTheSceneOnce()
    {
        // As Kotlin's XrUiCoverTest: pump B 5 m ahead of a level eye, the unanchored record card's row over it.
        var pump = new Pump();
        var head = XrUiProbeConfig.DefaultHead;
        var pumpB = new DataMesh.Xr.Entity.EntityFix(
            new DataMesh.Xr.Geometry.Pose3(head.Position + new DataMesh.Xr.Geometry.Vec3(0f, -1.17f, -5f),
                DataMesh.Xr.Geometry.Quat.AxisAngle(DataMesh.Xr.Geometry.Vec3.Up, -35f * MathF.PI / 180f)),
            new DataMesh.Xr.Geometry.Vec3(1.3f, 0.86f, 0.75f), DataMesh.Xr.Entity.FixConfidence.Locked, 0L);
        var scene = new XrUiProbeScene(head, new Dictionary<string, DataMesh.Xr.Entity.EntityFix> { ["pump-b"] = pumpB });
        int reads = 0;
        var check = new XrUiPreDisplayCheck(audit: true, probe: new XrUiProbeConfig { Scene = () => { reads++; return scene; } });
        XrUiDoc doc = XrUiDoc.Parse(Json("pump-record-unanchored")).OrThrow();
        IReadOnlyList<XrUiIssue> issues = check.Check(doc, pump.Host(Aura));
        Assert.Equal(1, reads);
        Assert.Contains(issues, i => i.Code == XrUiRules.Anchor001 && i.Severity == XrUiSeverity.Warning);
        Assert.Contains(issues, i => i.Code == "probe.cover" && i.Severity == XrUiSeverity.Warning);
        Assert.True(check.Last!.Ok);
        // Anchored to pump B, the overview's row is below it at 5 m.
        IReadOnlyList<XrUiIssue> overview = check.Check(XrUiDoc.Parse(Json("pump-overview")).OrThrow(), pump.Host(Aura));
        Assert.DoesNotContain(overview, i => i.Code == "probe.cover" || i.Code == XrUiRules.Anchor001);
        // Without a scene, as before, with a note.
        var plain = new XrUiPreDisplayCheck(audit: true);
        Assert.DoesNotContain(plain.Check(doc, pump.Host(Aura)), i => i.Code == XrUiRules.Anchor001 || i.Code == "probe.cover");
        Assert.Contains(XrUiProbe.NoScene, plain.Last!.Probe!.Notes);
    }

    [Fact]
    public void AHoldRunsOnlyAButtonOfTheShownView()
    {
        var pump = new Pump();
        XrUiHostState host = pump.Host(Aura, new XrUiPreDisplayCheck(audit: true).Check);
        XrUiButton submit = Button(Shown(host, Json("pump-record")), "Submit");
        Shown(host, Json("pump-overview"));
        Assert.False(host.Held(submit)); // a button of a view no longer shown
        XrUiButton parsed = XrUiDoc.Parse(Json("pump-record")).Doc!.Root is XrUiNode root
            ? new[] { root }.Concat(root.Children).Concat(root.Children.SelectMany(c => c.Children)).OfType<XrUiButton>().First(b => b.ActionId == "record.submit")
            : throw new InvalidOperationException();
        Assert.False(host.Held(parsed)); // a button the app parsed itself
        Assert.Empty(pump.Calls);
    }

    [Fact]
    public void AppCodeCannotRunOrForgeACall()
    {
        const System.Reflection.BindingFlags Public = System.Reflection.BindingFlags.Public | System.Reflection.BindingFlags.Instance;
        Assert.Null(typeof(XrAction).GetProperty(nameof(XrAction.OnInvoke), Public));
        Assert.Empty(typeof(XrActionCall).GetConstructors(Public));
        Assert.All(typeof(XrActionCall).GetProperties(Public), p => Assert.Null(p.SetMethod));
        foreach (string name in new[] { nameof(XrUiHostState.Tap), nameof(XrUiHostState.Held), nameof(XrUiHostState.SetToggle),
                     nameof(XrUiHostState.ConfirmPending), nameof(XrUiHostState.AccessibilityActions) })
            Assert.Null(typeof(XrUiHostState).GetMethod(name, Public));
        Assert.Null(typeof(XrActionRegistry).GetMethod(nameof(XrActionRegistry.Invoke), Public));
    }

    [Fact]
    public void ThePumpViewsPassTheDefaultCheckOnTheAura()
    {
        var pump = new Pump();
        // With audit off, IndustrialGlasses refuses the record view's held submit (V-ACT-*): give the check an audit store.
        XrUiHostState host = pump.Host(Aura, new XrUiPreDisplayCheck(audit: true).Check);
        foreach (string view in PumpViews) Assert.IsType<XrUiView>(host.Prepare(Json(view)));
    }

    [Fact]
    public void ARefusedViewIsNotShownAndSaysWhy()
    {
        var pump = new Pump();
        XrUiHostState host = pump.Host(Aura);
        XrUiView first = Shown(host, Json("pump-overview"));
        // Not JSON: no doc, the parse issues.
        XrUiRejection bad = Assert.IsType<XrUiRejection>(host.Prepare("{"));
        Assert.Null(bad.ViewId);
        Assert.NotEmpty(bad.Errors);
        // The default check: no audit store, so the held submit is refused.
        XrUiRejection record = Assert.IsType<XrUiRejection>(host.Prepare(Json("pump-record")));
        Assert.Equal("pump-alarm.record", record.ViewId);
        Assert.Contains(record.Errors, i => i.Code.StartsWith("V-", StringComparison.Ordinal));
        // An unregistered action: the validator refuses it.
        var bare = new XrUiHostState(new XrActionRegistry(), pump.Data, Aura);
        Assert.Contains(Assert.IsType<XrUiRejection>(bare.Prepare(Json("pump-overview"))).Errors, i => i.Code == XrUiRules.Act001);
        // A kit node without a fallback: the renderer's own check, before the check runs.
        int checks = 0;
        var counting = new XrUiHostState(pump.Actions, pump.Data, null, (_, _) => { checks++; return Array.Empty<XrUiIssue>(); });
        XrUiRejection kit = Assert.IsType<XrUiRejection>(counting.Prepare(Json("validate-kit-no-fallback")));
        Assert.Contains(kit.Errors, i => i.Code == XrUiCards.Unsupported);
        Assert.Equal(0, checks);
        // A check that throws refuses the view.
        var throwing = new XrUiHostState(pump.Actions, pump.Data, null, (_, _) => throw new InvalidOperationException("boom"));
        Assert.Contains(Assert.IsType<XrUiRejection>(throwing.Prepare(Json("pump-overview"))).Errors, i => i.Code == "render.check");
        // None of that touched the view on show.
        Assert.Same(first, host.View);
    }

    [Fact]
    public void WithoutLimitsThereIsNoCheckAndCardsGoBelow()
    {
        var pump = new Pump();
        XrUiHostState host = pump.Host();
        Assert.Null(host.Check);
        Assert.Equal(XrUiSlot.Below, host.DefaultSlot);
        XrUiView v = Shown(host, Json("pump-record"));
        Assert.Equal(XrUiSlot.Below, Assert.Single(v.Cards).Slot);
    }

    [Fact]
    public void AnActionThatNeedsAConfirmationNeverRunsFromOneStep()
    {
        var pump = new Pump();
        XrUiHostState host = pump.Host(Aura, new XrUiPreDisplayCheck(audit: true).Check);
        XrUiView v = Shown(host, Json("pump-record"));
        XrUiButton submit = Button(v, "Submit"), back = Button(v, "Back");
        Assert.Equal(XrUiConfirm.Hold, host.ConfirmationOf(submit));
        Assert.False(host.Tap(submit));
        Assert.Empty(pump.Calls);
        Assert.DoesNotContain(host.Commands, c => c.Label == "Submit");
        Assert.DoesNotContain(host.VoiceCommands, c => c.Label == "Submit"); // no voice confirmation set
        Assert.Throws<ArgumentException>(() => pump.Actions.ToCommand("record.submit", "Submit"));
        Assert.False(pump.Actions.Invoke("record.submit", null, null, XrUiConfirm.Confirm));
        Assert.True(host.Held(submit));
        XrActionCall call = Assert.Single(pump.Calls);
        Assert.Equal(XrUiConfirm.Hold, call.ConfirmedBy);
        Assert.Equal(XrConfirmInput.PointerHold, call.ConfirmedWith);
        Assert.Equal("pump-alarm.record", call.ViewId);
        Assert.True(host.Tap(back));
        Assert.Equal(XrUiConfirm.None, pump.Calls[1].ConfirmedBy);
        Assert.Null(pump.Calls[1].ConfirmedWith);
    }

    [Fact]
    public void ADescriptionCanOnlyMakeAConfirmationStronger()
    {
        var pump = new Pump();
        pump.Actions.Register(new XrAction("pump.stop", XrUiConfirm.Hold, pump.Calls.Add));
        XrUiHostState host = pump.Host();
        XrUiView v = Shown(host, """
            {"schema":"datamesh-xr-ui/1.0","id":"c","root":{"type":"card","children":[{"type":"row","children":[
              {"type":"button","label":"Stop","action":"pump.stop","confirm":"none"},
              {"type":"button","label":"Sensor","action":"view.sensor","confirm":"hold"},
              {"type":"button","label":"Nothing","action":"not.registered"}]}]}}
            """);
        Assert.Equal(XrUiConfirm.Hold, host.ConfirmationOf(Button(v, "Stop")));
        Assert.Equal(XrUiConfirm.Hold, host.ConfirmationOf(Button(v, "Sensor")));
        Assert.Null(host.ConfirmationOf(Button(v, "Nothing")));
        Assert.False(host.Tap(Button(v, "Stop")));
        Assert.False(host.Tap(Button(v, "Sensor")));
        Assert.False(host.Tap(Button(v, "Nothing")));
        Assert.False(host.Held(Button(v, "Nothing")));
        Assert.Empty(pump.Calls);
        Assert.Empty(host.Commands);
        // With limits, a consequential action needs at least the rule profile's confirmation.
        Assert.Equal(XrUiConfirm.Hold, Aura.ConfirmationFor(XrUiConfirm.Confirm, null));
    }

    [Fact]
    public void VoiceArmsAndAConfirmWordOnItsOwnRuns()
    {
        var pump = new Pump();
        XrUiHostState host = pump.Host(Aura, new XrUiPreDisplayCheck(audit: true).Check);
        host.VoiceConfirm = new XrUiVoiceConfirm(new[] { "Confirm" }, label => $"Say \"Confirm\" to {label}");
        XrUiView v = Shown(host, Json("pump-record"));
        Assert.Contains(host.VoiceCommands, c => c.Label == "Submit");
        Assert.DoesNotContain(host.Commands, c => c.Label == "Submit");
        XrUiButton submit = Button(v, "Submit");

        // The phrase arms, it does not run.
        Assert.True(host.VoiceCommands.Single(c => c.Label == "Submit").Run());
        Assert.Empty(pump.Calls);
        Assert.Equal("Submit record", host.AwaitingConfirmation);
        Assert.Equal("Say \"Confirm\" to Submit record", host.Prompt);
        // The confirm word inside a longer phrase cancels.
        Assert.False(host.OnUnmatchedSpeech("submit confirm"));
        Assert.Null(host.AwaitingConfirmation);
        Assert.Empty(pump.Calls);
        // Armed again, the word on its own runs it, ignoring case and punctuation.
        Assert.True(host.Arm(submit));
        pump.Now += 4_000;
        Assert.True(host.OnUnmatchedSpeech("  confirm! "));
        XrActionCall call = Assert.Single(pump.Calls);
        Assert.Equal(XrConfirmInput.Voice, call.ConfirmedWith);
        Assert.Equal(XrUiConfirm.Hold, call.ConfirmedBy);
        // The timeout, another control and a new view cancel.
        Assert.True(host.Arm(submit));
        pump.Now += 5_000;
        Assert.Null(host.AwaitingConfirmation);
        Assert.False(host.OnUnmatchedSpeech("Confirm"));
        Assert.True(host.Arm(submit));
        Assert.True(host.Tap(Button(v, "Back")));
        Assert.Null(host.AwaitingConfirmation);
        Assert.True(host.Arm(submit));
        host.Show(Assert.IsType<XrUiView>(host.Prepare(Json("pump-record"))));
        Assert.False(host.OnUnmatchedSpeech("Confirm"));
        // A button of a view no longer on show cannot be armed.
        Assert.False(host.Arm(submit));
        Assert.Single(pump.Calls, c => c.ActionId == "record.submit");
    }

    [Fact]
    public void TheScreenReaderArmsThenConfirmsInTwoSteps()
    {
        var pump = new Pump();
        XrUiHostState host = pump.Host(Aura, new XrUiPreDisplayCheck(audit: true).Check);
        XrUiView v = Shown(host, Json("pump-record"));
        XrUiButton submit = Button(v, "Submit");
        // Off until the app gives its words.
        Assert.False(host.Arm(submit, XrConfirmInput.Accessibility));
        host.AccessibilityConfirm = new XrUiAccessibilityConfirm(
            arm: l => $"{l}, needs confirmation", confirm: l => $"Confirm {l}", cancel: "Cancel", prompt: l => $"Choose Confirm {l} to finish");
        // Pointer and key holds are never armed; a button that needs no confirmation is not either.
        Assert.False(host.Arm(submit, XrConfirmInput.KeyHold));
        Assert.False(host.Arm(Button(v, "Back"), XrConfirmInput.Accessibility));

        Assert.True(host.Arm(submit, XrConfirmInput.Accessibility));
        Assert.Empty(pump.Calls);
        Assert.Equal(XrConfirmInput.Accessibility, host.ArmedBy);
        // The prompt names the registered action, not the label.
        Assert.Equal("Choose Confirm Submit record to finish", host.Prompt);
        long token = host.ArmedToken!.Value;
        // A voice confirm word never runs a button the screen reader armed, and does not disarm it.
        host.VoiceConfirm = new XrUiVoiceConfirm(new[] { "Confirm" }, l => $"Say Confirm to {l}");
        Assert.False(host.OnUnmatchedSpeech("Confirm"));
        Assert.Equal("Submit record", host.AwaitingConfirmation);
        // The wrong input or an old token changes nothing.
        Assert.False(host.ConfirmPending(XrConfirmInput.Voice, token));
        Assert.False(host.ConfirmPending(XrConfirmInput.Accessibility, token + 1));
        Assert.Equal("Submit record", host.AwaitingConfirmation);
        pump.Now += 9_000;
        Assert.True(host.ConfirmPending(XrConfirmInput.Accessibility, token));
        XrActionCall call = Assert.Single(pump.Calls);
        Assert.Equal(XrConfirmInput.Accessibility, call.ConfirmedWith);
        Assert.Equal(XrUiConfirm.Hold, call.ConfirmedBy);
        Assert.Null(host.AwaitingConfirmation);
        // The same step twice runs nothing.
        Assert.False(host.ConfirmPending(XrConfirmInput.Accessibility, token));

        // Cancel, the timeout (10 s), another control and a new view disarm it.
        Assert.True(host.Arm(submit, XrConfirmInput.Accessibility));
        host.CancelConfirmation();
        Assert.Null(host.ArmedToken);
        Assert.True(host.Arm(submit, XrConfirmInput.Accessibility));
        token = host.ArmedToken!.Value;
        pump.Now += 10_000;
        Assert.False(host.ConfirmPending(XrConfirmInput.Accessibility, token));
        Assert.True(host.Arm(submit, XrConfirmInput.Accessibility));
        Assert.True(host.Tap(Button(v, "Back")));
        Assert.Null(host.ArmedToken);
        Assert.True(host.Arm(submit, XrConfirmInput.Accessibility));
        token = host.ArmedToken!.Value;
        host.Show(Assert.IsType<XrUiView>(host.Prepare(Json("pump-record"))));
        Assert.False(host.ConfirmPending(XrConfirmInput.Accessibility, token));
        Assert.Single(pump.Calls, c => c.ActionId == "record.submit");
        Assert.Throws<ArgumentException>(() => new XrUiAccessibilityConfirm(l => l, l => l, "Cancel", l => l, timeoutMs: 0));
    }

    [Fact]
    public void SwitchesRunWithTheirNewStateAndCommandsIncludeTheVoicePhrases()
    {
        var pump = new Pump();
        pump.Actions.Register(new XrAction("light.set", XrUiConfirm.None, pump.Calls.Add));
        pump.Actions.Register(new XrAction("valve.set", XrUiConfirm.Hold, pump.Calls.Add));
        pump.Data.Set("light", XrUiDatum.Of(true));
        XrUiHostState host = pump.Host();
        XrUiView v = Shown(host, """
            {"schema":"datamesh-xr-ui/1.0","id":"t","voice":[{"phrase":"lights","action":"light.set"},{"phrase":"show sensor","action":"view.sensor"}],
             "root":{"type":"card","children":[
              {"type":"toggle","label":"Light","action":"light.set","bind":"data:light"},
              {"type":"toggle","label":"Fan","action":"view.overview"},
              {"type":"toggle","label":"Valve","action":"valve.set"}]}}
            """);
        XrUiToggle[] t = All(v).OfType<XrUiToggle>().ToArray();
        Assert.True(host.IsOn(t[0]));
        Assert.True(host.SetToggle(t[0], false));
        Assert.Equal(false, pump.Calls[^1].On);
        // Unbound: the host keeps the state.
        Assert.False(host.IsOn(t[1]));
        Assert.True(host.SetToggle(t[1], true));
        Assert.True(host.IsOn(t[1]));
        // A switch whose action needs a confirmation is not usable.
        Assert.False(host.Usable(t[2]));
        Assert.False(host.SetToggle(t[2], true));
        Assert.Equal(new[] { "Light", "Fan" }, host.Commands.Select(c => c.Label));
        Assert.Equal(new[] { "Light", "Fan", "lights", "show sensor" }, host.VoiceCommands.Select(c => c.Label));
        Assert.True(host.VoiceCommands.Single(c => c.Label == "show sensor").Run());
        Assert.Equal("view.sensor", pump.Calls[^1].ActionId);
    }

    [Fact]
    public void PlaceholdersShowTheValueOrADash()
    {
        var data = new MutableXrUiData();
        long v0 = data.Version;
        Assert.Equal("High: — C", XrUiPlaceholders.Fill("High: {data:t} C", data));
        data.Set("t", "86.4");
        Assert.NotEqual(v0, data.Version);
        Assert.Equal("High: 86.4 C", XrUiPlaceholders.Fill("High: {data:t} C", data));
        long v1 = data.Version;
        data.Set("t", "86.4");
        Assert.Equal(v1, data.Version); // the same value is no change
        data.Remove("t");
        Assert.False(data.Has("t"));
        Assert.Equal(new[] { "a", "b" }, XrUiPlaceholders.Ids("{data:a} {data:b} {data:a}"));
    }

    [Fact]
    public void ActionIdsHaveTheFormatsSyntaxAndRegisterOnce()
    {
        Assert.Throws<ArgumentException>(() => new XrAction("-bad", XrUiConfirm.None, _ => { }));
        var r = new XrActionRegistry().Register(new XrAction("a.b", XrUiConfirm.None, _ => { }));
        Assert.Throws<ArgumentException>(() => r.Register(new XrAction("a.b", XrUiConfirm.Hold, _ => { })));
        Assert.Equal(XrUiConfirm.None, r.Levels["a.b"]);
        Assert.True(r.ToCommand("a.b", "Go").Run());
    }

    [Fact]
    public void CardsAreLaidOutAtTheirEstimateWithNoNodeOutside()
    {
        foreach (string name in PumpViews.Append("all-nodes"))
        {
            XrUiDoc doc = XrUiDoc.Parse(Json(name)).OrThrow();
            foreach (XrUiRenderCard card in XrUiCards.Of(doc, XrUiSlot.Below, new List<XrUiIssue>()))
            {
                foreach (double fontScale in new[] { 1.0, 1.3 })
                {
                    List<XrUiBox> boxes = XrUiBoxes.Layout(card, fontScale, out XrUiSizeDp size);
                    Assert.Equal(XrUiLayout.SizeDp(card.AsNode(), fontScale), size);
                    foreach (XrUiBox b in boxes)
                    {
                        Assert.True(b.X >= 24 - 1e-6 && b.Y >= 24 - 1e-6, $"{name}: {b}");
                        Assert.True(b.X + b.Width <= size.Width - 24 + 1e-6 && b.Y + b.Height <= size.Height - 24 + 1e-6, $"{name}: {b} in {size}");
                    }
                    // Controls side by side keep the target gap and never overlap.
                    XrUiBox[] controls = boxes.Where(b => b.Node is XrUiButton or XrUiToggle).ToArray();
                    for (int i = 0; i < controls.Length; i++)
                        for (int j = i + 1; j < controls.Length; j++)
                        {
                            XrUiBox a = controls[i], c = controls[j];
                            bool apart = a.X + a.Width + 12 - 1e-6 <= c.X || c.X + c.Width + 12 - 1e-6 <= a.X
                                || a.Y + a.Height + 12 - 1e-6 <= c.Y || c.Y + c.Height + 12 - 1e-6 <= a.Y;
                            Assert.True(apart, $"{name}: {a} and {c}");
                        }
                }
            }
        }
    }

    [Fact]
    public void ButtonsInARowShareItsWidth()
    {
        XrUiDoc doc = XrUiDoc.Parse(Json("pump-record")).OrThrow();
        XrUiRenderCard card = XrUiCards.Of(doc, XrUiSlot.Below, new List<XrUiIssue>()).Single();
        List<XrUiBox> boxes = XrUiBoxes.Layout(card, 1.0, out XrUiSizeDp size);
        XrUiBox[] buttons = boxes.Where(b => b.Node is XrUiButton).ToArray();
        Assert.Equal(3, buttons.Length);
        Assert.All(buttons, b => Assert.Equal(buttons[0].Width, b.Width, 6));
        Assert.Equal(size.Width - 24, buttons[2].X + buttons[2].Width, 6);
        // The kit node shows its fallback hint.
        Assert.Contains(boxes, b => b.Node is XrUiHint);
    }

    [Fact]
    public void AMislabelledHeldButtonIsConfirmedByItsRegisteredName()
    {
        // A prompt-injected model labels the held submit "View": the prompt names what the app registered.
        var pump = new Pump();
        XrUiHostState host = pump.Host(Aura, new XrUiPreDisplayCheck(audit: true).Check);
        host.VoiceConfirm = new XrUiVoiceConfirm(new[] { "Confirm" }, label => $"Say \"Confirm\" to {label}");
        XrUiView v = Shown(host, "{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"v\",\"root\":{\"type\":\"card\",\"children\":[" +
            "{\"type\":\"button\",\"label\":\"View\",\"action\":\"record.submit\"}]}}");
        XrUiButton view = Button(v, "View");
        Assert.Equal("Submit record", host.NameOf(view));
        Assert.True(host.VoiceCommands.Single(c => c.Label == "View").Run());
        Assert.Equal("Submit record", host.AwaitingConfirmation);
        Assert.Equal("Say \"Confirm\" to Submit record", host.Prompt);
        Assert.DoesNotContain("View", host.Prompt);
        Assert.True(host.OnUnmatchedSpeech("confirm"));
        Assert.Equal(XrConfirmInput.Voice, Assert.Single(pump.Calls).ConfirmedWith);
        // The screen reader's actions and prompt name it too.
        host.AccessibilityConfirm = new XrUiAccessibilityConfirm(
            arm: l => $"{l}, needs confirmation", confirm: l => $"Confirm {l}", cancel: "Cancel", prompt: l => $"Choose Confirm {l} to finish");
        Assert.Equal(new[] { "Submit record, needs confirmation" }, host.AccessibilityActions(view).Select(a => a.Name).ToArray());
        Assert.True(host.AccessibilityActions(view)[0].Run());
        Assert.Equal("Choose Confirm Submit record to finish", host.Prompt);
        Assert.Equal(new[] { "Confirm Submit record", "Cancel" }, host.AccessibilityActions(view).Select(a => a.Name).ToArray());
        Assert.True(host.AccessibilityActions(view)[0].Run());
        Assert.Equal(XrConfirmInput.Accessibility, pump.Calls[1].ConfirmedWith);
    }

    [Fact]
    public void EveryPathReportsHowItWasConfirmed()
    {
        // ConfirmedBy is the strength; ConfirmedWith how the wearer gave it, on every path; none for a tap.
        var pump = new Pump();
        XrUiHostState host = pump.Host(Aura, new XrUiPreDisplayCheck(audit: true).Check);
        host.VoiceConfirm = new XrUiVoiceConfirm(new[] { "Confirm" }, label => $"Say \"Confirm\" to {label}");
        XrUiView v = Shown(host, Json("pump-record"));
        host.AccessibilityConfirm = new XrUiAccessibilityConfirm(l => l, l => l, "Cancel", l => l);
        Assert.True(host.Held(Button(v, "Submit")));
        Assert.True(host.Held(Button(v, "Submit"), XrConfirmInput.KeyHold));
        Assert.True(host.Arm(Button(v, "Submit"), XrConfirmInput.Accessibility));
        Assert.True(host.ConfirmPending(XrConfirmInput.Accessibility, host.ArmedToken!.Value));
        Assert.True(host.Arm(Button(v, "Submit")));
        Assert.True(host.OnUnmatchedSpeech("confirm"));
        Assert.True(host.Tap(Button(v, "Back")));
        Assert.Equal(new XrConfirmInput?[] { XrConfirmInput.PointerHold, XrConfirmInput.KeyHold, XrConfirmInput.Accessibility, XrConfirmInput.Voice, null },
            pump.Calls.Select(c => c.ConfirmedWith).ToArray());
        Assert.Equal(new[] { XrUiConfirm.Hold, XrUiConfirm.Hold, XrUiConfirm.Hold, XrUiConfirm.Hold, XrUiConfirm.None }, pump.Calls.Select(c => c.ConfirmedBy).ToArray());
    }

    [Fact]
    public void WithoutANameThePromptUsesTheLabel()
    {
        var actions = new XrActionRegistry().Register(new XrAction("record.submit", XrUiConfirm.Hold, _ => { }));
        var host = new XrUiHostState(actions, new MutableXrUiData(), null, null, clockMs: () => 0);
        host.VoiceConfirm = new XrUiVoiceConfirm(new[] { "Confirm" }, label => $"Say \"Confirm\" to {label}");
        XrUiView v = Shown(host, "{\"schema\":\"datamesh-xr-ui/1.0\",\"id\":\"v\",\"root\":{\"type\":\"card\",\"children\":[" +
            "{\"type\":\"button\",\"label\":\"Send\",\"action\":\"record.submit\"}]}}");
        Assert.Null(host.NameOf(Button(v, "Send")));
        Assert.True(host.Arm(Button(v, "Send")));
        Assert.Equal("Say \"Confirm\" to Send", host.Prompt);
    }
}
