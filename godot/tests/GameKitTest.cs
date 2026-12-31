// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading.Tasks;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Kit.Game;
using DataMesh.Xr.Nodes;
using DataMesh.Xr.Render;
using DataMesh.Xr.Spec;
using Godot;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// The game kit's cues, feedback and radial menu: multi-note cues that end in silence, vibration for controllers and
/// ordinary gamepads but not for a headset registered as one, a sound for a bare hand, and a radial menu that refuses
/// consequential and unregistered actions and runs entries through the registry.
/// </summary>
public partial class GameKitTest : XrTest
{
    /// <inheritdoc />
    protected override async Task Run()
    {
        Cues();
        await Feedback();
        await Menu();
    }

    private void Cues()
    {
        const int rate = XrSynth.DefaultSampleRate;
        foreach (XrToneCue cue in new[] { XrGameCues.Start, XrGameCues.Gate, XrGameCues.Finish, XrGameCues.Record })
        {
            double[] w = XrGameCues.Samples(cue);
            int step = (int)Math.Round(cue.EachS * rate);
            Check($"{cue.NotesHz.Count} notes: length", w.Length == step * cue.NotesHz.Count + (int)Math.Round(XrGameCues.TailS * rate), w.Length);
            Check($"{cue.NotesHz.Count} notes: ends in silence, starts without a click", w[^1] == 0 && Math.Abs(w[0]) < 1e-9);
            Check($"{cue.NotesHz.Count} notes: within -1..1 and audible", w.All(v => v >= -1 && v <= 1) && w.Max(Math.Abs) > 0.2, w.Max(Math.Abs));
            // Each note starts on time: more energy just after its start than just before.
            for (int n = 1; n < cue.NotesHz.Count; n++)
            {
                double before = Energy(w, n * step - rate / 200, n * step), after = Energy(w, n * step + rate / 200, n * step + rate / 100);
                Check($"{cue.NotesHz.Count} notes: note {n} sounds", after > before * 0.5 && after > 0, (before, after));
            }
        }
        Check("deterministic", XrGameCues.Samples(XrGameCues.Gate).SequenceEqual(XrGameCues.Samples(XrGameCues.Gate)));
        Check("presets differ", !XrGameCues.Samples(XrGameCues.Start).SequenceEqual(XrGameCues.Samples(XrGameCues.Gate)));
        Check("a preset's stream is cached", XrGameCues.Stream(XrGameCues.Finish) == XrGameCues.Stream(XrGameCues.Finish));
        using AudioStreamWav t = XrGameCues.Tones(0.05, 440, 660, 880);
        Check("Tones makes a one-shot 16-bit stream", t.LoopMode == AudioStreamWav.LoopModeEnum.Disabled
            && t.Data.Length == XrGameCues.Samples(new XrToneCue(0.05, new[] { 440.0, 660, 880 })).Length * 2, t.Data.Length);
    }

    private static double Energy(double[] w, int from, int to)
    {
        double e = 0;
        for (int i = Math.Max(0, from); i < Math.Min(w.Length, to); i++) e += w[i] * w[i];
        return e;
    }

    private async Task Feedback()
    {
        var pads = XrFeedback.ConnectedJoypads;
        var name = XrFeedback.JoyName;
        var vibrate = XrFeedback.Vibrate;
        var vibrated = new List<(int Device, float Weak, float Strong, float Seconds)>();
        try
        {
            XrFeedback.ConnectedJoypads = () => new[] { 0, 1 };
            XrFeedback.JoyName = d => d == 0 ? "XREAL Air 2 Ultra" : "Wireless Controller";
            XrFeedback.Vibrate = (d, w, s, sec) => vibrated.Add((d, w, s, sec));
            Check("the first gamepad skips the headset", XrFeedback.FirstGamepad() == 1);

            var fb = new XrFeedback();
            AddChild(fb);
            var log = new List<(XrFeedbackTarget Target, bool Haptic)>();
            fb.Pulsed += (target, haptic) => log.Add((target, haptic));
            AudioStreamWav cue = XrGameCues.Stream(XrGameCues.Gate);

            fb.Pulse(XrFeedbackTarget.Gamepad(1), cue, 0.8, 0.12);
            Check("an ordinary gamepad vibrates", vibrated.Count == 1 && vibrated[0] == (1, 0.8f, 0.8f, 0.12f) && log[^1].Haptic, vibrated.Count);
            fb.Pulse(XrFeedbackTarget.Gamepad(0), cue);
            Check("a headset registered as a gamepad does not vibrate, it hears the cue", vibrated.Count == 1 && !log[^1].Haptic
                && fb.GetNode<AudioStreamPlayer>("Cue").Stream == cue);
            fb.Pulse(XrFeedbackTarget.Gamepad(-1), cue);
            Check("no gamepad: the cue", vibrated.Count == 1 && !log[^1].Haptic);

            var hand = new Vector3(0.2f, 1.1f, -0.3f);
            fb.Pulse(XrFeedbackTarget.Hand(hand), cue);
            var atHand = fb.GetNode<AudioStreamPlayer3D>("HandCue");
            Check("a bare hand hears the cue where it is, no vibration", !log[^1].Haptic && atHand.Stream == cue
                && atHand.GlobalPosition.IsEqualApprox(hand) && vibrated.Count == 1, atHand.GlobalPosition);

            var controller = new XRController3D { Tracker = "left_hand" };
            AddChild(controller);
            fb.Pulse(XrFeedbackTarget.Controller(controller), cue);
            Check("an XR controller gets a haptic pulse", log[^1].Haptic && log[^1].Target.Node == controller && log[^1].Target.Kind == XrFeedbackKind.Controller);

            fb.Sounds = false;
            atHand.Stream = null;
            fb.Pulse(XrFeedbackTarget.Hand(hand), cue);
            Check("sounds off: no cue", atHand.Stream == null && log.Count == 6);
            controller.QueueFree();
            fb.QueueFree();
            await Frames(1);
        }
        finally
        {
            XrFeedback.ConnectedJoypads = pads;
            XrFeedback.JoyName = name;
            XrFeedback.Vibrate = vibrate;
        }
    }

    private async Task Menu()
    {
        var registry = new XrActionRegistry();
        int lights = 0, sounds = 0;
        registry.Register(new XrAction("light", XrUiConfirm.None, _ => lights++));
        registry.Register(new XrAction("sound", XrUiConfirm.None, _ => sounds++));
        registry.Register(new XrAction("reset", XrUiConfirm.Confirm, "Reset", _ => { }));
        registry.Register(new XrAction("delete", XrUiConfirm.Hold, "Delete", _ => { }));
        LayoutLimits limits = LayoutLimits.Of(RuleProfiles.MixedRealityGame, null).OrThrow();

        var menu = new XrRadialMenu();
        AddChild(menu);
        foreach (var (id, why) in new[] { ("reset", "CONFIRM"), ("delete", "HOLD"), ("missing", "unregistered") })
        {
            bool threw = false;
            try { menu.Setup(registry, limits, new[] { new RadialEntry("light", "Light"), new RadialEntry(id, id) }); }
            catch (ArgumentException) { threw = true; }
            Check($"a {why} action is refused, before anything is built", threw && menu.Buttons.Count == 0);
        }
        menu.Setup(registry, limits, new[] { new RadialEntry("light", "Light"), new RadialEntry("sound", "Sound") });
        Check("two entries, run through the registry, none held", menu.Buttons.Count == 2 && menu.Buttons.All(b => b.Command != null && !b.Hold)
            && menu.Entries.Select(e => e.ActionId).SequenceEqual(new[] { "light", "sound" }));
        Check("closed after setup", !menu.IsOpen);
        Check("stick: up is entry 0, then clockwise; the dead zone none",
            XrRadialMenu.EntryAt(new Vector2(0, 1), 2) == 0 && XrRadialMenu.EntryAt(new Vector2(0, -1), 2) == 1
            && XrRadialMenu.EntryAt(new Vector2(0.2f, 0.1f), 2) == -1 && XrRadialMenu.EntryAt(Vector2.Zero, 0) == -1);

        var ran = new List<string>();
        menu.Ran += id => ran.Add(id);
        menu.Open(new Vector3(0, 1.3f, -0.4f), new Vector3(0, 1.6f, 0));
        Check("opens facing the eye", menu.IsOpen && menu.GlobalBasis.Z.Dot((new Vector3(0, 1.6f, 0) - menu.GlobalPosition).Normalized()) > 0.99f);
        menu.Point(new Vector2(0, -0.9f));
        Check("the stick highlights an entry", menu.Highlighted == 1);
        menu.Trigger(true);
        Check("a trigger pull runs it through the registry and closes", sounds == 1 && ran.SequenceEqual(new[] { "sound" }) && !menu.IsOpen);
        menu.Trigger(true);
        menu.Trigger(false);
        menu.Trigger(true);
        Check("closed: the trigger runs nothing", sounds == 1 && ran.Count == 1);
        menu.Trigger(false);
        menu.QueueFree();
        await Frames(2);
    }
}
