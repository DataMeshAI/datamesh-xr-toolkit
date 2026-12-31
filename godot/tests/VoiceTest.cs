// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Threading.Tasks;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Nodes;
using Godot;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// Voice commands without a recogniser: a transcript runs the matching command once, shows it as heard on the message
/// bar (your text) and clears after the heard time; unmatched and disabled; the desktop text box submits through the
/// same path, and the simulated hands ignore the keyboard while it has the focus.
/// </summary>
public partial class VoiceTest : XrTest
{
    /// <inheritdoc />
    protected override async Task Run()
    {
        var sim = new XrHandSim();
        AddChild(sim);
        sim.FixedStepMs = 16;
        var bar = new XrMessageBar();
        AddChild(bar);
        int next = 0, back = 0, off = 0, heardSignals = 0, unmatchedSignals = 0;
        var voice = new XrVoiceCommands
        {
            MessageBar = bar,
            Commands = new[]
            {
                new XrCommand("next", "Next", () => next++, new[] { "next", "forward" }),
                new XrCommand("back", "Back", () => back++),
                new XrCommand("off", "Switch off", () => off++, Enabled: false),
            },
        };
        AddChild(voice);
        voice.Heard += (_, _) => heardSignals++;
        voice.Unmatched += _ => unmatchedSignals++;
        await Frames(2);
        Check("no text box unless asked", voice.TextBox == null);

        XrCommand? ran = voice.Submit("Go to the NEXT page, please");
        Check("a transcript runs the matching command once", ran?.Id == "next" && next == 1 && back == 0 && heardSignals == 1, ran);
        Check("heard label and id", voice.HeardLabel == "Next" && voice.HeardId == "next");
        Check("the bar shows the command's label by default", bar.Visible && bar.CurrentId == XrVoiceCommands.MessageId && bar.CurrentText == "Next", bar.CurrentText);
        Check("an alias phrase matches", voice.Submit("forward")?.Id == "next" && next == 2);

        voice.HeardText = c => $"Heard: {c.Label}";
        voice.Submit("back");
        Check("the app formats the heard text", bar.CurrentText == "Heard: Back" && back == 1, bar.CurrentText);

        Check("an unmatched transcript runs nothing", voice.Submit("banana bread") == null && unmatchedSignals == 1 && next == 2 && back == 1);
        Check("and leaves the bar alone by default", bar.CurrentText == "Heard: Back", bar.CurrentText);
        Check("a disabled command does not match", voice.Submit("switch off") == null && off == 0 && unmatchedSignals == 2);
        voice.UnmatchedText = t => $"Not a command: {t}";
        voice.Submit("banana");
        Check("unmatched text when the app gives one", bar.CurrentText == "Not a command: banana" && voice.HeardLabel == null, bar.CurrentText);

        // The heard feedback clears after HeardMs (1500 ms, about 94 frames).
        voice.Submit("next");
        await Frames(80);
        Check("still heard before the time is up", voice.HeardLabel == "Next" && bar.Visible);
        await Frames(20);
        Check("cleared after the heard time", voice.HeardLabel == null && !bar.Visible, bar.CurrentText);

        // The desktop text box: a submitted line goes through Submit and the box clears.
        voice.TextInput = true;
        await Frames(1);
        LineEdit? box = voice.TextBox;
        Check("text box shown", box != null && box.IsInsideTree());
        if (box == null) return;
        Use(new InputEventKey { PhysicalKeycode = Key.Tab, Keycode = Key.Tab, Pressed = true }, Godot.Input.ParseInputEvent);
        await Frames(1);
        Use(new InputEventKey { PhysicalKeycode = Key.Tab, Keycode = Key.Tab, Pressed = false }, Godot.Input.ParseInputEvent);
        await Frames(1);
        Check("Tab does not move the focus into the box", GetViewport().GuiGetFocusOwner() != box);
        box.GrabFocus();
        box.Text = "back";
        box.EmitSignal(LineEdit.SignalName.TextSubmitted, "back");
        Check("the text box submits a transcript", back == 2 && box.Text == "", back);
        Check("and gives the keyboard back", GetViewport().GuiGetFocusOwner() != box);

        // Typing in the box does not move the simulated hands.
        sim.SetHand(false, new Vector3(0.1f, -0.2f, -0.4f), XrHandSim.HandPose.Open);
        box.GrabFocus();
        await Frames(1);
        Vector3 before = sim.HandPosition(false);
        Use(new InputEventKey { PhysicalKeycode = Key.D, Keycode = Key.D, Pressed = true }, Godot.Input.ParseInputEvent);
        await Frames(10);
        Use(new InputEventKey { PhysicalKeycode = Key.D, Keycode = Key.D, Pressed = false }, Godot.Input.ParseInputEvent);
        Check("the keyboard is the box's while it has the focus", sim.HandPosition(false) == before && GetViewport().GuiGetFocusOwner() == box,
            sim.HandPosition(false));
        box.ReleaseFocus();
        voice.TextInput = false;
        await Frames(2);
        Check("text box removed", voice.TextBox == null);
    }
}
