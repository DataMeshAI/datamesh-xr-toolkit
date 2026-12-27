// Copyright 2026 DataMesh
// SPDX-License-Identifier: Apache-2.0

#nullable enable
using System.Threading.Tasks;
using DataMesh.Xr.Input;
using DataMesh.Xr.Nodes;
using Godot;
using Pose = DataMesh.Xr.Nodes.XrHandSim.HandPose;

namespace DataMesh.Xr.Demo.Tests;

/// <summary>
/// Buttons through the real tracker path (simulated hands, virtual 16 ms clock): poke click, pinch click, aim grace,
/// a pinch between neighbours presses one, disabled buttons, hold-to-confirm, and a button pinch never starts a stick.
/// </summary>
public partial class ButtonTest : XrTest
{
    private XrHandSim sim = null!;

    /// <inheritdoc />
    protected override async Task Run()
    {
        sim = new XrHandSim { KeyboardEnabled = false };
        AddChild(sim);
        sim.FixedStepMs = 16;
        var group = new XrButtonGroup { Position = new Vector3(0, 0, -0.4f) };
        AddChild(group);
        var a = new XrButton3D { Text = "A", Position = new Vector3(-0.07f, 0, 0), Sounds = false };
        var b = new XrButton3D { Text = "B", Position = new Vector3(0.07f, 0, 0), Sounds = false };
        var hold = new XrButton3D { Text = "Hold", Position = new Vector3(0, -0.09f, 0), Hold = true, Sounds = false };
        group.AddChild(a);
        group.AddChild(b);
        group.AddChild(hold);
        var stick = new XrPinchStick { Side = HandSide.Right, FollowCamera = false };
        AddChild(stick);
        int clicksA = 0, clicksB = 0, fires = 0, stickStarts = 0;
        a.Pressed += () => clicksA++;
        b.Pressed += () => clicksB++;
        hold.Pressed += () => fires++;
        stick.Started += () => stickStarts++;
        Vector3 A = group.ToGlobal(a.Position), B = group.ToGlobal(b.Position), H = group.ToGlobal(hold.Position);
        var away = new Vector3(0.3f, -0.3f, -0.2f);
        sim.SetHand(true, new Vector3(-0.3f, -0.3f, -0.2f), Pose.Open);
        sim.SetHand(false, away, Pose.Open);
        await Frames(3);
        Check("group found its buttons", group.Buttons.Count == 3 && a.Group == group, group.Buttons.Count);

        // Poke A: approach from the front, push through the face, pull back.
        for (float z = 0.04f; z >= -0.012f; z -= 0.004f) await Pose3(A + new Vector3(0, 0, z), Pose.Point);
        Check("poked button is down", a.IsDown && a.State.Pressed, a.State);
        Check("no click while down", clicksA == 0);
        for (float z = -0.012f; z <= 0.04f; z += 0.004f) await Pose3(A + new Vector3(0, 0, z), Pose.Point);
        Check("poke clicks once on release", clicksA == 1 && clicksB == 0, $"A {clicksA} B {clicksB}");
        await Pose3(away, Pose.Open, 20);

        // Pinch at B: aim, pinch, open.
        await Pose3(B + new Vector3(0, 0, 0.02f), Pose.Open, 3);
        await Pose3(B + new Vector3(0, 0, 0.02f), Pose.Pinch, 5);
        Check("pinched button is down", b.IsDown);
        Check("a button pinch does not start a stick", !stick.Active && stickStarts == 0, stick.State);
        await Pose3(B + new Vector3(0, 0, 0.02f), Pose.Open, 2);
        Check("pinch clicks once on release", clicksB == 1 && clicksA == 1, $"A {clicksA} B {clicksB}");

        // Between the two (closer to B): exactly one of them.
        await Pose3(new Vector3(0.01f, 0, -0.38f), Pose.Open, 3);
        await Pose3(new Vector3(0.01f, 0, -0.38f), Pose.Pinch, 3);
        await Pose3(new Vector3(0.01f, 0, -0.38f), Pose.Open, 2);
        Check("a pinch between neighbours presses one", clicksA + clicksB == 3 && clicksB == 2, $"A {clicksA} B {clicksB}");

        // Aim grace: aim at A, drift 6 cm up (out of reach) and pinch one frame later.
        await Pose3(A + new Vector3(0, 0, 0.02f), Pose.Open, 3);
        await Pose3(A + new Vector3(0, 0.08f, 0.02f), Pose.Open, 1);
        await Pose3(A + new Vector3(0, 0.08f, 0.02f), Pose.Pinch, 3);
        await Pose3(A + new Vector3(0, 0.08f, 0.02f), Pose.Open, 2);
        Check("aim grace presses the button just aimed at", clicksA == 2, clicksA);
        // ...but not after the grace has passed (a stick starts instead).
        await Pose3(A + new Vector3(0, 0, 0.02f), Pose.Open, 3);
        await Pose3(A + new Vector3(0, 0.08f, 0.02f), Pose.Open, 20);
        await Pose3(A + new Vector3(0, 0.08f, 0.02f), Pose.Pinch, 3);
        Check("late pinch starts a stick", stick.Active && clicksA == 2, stick.State);
        await Pose3(A + new Vector3(0, 0.08f, 0.02f), Pose.Open, 2);
        Check("late pinch clicks nothing", clicksA == 2, clicksA);

        // Disabled: no click, dimmed.
        b.Enabled = false;
        await Pose3(B + new Vector3(0, 0, 0.02f), Pose.Open, 3);
        await Pose3(B + new Vector3(0, 0, 0.02f), Pose.Pinch, 3);
        await Pose3(B + new Vector3(0, 0, 0.02f), Pose.Open, 2);
        Check("disabled button ignores presses", clicksB == 2 && b.State.Disabled, clicksB);
        Check("disabled button is dimmed", b.Face.Fill.A < a.Face.Fill.A, b.Face.Fill);
        b.Enabled = true;

        // Hold: a short press does nothing...
        await Pose3(H + new Vector3(0, 0, 0.02f), Pose.Open, 3);
        await Pose3(H + new Vector3(0, 0, 0.02f), Pose.Pinch, 15);
        Check("hold shows progress", hold.Progress > 0.2f && hold.Progress < 1 && hold.Face.Progress == hold.Progress, hold.Progress);
        await Pose3(H + new Vector3(0, 0, 0.02f), Pose.Open, 3);
        Check("short hold does not fire", fires == 0 && hold.Progress == 0, fires);
        // ...a long one fires exactly once, while still held, and the release adds nothing.
        await Pose3(H + new Vector3(0, 0, 0.02f), Pose.Pinch, 45);
        Check("hold fires once", fires == 1 && hold.Progress == 1, $"fires {fires} progress {hold.Progress}");
        Check("hold progress is the selectedness", hold.State.Selectedness == 1, hold.State.Selectedness);
        await Pose3(H + new Vector3(0, 0, 0.02f), Pose.Open, 5);
        Check("release after the hold adds nothing", fires == 1, fires);
        // Poking a hold button and holding fires it too.
        for (float z = 0.04f; z >= -0.012f; z -= 0.004f) await Pose3(H + new Vector3(0, 0, z), Pose.Point);
        await Frames(45);
        for (float z = -0.012f; z <= 0.04f; z += 0.004f) await Pose3(H + new Vector3(0, 0, z), Pose.Point);
        Check("held poke fires once", fires == 2, fires);
        Check("other buttons untouched", clicksA == 2 && clicksB == 2, $"A {clicksA} B {clicksB}");
    }

    private async Task Pose3(Vector3 at, Pose pose, int frames = 1)
    {
        sim.SetHand(false, at, pose);
        await Frames(frames);
    }
}
