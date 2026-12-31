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
/// The renderer in the engine, driven by simulated hands on the 16 ms virtual clock: the pump views on the XREAL Aura's
/// limits are placed as <see cref="XrUiPlacement"/> says and drawn at the layout estimate's size; a poke runs a
/// registered action, a short hold runs nothing and a full hold runs the held action once; values redraw; a refused
/// description keeps the view; the last description submitted wins; unregistered actions are disabled; voice arms
/// and a confirm word runs.
/// </summary>
public partial class UiHostTest : XrTest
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
        var rejected = new List<XrUiRejection>();
        host.OnRejected += rejected.Add;
        sim.SetHand(true, new Vector3(-0.4f, -0.5f, 0), Pose.Open);
        sim.SetHand(false, new Vector3(0.4f, -0.5f, 0), Pose.Open);

        // View 1: one card in the band below the line of sight, as placed.
        Check("the overview is shown", await host.Submit(Fixture("pump-overview")) && host.Doc?.Id == "pump-alarm.overview", rejected.FirstOrDefault());
        XrUiPlacement placement = host.Placement!;
        Check("one card", host.Cards.Count == 1 && placement.Cards.Count == 1);
        XrUiCardPose pose = placement.Cards[0];
        Node3D card = host.Cards[0];
        Check("the card is at its slot pose", card.GlobalPosition.DistanceTo(pose.Pose!.Value.Position.ToGodot()) < 1e-4f, card.GlobalPosition);
        Check("the card is below the line of sight, clear of the keep-out, in budget", pose.ClearOfKeepOut && placement.InBudget && pose.TopDeg < 0 && card.GlobalPosition.Y < 0, pose);
        var back = card.GetNode<XrPanel>("Back");
        Check("the card is drawn at the estimate's size", Mathf.Abs(back.Size.X - pose.WidthM) < 1e-5f && Mathf.Abs(back.Size.Y - pose.HeightM) < 1e-5f, back.Size);
        Check("two buttons, both usable, no hold", host.Buttons.Count == 2 && host.Buttons.All(b => b.Button.Enabled && !b.Button.Hold));
        XrLabel status = card.FindChildren("*", nameof(XrLabel), true, false).OfType<XrLabel>().First(l => l.Content.Contains("temperature"));
        Check("the placeholder shows the value", status.Content.Contains("86.4"), status.Content);
        data.Set("pump-b.temp", new XrUiDatum("91.0", XrUiLevel.Alarm));
        await Frames(2);
        Check("a new value redraws", status.Content.Contains("91.0"), status.Content);
        Check("an alarm has the diamond marker", card.FindChildren("Diamond", "", true, false).Count == 1);
        Check("labels fit their boxes", LabelsFit(card), "a label is wider than its card");
        Check("no text is shrunk below its size", NoneShrunk(host), "a label's FitScale is below 1");

        // A new view's controls ignore presses for the arm delay.
        Check("a new view's controls wait", host.Arming && host.Buttons.All(b => b.Button.Locked));
        await Settle(host);
        Check("then they take presses", host.Buttons.All(b => !b.Button.Locked));

        // Poke Details: it runs view.details once.
        XrButton3D details = host.Buttons.Single(b => b.Node.Label == "Details").Button;
        await Poke(details);
        Check("a poke runs the registered action", calls.Count == 1 && calls[0].ActionId == "view.details" && calls[0].ConfirmedBy == XrUiConfirm.None,
            string.Join(", ", calls));

        // A refusal keeps the view.
        Check("bad JSON is refused", !await host.Submit("{") && rejected.Count == 1 && rejected[0].ViewId == null);
        Check("the view stays", host.Doc?.Id == "pump-alarm.overview" && host.Cards.Count == 1);

        // The last description submitted wins.
        Task<bool> first = host.Submit(Fixture("pump-details"));
        Task<bool> second = host.Submit(Fixture("pump-record"));
        bool[] shown = await Task.WhenAll(first, second);
        Check("only the last one is shown", !shown[0] && shown[1] && host.Doc?.Id == "pump-alarm.record", $"{shown[0]} {shown[1]} {host.Doc?.Id}");

        Check("record and details labels are not shrunk either", NoneShrunk(host));

        // View 3: Submit needs a hold. A short pinch runs nothing, a full one runs it once.
        XrButton3D submit = host.Buttons.Single(b => b.Node.Label == "Submit").Button;
        Check("submit is held to confirm", submit.Hold && submit.Enabled);
        // Its registered name is drawn beside it, outside its face: what the wearer confirms, whatever the label.
        XrLabel? name = host.Cards[0].FindChildren("*", nameof(XrLabel), true, false).OfType<XrLabel>().FirstOrDefault(l => l.Content == "Submit record");
        Check("the registered name is beside the held button", name != null && name.GlobalPosition.X > submit.GlobalPosition.X + submit.Size.X / 2 - 1e-4f,
            name == null ? "no label" : $"{name.GlobalPosition.X} vs {submit.GlobalPosition.X}");
        Check("the kit node shows its fallback", host.Cards[0].FindChildren("*", nameof(XrLabel), true, false).OfType<XrLabel>().Any(l => l.Content.StartsWith("Say the gauge")));
        await Settle(host);
        calls.Clear();
        await Pinch(submit, 10);
        Check("a short hold runs nothing", calls.Count == 0, string.Join(", ", calls));
        await Pinch(submit, 50);
        Check("a full hold runs it once, confirmed", calls.Count == 1 && calls[0].ActionId == "record.submit" && calls[0].ConfirmedBy == XrUiConfirm.Hold
            && calls[0].ConfirmedWith == XrConfirmInput.PointerHold, string.Join(", ", calls));
        Check("no command runs it on one press", host.Commands.All(c => c.Label != "Submit"));

        // A view swapped in under a held pinch: the pinch started before the button existed, so it never presses it.
        Vector3 under = submit.GlobalTransform * new Vector3(0, 0, 0.02f), submitAt = submit.GlobalPosition;
        Check("details is shown", await host.Submit(Fixture("pump-details")));
        calls.Clear();
        await Hand(under, Pose.Open, 3);
        await Hand(under, Pose.Pinch, 3);
        Check("the record view is shown under the pinch", await host.Submit(Fixture("pump-record")));
        XrButton3D newSubmit = host.Buttons.Single(b => b.Node.Label == "Submit").Button;
        Check("the new submit is where the pinch is", newSubmit.GlobalPosition.DistanceTo(submitAt) < 1e-4f);
        await Hand(under, Pose.Pinch, 50);
        Check("the new view waits while the pinch is held", host.Arming && newSubmit.Progress == 0, newSubmit.Progress);
        await Hand(under, Pose.Open, 3);
        Check("a pinch held across the swap runs nothing", calls.Count == 0, string.Join(", ", calls));
        await Settle(host);
        await Hand(new Vector3(0.4f, -0.5f, 0), Pose.Open, 5);
        submit = newSubmit;

        // Voice: the phrase arms (the prompt shows), the confirm word on its own runs.
        var voice = new XrVoiceCommands();
        AddChild(voice);
        host.Voice = voice;
        host.VoiceConfirm = new XrUiVoiceConfirm(new[] { "Confirm" }, label => $"Say Confirm to {label}");
        calls.Clear();
        voice.Submit("Submit");
        await Frames(2);
        var bar = host.GetNode<XrMessageBar>("Prompt");
        // The prompt names the registered action, not the label that armed it.
        Check("voice arms", host.AwaitingConfirmation == "Submit record" && calls.Count == 0 && bar.Visible && bar.CurrentText == "Say Confirm to Submit record", bar.CurrentText);
        voice.Submit("confirm");
        await Frames(2);
        Check("the confirm word runs it", calls.Count == 1 && calls[0].ConfirmedWith == XrConfirmInput.Voice, string.Join(", ", calls));
        Check("the prompt goes", !bar.Visible);

        // Without limits: no check, cards one above the other, an unregistered action is drawn disabled.
        var plain = new XrUiHost { Sounds = false, Position = new Vector3(0, 0, -0.5f) };
        AddChild(plain);
        plain.Configure(new XrActionRegistry().Register(new XrAction("view.sensor", XrUiConfirm.None, calls.Add)), data);
        Check("a view without limits is shown", await plain.Submit("""
            {"schema":"datamesh-xr-ui/1.0","id":"p","root":{"type":"column","children":[
              {"type":"card","children":[{"type":"button","label":"Sensor","action":"view.sensor"}]},
              {"type":"card","children":[{"type":"button","label":"Missing","action":"not.registered"},{"type":"divider"},
                {"type":"toggle","label":"Light","action":"view.sensor"}]}]}}
            """));
        Check("cards stand one above the other", plain.Cards.Count == 2 && plain.Cards[1].Position.Y < plain.Cards[0].Position.Y && plain.Placement == null);
        Check("an unregistered action is disabled", plain.Buttons.Single(b => b.Node.Label == "Missing").Button.Enabled == false);
        Check("a switch is drawn", plain.Toggles.Count == 1 && plain.Toggles[0].Button.Enabled);

        // Every core node: values, icons, a list, switches bound to data; a value redraws.
        var all = new XrActionRegistry();
        foreach (string id in new[] { "alarm.ack", "fan.set", "lights.set", "step.open", "view.close" })
            all.Register(new XrAction(id, XrUiConfirm.None, calls.Add));
        all.Register(new XrAction("line.stop", XrUiConfirm.Hold, "Stop the line", calls.Add));
        var lineData = new MutableXrUiData();
        lineData.Set("line.speed", new XrUiDatum("1.2", XrUiLevel.Warning));
        lineData.Set("lights.on", XrUiDatum.Of(true));
        var every = new XrUiHost { Sounds = false, Position = new Vector3(0, 0, -3f) };
        AddChild(every);
        every.Configure(all, lineData);
        Check("the every-node view is shown", await every.Submit(Fixture("all-nodes")));
        Node3D allCard = every.Cards[0];
        List<XrLabel> labels = allCard.FindChildren("*", nameof(XrLabel), true, false).OfType<XrLabel>().ToList();
        Check("a value shows its datum and unit", labels.Any(l => l.Content.StartsWith("1.2")), string.Join(" | ", labels.Select(l => l.Content)));
        Check("a missing value is a dash", labels.Any(l => l.Content == XrUiPlaceholders.Missing));
        Check("a warning has the triangle marker", allCard.FindChildren("Triangle", "", true, false).Count >= 1);
        Check("a bound switch shows its state", every.Toggles.Any(t => t.Button.GetNode<XrPanel>("Switch").Fill.A > 0));
        Check("the held action is held", every.Buttons.Single(b => b.Node.ActionId == "line.stop").Button.Hold);
        lineData.Set("line.flow", new XrUiDatum("40", XrUiLevel.Normal));
        await Frames(2);
        labels = allCard.FindChildren("*", nameof(XrLabel), true, false).OfType<XrLabel>().ToList();
        Check("a value set later redraws", labels.Any(l => l.Content.StartsWith("40")), string.Join(" | ", labels.Select(l => l.Content)));
        Check("every-node labels are not shrunk", NoneShrunk(every));

        // A host that is moved and turned: the cards are where the head and the entity say, in the parent's space.
        var moved = new XrUiHost { Sounds = false, Position = new Vector3(2, 1, 3), RotationDegrees = new Vector3(0, 70, 0) };
        AddChild(moved);
        moved.HeadOverride = new Transform3D(Basis.Identity, new Vector3(0, 1.6f, 0));
        // A gauge 2.5 m ahead, a little below the eye, 20 cm across: on the Aura its card fits beside it.
        var fix = new DataMesh.Xr.Entity.EntityFix(new DataMesh.Xr.Geometry.Pose3(new DataMesh.Xr.Geometry.Vec3(0f, 1.2f, -2.5f)),
            new DataMesh.Xr.Geometry.Vec3(0.2f, 0.2f, 0.2f), DataMesh.Xr.Entity.FixConfidence.Locked, 0);
        moved.EntityPose = _ => fix;
        data.Set("gauge-7.pressure", new XrUiDatum("4.2", XrUiLevel.Normal));
        moved.Configure(actions, data, limits, audit: true);
        Check("the gauge view is shown on a moved host", await moved.Submit(Fixture("gauge-beside")));
        XrUiPlacement mp = moved.Placement!;
        bool same = true;
        for (int i = 0; i < mp.Cards.Count; i++)
            if (mp.Cards[i].Pose is DataMesh.Xr.Geometry.Pose3 cp) same &= moved.Cards[i].GlobalPosition.DistanceTo(cp.Position.ToGodot()) < 1e-4f;
        Check("cards are at their poses in the parent's space", same && mp.Reference == XrUiPlacementReference.AnchoredEntity, mp);
        Check("the beside-anchor card is beside the entity", mp.Cards[1].Slot == XrUiSlot.BesideAnchor && !mp.Cards[1].InRowInstead &&
            mp.Cards[1].Pose!.Value.Position.Z < -2f && mp.Notes.Count == 0, mp);
    }

    private async Task Settle(XrUiHost host)
    {
        for (int i = 0; i < 60 && host.Arming; i++) await Frames(1);
    }

    private static bool NoneShrunk(XrUiHost host)
    {
        foreach (Node3D c in host.Cards)
            foreach (XrLabel l in c.FindChildren("*", nameof(XrLabel), true, false).OfType<XrLabel>())
                if (l.FitScale < 0.999f) { GD.PrintErr($"shrunk: \"{l.Content}\" x{l.FitScale}"); return false; }
        return true;
    }

    private static bool LabelsFit(Node3D card)
    {
        float w = card.GetNode<XrPanel>("Back").Size.X;
        foreach (XrLabel l in card.FindChildren("*", nameof(XrLabel), true, false).OfType<XrLabel>())
        {
            if (l.GetParent() is XrButton3D) continue; // a button's label shrinks to its face
            if (l.GetAabb().Size.X * l.Scale.X > w) return false;
        }
        return true;
    }

    private async Task Poke(XrButton3D b)
    {
        Transform3D t = b.GlobalTransform;
        for (float z = 0.04f; z >= -0.012f; z -= 0.004f) await Hand(t * new Vector3(0, 0, z), Pose.Point);
        for (float z = -0.012f; z <= 0.04f; z += 0.004f) await Hand(t * new Vector3(0, 0, z), Pose.Point);
        await Hand(new Vector3(0.4f, -0.5f, 0), Pose.Open, 5);
    }

    private async Task Pinch(XrButton3D b, int frames)
    {
        Vector3 at = b.GlobalTransform * new Vector3(0, 0, 0.02f);
        await Hand(at, Pose.Open, 3);
        await Hand(at, Pose.Pinch, frames);
        await Hand(at, Pose.Open, 3);
        await Hand(new Vector3(0.4f, -0.5f, 0), Pose.Open, 5);
    }

    private async Task Hand(Vector3 at, Pose pose, int frames = 1)
    {
        sim.SetHand(false, at, pose);
        await Frames(frames);
    }
}
