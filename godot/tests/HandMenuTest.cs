// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Linq;
using System.Threading.Tasks;
using DataMesh.Xr.Commands;
using DataMesh.Xr.Input;
using DataMesh.Xr.Nodes;
using Godot;
using Pose = DataMesh.Xr.Nodes.XrHandSim.HandPose;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// The hand menu through the real tracker path (simulated hands and head, virtual 16 ms clock): palm up shows it beside
/// the palm after the dwell, a poke clicks once and runs the command, a pinch at a button does nothing, it hides after
/// the grace; the system-gesture profile limits it to the left hand, suppresses it while pinching and waits longer;
/// eight buttons at most; device families and their profiles.
/// </summary>
public partial class HandMenuTest : XrTest
{
    private XrHandSim sim = null!;

    /// <inheritdoc />
    protected override async Task Run()
    {
        // tutorial:g3-setup begin
        sim = new XrHandSim { KeyboardEnabled = false };
        AddChild(sim);
        sim.FixedStepMs = 16;
        int runs0 = 0, runs1 = 0, farRuns = 0, clickedSignals = 0, shownSignals = 0, hiddenSignals = 0;
        var menu = new XrHandMenu
        {
            Commands = new[]
            {
                new XrCommand("one", "One", () => runs0++),
                new XrCommand("two", "Two", () => runs1++),
                new XrCommand("three", "Three", Enabled: false),
            },
            Profile = XrHandMenuProfile.Default,
        };
        AddChild(menu);
        menu.CommandClicked += _ => clickedSignals++;
        menu.Shown += () => shownSignals++;
        menu.Hidden += () => hiddenSignals++;
        var leftPalm = new Vector3(-0.1f, -0.12f, -0.35f);
        var away = new Vector3(0.25f, -0.35f, -0.3f);
        sim.SetHand(true, new Vector3(-0.25f, -0.35f, -0.3f), Pose.Open);
        sim.SetHand(false, away, Pose.Open);
        await Frames(3);
        // tutorial:g3-setup end
        Check("three buttons from three commands", menu.Buttons.Count == 3, menu.Buttons.Count);
        Check("hidden at first", !menu.IsShown && !menu.Visible);
        Check("disabled command, disabled button", !menu.Buttons[2].Enabled && menu.Buttons[0].Enabled);

        // tutorial:g3-palm begin
        // Palm up: shown after the 300 ms dwell (about 19 frames), not before.
        sim.SetHand(true, leftPalm, Pose.PalmUp);
        await Frames(12);
        Check("not shown before the dwell", !menu.IsShown);
        await Frames(16);
        Check("palm up shows the menu", menu.IsShown && menu.Visible && menu.Side == HandSide.Left && shownSignals == 1, menu.State);
        // tutorial:g3-palm end
        await Frames(20);
        // The left hand's menu sits on its ulnar side: to the user's right of the palm, facing the eye.
        Vector3 at = menu.GlobalPosition;
        Check("menu beside the palm, toward the body's centre", at.X > leftPalm.X + 0.03f && at.DistanceTo(leftPalm) < 0.2f, at);
        Check("menu faces the eye", menu.GlobalBasis.Z.Dot((Vector3.Zero - at).Normalized()) > 0.9f, menu.GlobalBasis.Z);

        // tutorial:g3-poke begin
        // Poke button 0 with the right index finger: in through the face, then back out.
        Vector3 b0 = menu.ToGlobal(menu.Buttons[0].Position), n = menu.GlobalBasis.Z;
        for (float d = 0.04f; d >= -0.012f; d -= 0.004f) await Right(b0 + n * d, Pose.Point);
        Check("poked menu button is down", menu.Buttons[0].IsDown, menu.Buttons[0].State);
        Check("no click while down", runs0 == 0);
        for (float d = -0.012f; d <= 0.04f; d += 0.004f) await Right(b0 + n * d, Pose.Point);
        Check("poke clicks once and runs the command", runs0 == 1 && runs1 == 0 && clickedSignals == 1, $"runs {runs0}/{runs1} signals {clickedSignals}");
        // tutorial:g3-poke end
        await Right(away, Pose.Open, 10);

        // A pinch at button 1 does nothing (the menu is poked, not pinched).
        Vector3 b1 = menu.ToGlobal(menu.Buttons[1].Position);
        await Right(b1 + n * 0.02f, Pose.Open, 4);
        await Right(b1 + n * 0.02f, Pose.Pinch, 6);
        await Right(b1 + n * 0.02f, Pose.Open, 4);
        Check("a pinch at a menu button does not click", runs1 == 0 && clickedSignals == 1, runs1);
        // The disabled button ignores a poke.
        Vector3 b2 = menu.ToGlobal(menu.Buttons[2].Position);
        for (float d = 0.04f; d >= -0.012f; d -= 0.004f) await Right(b2 + n * d, Pose.Point);
        for (float d = -0.012f; d <= 0.04f; d += 0.004f) await Right(b2 + n * d, Pose.Point);
        Check("disabled menu button ignores a poke", clickedSignals == 1, clickedSignals);
        await Right(away, Pose.Open, 4);

        // Palm down: hidden after the 500 ms grace.
        sim.SetHand(true, leftPalm, Pose.Open);
        await Frames(20);
        Check("still shown within the grace", menu.IsShown);
        await Frames(20);
        Check("hidden after the grace", !menu.IsShown && !menu.Visible && hiddenSignals == 1);

        // Both hands by default: the right palm raises it too.
        sim.SetHand(true, new Vector3(-0.25f, -0.35f, -0.3f), Pose.Open);
        sim.SetHand(false, new Vector3(0.1f, -0.12f, -0.35f), Pose.PalmUp);
        await Frames(30);
        Check("default profile: the right palm shows it", menu.IsShown && menu.Side == HandSide.Right, menu.Side);
        sim.SetHand(false, away, Pose.Open);
        await Frames(40);

        // tutorial:g3-profile begin
        // The system-gesture profile: left hand only, a pinching palm does not count, 500 ms dwell.
        menu.Profile = XrHandMenuProfile.SystemGesture;
        Check("setting a profile turns auto off", !menu.AutoProfile);
        sim.SetHand(false, new Vector3(0.1f, -0.12f, -0.35f), Pose.PalmUp);
        await Frames(45);
        Check("system-gesture profile: the right palm does not show it", !menu.IsShown);
        sim.SetHand(false, away, Pose.Open);
        sim.SetHand(true, leftPalm, Pose.PalmUp);
        await Frames(25);
        Check("system-gesture profile: no menu at 400 ms", !menu.IsShown);
        await Frames(10);
        Check("system-gesture profile: shown after 500 ms", menu.IsShown && menu.Side == HandSide.Left);
        // tutorial:g3-profile end
        // Pinching with the menu hand hides it at once.
        sim.SetHand(true, leftPalm, Pose.PalmUp, 0.01f);
        await Frames(2);
        Check("a pinch with the menu hand hides it", !menu.IsShown);
        await Frames(45);
        Check("a pinching palm does not raise it", !menu.IsShown);
        sim.SetHand(true, new Vector3(-0.25f, -0.35f, -0.3f), Pose.Open);
        await Frames(40);

        // Eight buttons at most.
        menu.Commands = Enumerable.Range(0, 10).Select(i => new XrCommand($"c{i}", $"C{i}")).ToArray();
        await Frames(2);
        Check("ten commands, eight buttons", menu.Buttons.Count == HandMenuLayout.MaxButtons, menu.Buttons.Count);

        // Far select: the right hand's ray and pinch click a menu button once, also with a far pointer on that hand
        // (the shown menu stops its ray) and a group behind the menu.
        var farMenu = new XrHandMenu
        {
            Commands = new[] { new XrCommand("a", "A", () => farRuns++), new XrCommand("b", "B") },
            Profile = XrHandMenuProfile.Default,
            FarSelect = true,
        };
        AddChild(farMenu);
        var pointer = new XrFarPointer { Side = HandSide.Right };
        AddChild(pointer);
        sim.SetHand(true, leftPalm, Pose.PalmUp);
        await Frames(40);
        Check("far-select menu shown", farMenu.IsShown);
        var behind = new XrButtonGroup();
        AddChild(behind);
        var hidden = new XrButton3D { Sounds = false, Size = new Vector2(0.3f, 0.3f) };
        behind.AddChild(hidden);
        int hiddenClicks = 0;
        hidden.Pressed += () => hiddenClicks++;
        Vector3 fa = farMenu.ToGlobal(farMenu.Buttons[0].Position);
        // The group sits behind the menu button, on the far side from the eye.
        behind.GlobalPosition = fa * 1.6f;
        for (int i = 0; i < 20; i++) { sim.AimAt(false, farMenu.ToGlobal(farMenu.Buttons[0].Position), false); await Frames(1); }
        for (int i = 0; i < 5; i++) { sim.AimAt(false, farMenu.ToGlobal(farMenu.Buttons[0].Position), true); await Frames(1); }
        Check("far-selected menu button is down", farMenu.Buttons[0].IsDown, farMenu.State);
        for (int i = 0; i < 4; i++) { sim.AimAt(false, farMenu.ToGlobal(farMenu.Buttons[0].Position), false); await Frames(1); }
        Check("far select clicks the menu button once", farRuns == 1, farRuns);
        Check("the far pointer's ray stops at the menu", hiddenClicks == 0, hiddenClicks);
        farMenu.QueueFree();
        pointer.QueueFree();
        behind.QueueFree();
        sim.SetHand(true, new Vector3(-0.25f, -0.35f, -0.3f), Pose.Open);
        await Frames(2);

        // Device families and their starting profiles.
        Check("Meta runtime is Quest", XrDevice.FamilyFor("Oculus") == XrDeviceFamily.MetaQuest && XrDevice.FamilyFor("x", "y", "Quest 3") == XrDeviceFamily.MetaQuest);
        Check("Pico runtime is Pico", XrDevice.FamilyFor("PICO OpenXR runtime") == XrDeviceFamily.Pico);
        Check("Android XR runtime is Android XR", XrDevice.FamilyFor("Android XR") == XrDeviceFamily.AndroidXr);
        Check("anything else is unknown", XrDevice.FamilyFor("SteamVR/OpenXR") == XrDeviceFamily.Unknown && XrDevice.FamilyFor(null) == XrDeviceFamily.Unknown);
        Check("no XR session: unknown", XrDevice.Detect() == XrDeviceFamily.Unknown);
        Check("unknown keeps the shared defaults", XrHandMenuProfile.For(XrDeviceFamily.Unknown) == XrHandMenuProfile.Default);
        Check("headsets get the system-gesture profile",
            XrHandMenuProfile.For(XrDeviceFamily.AndroidXr) == XrHandMenuProfile.SystemGesture
            && XrHandMenuProfile.For(XrDeviceFamily.MetaQuest) == XrHandMenuProfile.SystemGesture
            && XrHandMenuProfile.For(XrDeviceFamily.Pico) == XrHandMenuProfile.SystemGesture);
        XrDevice.Override = XrDeviceFamily.Pico;
        var auto = new XrHandMenu();
        AddChild(auto);
        await Frames(2);
        Check("auto profile follows the device family", auto.AutoProfile && auto.Profile == XrHandMenuProfile.SystemGesture, auto.Profile);
        XrDevice.Override = null;
        await Frames(2);
        Check("and changes with it", auto.Profile == XrHandMenuProfile.Default, auto.Profile);
    }

    // tutorial:g3-right begin
    private async Task Right(Vector3 at, Pose pose, int frames = 1)
    {
        sim.SetHand(false, at, pose);
        await Frames(frames);
    }
    // tutorial:g3-right end
}
